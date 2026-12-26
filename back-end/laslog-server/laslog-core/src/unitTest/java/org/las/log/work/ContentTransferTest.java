package org.las.log.work;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.storage.ContentFileStore.Variant.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.api.*;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageSettings;
import org.las.log.storage.LocalContentFileStore;
import org.las.log.time.TimeAuthority;

class ContentTransferTest {
    @TempDir Path root;
    private final TimeAuthority time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);

    @Test
    void originalFallbackCannotUseReservedSlotsAndActualVariantCan() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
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
    void animatedPreviewsNeverHandOffOriginalsOnColdCacheOrWhenPreviewCostsMore() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        try (var store = storage(properties, coordinator)) {
            int expected = 0;
            for (String name :
                    List.of(
                            "two-frame.gif",
                            "two-frame.webp",
                            "compact-animation.webp",
                            "default-frame.png",
                            "separate-poster.png")) {
                byte[] originalBytes = fixture(name);
                var original = upload(store, originalBytes);
                rejects(
                        name.endsWith(".gif")
                                ? ApiErrorCode.FILE_STORAGE_UNAVAILABLE
                                : ApiErrorCode.ANIMATED_PREVIEW_UNAVAILABLE,
                        () ->
                                store.selectRead(
                                        original.fileId(),
                                        original.size(),
                                        original.sha256(),
                                        null,
                                        PREVIEW));
                await(store, expected += 2);
                for (var variant : List.of(PREVIEW, THUMBNAIL)) {
                    try (var lease =
                                    store.selectRead(
                                            original.fileId(),
                                            original.size(),
                                            original.sha256(),
                                            null,
                                            variant);
                            var input = lease.open()) {
                        assertThat(lease)
                                .isInstanceOfSatisfying(
                                        ContentFileStore.VariantReadLease.class,
                                        still -> {
                                            assertThat(still.animatedSource()).isTrue();
                                            assertThat(still.mediaType()).isEqualTo("image/png");
                                        });
                        byte[] bytes = input.readAllBytes();
                        if (name.startsWith("compact"))
                            assertThat(bytes.length).isGreaterThan(originalBytes.length);
                        var frame = ImageIO.read(new ByteArrayInputStream(bytes));
                        if (name.endsWith(".png")) {
                            assertThat(frame.getWidth()).isEqualTo(24);
                            assertThat(frame.getRGB(0, 0))
                                    .isEqualTo(
                                            name.startsWith("separate") ? 0xff0000ff : 0xffff0000);
                        } else {
                            assertThat(frame.getWidth())
                                    .isEqualTo(name.startsWith("compact") ? 20 : 2);
                            var color = new java.awt.Color(frame.getRGB(0, 0));
                            assertThat(color.getRed()).isGreaterThan(color.getGreen());
                        }
                    }
                }
                try (var lease =
                                store.selectRead(
                                        original.fileId(),
                                        original.size(),
                                        original.sha256(),
                                        null,
                                        null);
                        var input = lease.open()) {
                    assertThat(input.readAllBytes()).isEqualTo(originalBytes);
                }
                assertThat(store.delete(original.fileId())).isTrue();
            }
            byte[] stillWebp = fixture("first-frame.webp");
            var still = upload(store, stillWebp);
            try (var lease =
                            store.selectRead(
                                    still.fileId(),
                                    still.size(),
                                    still.sha256(),
                                    "image/webp",
                                    PREVIEW);
                    var input = lease.open()) {
                assertThat(lease).isNotInstanceOf(ContentFileStore.VariantReadLease.class);
                assertThat(input.readAllBytes()).isEqualTo(stillWebp);
            }
            assertThat(store.delete(still.fileId())).isTrue();
        }
    }

    @Test
    void corruptAnimationCannotUseTheFallbackOrLeaveAPinBehind() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        try (var store = storage(properties, coordinator)) {
            var original = upload(store, Arrays.copyOf(fixture("two-frame.gif"), 33));
            rejects(
                    ApiErrorCode.FILE_STORAGE_UNAVAILABLE,
                    () ->
                            store.selectRead(
                                    original.fileId(),
                                    original.size(),
                                    original.sha256(),
                                    "image/gif",
                                    PREVIEW));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (store.derivatives().failed() == 0 && System.nanoTime() < deadline)
                Thread.sleep(10);
            assertThat(store.derivatives().failed()).isEqualTo(1);
            rejects(
                    ApiErrorCode.FILE_STORAGE_UNAVAILABLE,
                    () ->
                            store.selectRead(
                                    original.fileId(),
                                    original.size(),
                                    original.sha256(),
                                    null,
                                    THUMBNAIL));
            assertThat(store.delete(original.fileId())).isTrue();
        }
    }

    @Test
    void invalidPngAnimationControlCannotAuthorizePlayOrFallback() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        byte[] bytes = fixture("default-frame.png");
        // Locate acTL in the real APNG fixture and invalidate its CRC without changing its size.
        int control =
                new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("acTL");
        assertThat(control).isPositive();
        bytes[control + 12] ^= 1;
        try (var store = storage(properties, coordinator)) {
            var original = upload(store, bytes);
            rejects(
                    ApiErrorCode.IMAGE_NOT_DISPLAYABLE,
                    () ->
                            store.selectRead(
                                    original.fileId(),
                                    original.size(),
                                    original.sha256(),
                                    "image/png",
                                    PREVIEW));
            assertThat(store.delete(original.fileId())).isTrue();
        }
    }

    private static byte[] fixture(String name) throws IOException {
        try (var input = ContentTransferTest.class.getResourceAsStream("/media/" + name)) {
            return Objects.requireNonNull(input).readAllBytes();
        }
    }

    @Test
    void uploadFairnessAndParallelReleasesRemainIsolated() throws Exception {
        var coordinator = new ContentStorageCoordinator(properties().storageSettings());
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
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        var entered = new CountDownLatch(1);
        var retired = new CountDownLatch(1);
        try (var store =
                new LocalContentFileStore(
                        properties.storageSettings(),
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
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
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
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        try (var store = storage(properties, coordinator)) {
            // Shards 01 and 02 are visited in the same bounded pass as staging.
            var activeId = new UUID(0, 1);
            var pinnedId = new UUID(0, 2);
            var active = store.receive(activeId, 1, new ByteArrayInputStream(new byte[] {1}));
            var pinned = store.receive(pinnedId, 1, new ByteArrayInputStream(new byte[] {2}));
            var staging = root.resolve("staging");
            var stale = Files.createFile(staging.resolve(activeId + ".thumb.part"));
            var fresh = Files.createFile(staging.resolve(activeId + ".preview.part"));
            var inFlight = Files.createFile(staging.resolve(pinnedId + ".thumb.part"));
            var unknown = Files.createFile(staging.resolve("unknown.thumb.part"));
            var cutoff = Instant.now().plusSeconds(60);
            var oldTime = FileTime.from(cutoff.minusSeconds(1));
            Files.setLastModifiedTime(stale, oldTime);
            Files.setLastModifiedTime(inFlight, oldTime);
            Files.setLastModifiedTime(fresh, FileTime.from(cutoff.plusSeconds(1)));

            try (var lease = store.pinRead(pinnedId, pinned.size(), pinned.sha256())) {
                assertThat(store.cleanupOrphans(cutoff, Set::copyOf, 10)).isEqualTo(1);
                assertThat(stale).doesNotExist();
                assertThat(fresh).exists();
                assertThat(inFlight).exists();
                try (var input = lease.open()) {
                    assertThat(input.read()).isEqualTo(2);
                }
            }
            for (int i = 0; i < 6; i++) store.cleanupOrphans(cutoff, Set::copyOf, 10);
            assertThat(inFlight).doesNotExist();
            assertThat(fresh).exists();
            assertThat(unknown).exists();
            try (var lease = store.pinRead(activeId, active.size(), active.sha256());
                    var input = lease.open()) {
                assertThat(input.read()).isEqualTo(1);
            }
        }
    }

    @Test
    void oneFailedLeaseCloseDoesNotStrandOtherWorkImagePins() throws Exception {
        var properties = properties();
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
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
        var store = new LocalContentFileStore(p.storageSettings(), coordinator, time, file -> true);
        store.initialize(null, true);
        store.markReady();
        return store;
    }

    private WorkProperties properties() {
        return new WorkProperties(
                new ContentStorageSettings.Storage(
                        root, UUID.randomUUID(), 0, ContentStorageSettings.VerificationMode.SIZE),
                new WorkProperties.Files(50_000_000),
                new WorkProperties.Text(128, 2000, 100000),
                new ContentStorageSettings.Transfer(Duration.ofSeconds(15), 8192),
                new ContentStorageSettings.Upload(4, 2),
                new ContentStorageSettings.Download(32, 24, 8, 4),
                new ContentStorageSettings.Cleanup(Duration.ofMinutes(15), 100, Duration.ofDays(1)),
                new WorkProperties.Http(1572864),
                new WorkProperties.Uses(100),
                new ContentStorageSettings.Images(262144));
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
