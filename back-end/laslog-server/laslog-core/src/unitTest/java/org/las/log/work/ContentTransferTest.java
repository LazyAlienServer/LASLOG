package org.las.log.work;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.work.ContentFileStore.Variant.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.api.*;
import org.las.log.time.TimeAuthority;

class ContentTransferTest {
    @TempDir Path root;
    private final TimeAuthority time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);

    @Test
    void originalFallbackCannotUseReservedSlotsAndActualVariantCan() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties);
        try (var store = storage(properties, coordinator)) {
            var original = upload(store, image(1700, 550));
            var actor = UUID.randomUUID();
            var permits = new ArrayList<ContentStorageCoordinator.DownloadPermit>();
            try (var fallback =
                    store.selectRead(
                            original.fileId(),
                            original.size(),
                            original.sha256(),
                            "image/png",
                            PREVIEW)) {
                assertThat(fallback).isNotInstanceOf(ContentFileStore.VariantReadLease.class);
                for (int i = 0; i < 24; i++)
                    permits.add(coordinator.download(i < 4 ? actor : new UUID(0, i), fallback));
                rejects(
                        ApiErrorCode.FILE_TRANSFER_BUSY,
                        () -> coordinator.download(actor, fallback));
                rejects(
                        ApiErrorCode.FILE_TRANSFER_BUSY,
                        () -> coordinator.download(UUID.randomUUID(), fallback));
                store.queueVariants(
                        original.fileId(), original.size(), original.sha256(), "image/png");
                await(store, 2);
                try (var thumb =
                                store.selectRead(
                                        original.fileId(),
                                        original.size(),
                                        original.sha256(),
                                        "image/png",
                                        THUMBNAIL);
                        var preview =
                                store.selectRead(
                                        original.fileId(),
                                        original.size(),
                                        original.sha256(),
                                        "image/png",
                                        PREVIEW)) {
                    checkImage(thumb, 480);
                    checkImage(preview, 1600);
                    for (int i = 0; i < 4; i++) permits.add(coordinator.download(actor, preview));
                    rejects(
                            ApiErrorCode.FILE_TRANSFER_BUSY,
                            () -> coordinator.download(actor, thumb));
                    for (int i = 0; i < 4; i++)
                        permits.add(coordinator.download(new UUID(1, i), thumb));
                    rejects(
                            ApiErrorCode.FILE_TRANSFER_BUSY,
                            () -> coordinator.download(UUID.randomUUID(), preview));
                    assertThat(coordinator.snapshot().downloads()).isEqualTo(32);
                    assertThat(store.delete(original.fileId())).isFalse();
                }
            } finally {
                permits.forEach(ContentStorageCoordinator.DownloadPermit::close);
            }
            assertThat(coordinator.snapshot().downloads()).isZero();
            assertThat(store.delete(original.fileId())).isTrue();
            try (var staged = Files.list(root.resolve("staging"))) {
                assertThat(staged.count()).isZero();
            }
            try (var objects = Files.walk(root.resolve("objects"))) {
                assertThat(objects.filter(Files::isRegularFile).count()).isZero();
            }
        }
    }

    @Test
    void uploadFairnessAndParallelReleasesRemainIsolated() throws Exception {
        var coordinator = new ContentStorageCoordinator(properties());
        var actor = UUID.randomUUID();
        var another = UUID.randomUUID();
        try (var one = uploadPermit(coordinator, actor, "one");
                var two = uploadPermit(coordinator, actor, "two");
                var three = uploadPermit(coordinator, another, "three");
                var four = uploadPermit(coordinator, another, "four")) {
            rejects(
                    ApiErrorCode.FILE_UPLOAD_IN_PROGRESS,
                    () -> uploadPermit(coordinator, actor, "one"));
            rejects(
                    ApiErrorCode.FILE_TRANSFER_BUSY,
                    () -> uploadPermit(coordinator, actor, "fifth"));
            rejects(
                    ApiErrorCode.FILE_TRANSFER_BUSY,
                    () -> uploadPermit(coordinator, UUID.randomUUID(), "fifth"));
            try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
                threads.submit(
                                () -> {
                                    one.close();
                                    one.close();
                                })
                        .get(2, TimeUnit.SECONDS);
                try (var replacement = uploadPermit(coordinator, actor, "new")) {
                    replacement.completed();
                    assertThat(coordinator.reservedBytes()).isEqualTo(400);
                }
            }
        }
        assertThat(coordinator.reservedBytes()).isZero();
        assertThat(coordinator.snapshot().upload().completed()).isEqualTo(1);
        assertThat(coordinator.snapshot().upload().failed()).isEqualTo(4);
    }

    @Test
    void removalWhileWorkerHoldsSourceDoesNotResurrectPrivateVariants() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties);
        var entered = new CountDownLatch(1);
        var retired = new CountDownLatch(1);
        try (var store =
                new LocalContentFileStore(
                        properties,
                        coordinator,
                        time,
                        id -> {
                            entered.countDown();
                            try {
                                return !retired.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException stop) {
                                Thread.currentThread().interrupt();
                                return false;
                            }
                        })) {
            store.initialize(null, true);
            store.markReady();
            var original = upload(store, image(800, 400));
            store.queueVariants(original.fileId(), original.size(), original.sha256(), "image/png");
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            try {
                assertThat(store.delete(original.fileId())).isFalse();
            } finally {
                retired.countDown();
            }
            await(store, 1);
            assertThat(store.derivatives().skipped()).isEqualTo(1);
            assertThat(store.delete(original.fileId())).isTrue();
            try (var objects = Files.walk(root.resolve("objects"))) {
                assertThat(objects.filter(Files::isRegularFile).count()).isZero();
            }
        }
    }

    @Test
    void scanResumesLargeShardAndBatchesCatalogRechecks() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties);
        try (var store = storage(properties, coordinator)) {
            var shard = Files.createDirectory(root.resolve("objects/00"));
            int corpus = 4120;
            for (int i = 0; i < corpus; i++)
                Files.createFile(shard.resolve(new UUID(i, 0) + ".bin"));
            var checked = new HashSet<UUID>();
            var calls = new AtomicInteger();
            java.util.function.Function<List<UUID>, Set<UUID>> allRetained =
                    ids -> {
                        calls.incrementAndGet();
                        checked.addAll(ids);
                        return Set.copyOf(ids);
                    };
            var cutoff = Instant.now().plusSeconds(60);
            assertThat(store.cleanupOrphans(cutoff, allRetained, 100)).isZero();
            assertThat(checked).isNotEmpty().hasSizeLessThan(corpus);
            for (int i = 0; i < 5 && checked.size() < corpus; i++)
                store.cleanupOrphans(cutoff, allRetained, 100);
            assertThat(checked).hasSize(corpus);
            assertThat(calls.get()).isLessThan(22);
        }
    }

    @Test
    void orphanSweepRetiresStaleTempWithoutUnlinkingLiveOriginal() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties);
        try (var store = storage(properties, coordinator)) {
            var active = upload(store, new byte[] {1});
            var part =
                    Files.createFile(
                            root.resolve("staging").resolve(active.fileId() + ".thumb.part"));
            var unknown = Files.createFile(root.resolve("staging").resolve("unknown.thumb.part"));
            var cutoff = Instant.now().plusSeconds(60);
            try (var lease = store.pinRead(active.fileId(), active.size(), active.sha256())) {
                store.cleanupOrphans(cutoff, ids -> Set.of(active.fileId()), 10);
                assertThat(part).exists();
            }
            for (int i = 0; i < 6; i++)
                store.cleanupOrphans(cutoff, ids -> Set.of(active.fileId()), 10);
            assertThat(part).doesNotExist();
            assertThat(unknown).exists();
            try (var lease = store.pinRead(active.fileId(), active.size(), active.sha256());
                    var input = lease.open()) {
                assertThat(input.read()).isEqualTo(1);
            }
        }
    }

    @Test
    void oneFailedLeaseCloseDoesNotStrandOtherWorkImagePins() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties);
        try (var store = storage(properties, coordinator)) {
            var healthy = upload(store, new byte[] {1});
            var pinned = store.pinRead(healthy.fileId(), healthy.size(), healthy.sha256());
            var broken =
                    new ContentFileStore.FileReadLease() {
                        public UUID fileId() {
                            throw new AssertionError();
                        }

                        public long length() {
                            throw new AssertionError();
                        }

                        public String sha256() {
                            throw new AssertionError();
                        }

                        public InputStream open() {
                            throw new AssertionError();
                        }

                        public void close() throws IOException {
                            throw new IOException("private path");
                        }
                    };
            assertThat(store.delete(healthy.fileId())).isFalse();
            rejects(
                    ApiErrorCode.FILE_STORAGE_UNAVAILABLE,
                    () -> WorkImages.closeLeases(List.of(broken, pinned)));
            assertThat(store.delete(healthy.fileId())).isTrue();
        }
    }

    private LocalContentFileStore storage(WorkProperties p, ContentStorageCoordinator coordinator) {
        var store = new LocalContentFileStore(p, coordinator, time, file -> true);
        store.initialize(null, true);
        store.markReady();
        return store;
    }

    private WorkProperties properties() {
        return new WorkProperties(
                new WorkProperties.Storage(
                        root, UUID.randomUUID(), 0, WorkProperties.VerificationMode.SIZE),
                new WorkProperties.Files(50_000_000),
                new WorkProperties.Text(128, 2000, 100000),
                new WorkProperties.Transfer(Duration.ofSeconds(15), 8192),
                new WorkProperties.Upload(4, 2),
                new WorkProperties.Download(32, 24, 8, 4),
                new WorkProperties.Cleanup(Duration.ofMinutes(15), 100, Duration.ofDays(1)),
                new WorkProperties.Http(1572864),
                new WorkProperties.Uses(100),
                new WorkProperties.Images(262144));
    }

    private static ContentStorageCoordinator.UploadPermit uploadPermit(
            ContentStorageCoordinator coordinator, UUID actor, String key) {
        return coordinator.upload(actor, key, key, UUID.randomUUID(), 100, () -> 100_000);
    }

    private static ContentFileStore.Stored upload(LocalContentFileStore store, byte[] bytes)
            throws IOException {
        return store.receive(UUID.randomUUID(), bytes.length, new ByteArrayInputStream(bytes));
    }

    private static void rejects(
            ApiErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        ApiException.class, error -> assertThat(error.code()).isEqualTo(code));
    }

    private static void checkImage(ContentFileStore.FileReadLease lease, int edge)
            throws Exception {
        assertThat(lease).isInstanceOf(ContentFileStore.VariantReadLease.class);
        try (var input = lease.open()) {
            byte[] bytes = input.readAllBytes();
            assertThat(bytes).hasSize((int) lease.length());
            assertThat(HexFormat.of().formatHex(ContentFileStore.sha().digest(bytes)))
                    .isEqualTo(lease.sha256());
            var image = ImageIO.read(new ByteArrayInputStream(bytes));
            assertThat(Math.max(image.getWidth(), image.getHeight())).isEqualTo(edge);
        }
    }

    private static void await(LocalContentFileStore store, int expected) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            var snapshot = store.derivatives();
            if (snapshot.generated() + snapshot.skipped() >= expected) return;
            assertThat(snapshot.failed()).isZero();
            Thread.sleep(10);
        } while (System.nanoTime() < until);
        fail("Expected image worker result: " + store.derivatives());
    }

    private static byte[] image(int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var random = new Random(0);
        var pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt(0x1000000);
        var encoded = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", encoded);
        return encoded.toByteArray();
    }
}
