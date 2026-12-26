package org.las.log.work;

import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.LasLogApplication;
import org.las.log.announcement.AnnouncementFileMapper;
import org.las.log.api.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.poll.PollFileMapper;
import org.las.log.project.ProjectMediaIntegrity;
import org.las.log.project.ProjectMediaMapper;
import org.las.log.storage.ContentDeletionMapper;
import org.las.log.storage.ContentFileMaintenance;
import org.las.log.storage.ContentFileMapper;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.storage.ContentStorageRecovery;
import org.las.log.storage.ContentStorageSettings;
import org.las.log.storage.LocalContentFileStore;
import org.las.log.storage.RecoverableContentFileStore;
import org.las.log.storageadmin.StorageResourceMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class WorkStorageRecoveryIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired WorkMapper works;
    @Autowired EntryMapper entry;
    @Autowired WorkFileMapper files;
    @Autowired ContentDeletionMapper deletions;
    @Autowired StorageResourceMapper resources;
    @Autowired AnnouncementFileMapper announcements;
    @Autowired PollFileMapper polls;
    @Autowired ContentFileMapper catalog;
    @Autowired ProjectMediaMapper media;
    @Autowired PlatformTransactionManager tx;
    @TempDir Path root;
    private final UUID volume = UUID.randomUUID();
    private final TimeAuthority time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
    private final WorkImageReferences images =
            new WorkImageReferences(URI.create("https://community.example"));

    private WorkProperties properties(ContentStorageSettings.VerificationMode mode) {
        return properties(mode, 100);
    }

    private WorkProperties properties(ContentStorageSettings.VerificationMode mode, int batch) {
        return new WorkProperties(
                new ContentStorageSettings.Storage(root, volume, 0, mode),
                new WorkProperties.Files(50000000),
                new WorkProperties.Text(128, 2000, 100000),
                new ContentStorageSettings.Transfer(Duration.ofMinutes(1), 4096),
                new ContentStorageSettings.Upload(4, 2),
                new ContentStorageSettings.Download(8, 6, 4, 2),
                new ContentStorageSettings.Cleanup(
                        Duration.ofMinutes(15), batch, Duration.ofHours(24)),
                new WorkProperties.Http(1572864),
                new WorkProperties.Uses(100),
                new ContentStorageSettings.Images(262144));
    }

    private void recover(RecoverableContentFileStore store, WorkProperties p) {
        new WorkStorageRecovery(
                        store,
                        new ContentStorageRecovery(store, catalog, p.storageSettings(), tx),
                        () ->
                                files.fileCatalogConsistent()
                                        && announcements.fileCatalogConsistent()
                                        && polls.fileCatalogConsistent()
                                        && media.fileCatalogConsistent(),
                        works,
                        images,
                        new ProjectMediaIntegrity(media, tx, java.util.List.of()),
                        tx)
                .reconcile();
    }

    private Path object(UUID id) {
        return root.resolve("objects").resolve(id.toString().substring(34)).resolve(id + ".bin");
    }

    @Test
    void fullAndSizeModesReachTheLastObjectAndLastWork() throws Exception {
        var size = properties(ContentStorageSettings.VerificationMode.SIZE);
        var full = properties(ContentStorageSettings.VerificationMode.FULL);
        var coordinator = new ContentStorageCoordinator(size.storageSettings());
        var owner = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(owner, "https://auth.example", UUID.randomUUID(), false));
        var work = new UUID(0, 65);
        var last = new UUID(0, 257);
        try (var store =
                new LocalContentFileStore(
                        size.storageSettings(), coordinator, time, catalog::known)) {
            recover(store, size);
            jdbc.sql(
                            """
                INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,title,body,state,visibility,file_bytes,created_at,updated_at)
                SELECT lpad(to_hex(i),32,'0')::uuid,'PERSONAL',:owner,:owner,'work '||i,CASE WHEN i=65 THEN :body END,'DRAFT','PRIVATE',CASE WHEN i=65 THEN 257 ELSE 0 END,now(),now()
                FROM generate_series(1,65) g(i)
                """)
                    .param("owner", owner)
                    .param(
                            "body",
                            "![photo](/api/v1/works/" + work + "/files/" + last + "/content)")
                    .update();
            var sha = HexFormat.of().formatHex(ContentFileStore.sha().digest(new byte[] {1}));
            jdbc.sql(
                            """
                INSERT INTO laslog.work_files(file_id,work_id,uploader_principal_id,store_id,display_name,size,sha256,state,created_at,image_media_type,image_width,image_height)
                SELECT lpad(to_hex(i),32,'0')::uuid,:work,:owner,:volume,'file '||i,1,:hash,'ACTIVE',now(),'image/png',1,1 FROM generate_series(1,257) g(i)
                """)
                    .param("work", work)
                    .param("volume", volume)
                    .param("owner", owner)
                    .param("hash", sha)
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.work_file_uses VALUES(:work,:file,'INLINE_IMAGE'),(:work,:file,'COVER')")
                    .param("work", work)
                    .param("file", last)
                    .update();
            for (int i = 1; i <= 257; i++) {
                var path = object(new UUID(0, i));
                Files.createDirectories(path.getParent());
                Files.write(path, new byte[] {1});
            }
        }
        try (var store =
                new LocalContentFileStore(
                        size.storageSettings(), coordinator, time, catalog::known)) {
            recover(store, full);
            assertThat(store.ready()).isTrue();
            var operations =
                    new ContentStorageOperations(
                            store, catalog, resources::usage, coordinator, time);
            operations.sample();
            assertThat(operations.snapshot().usage().originals())
                    .containsExactly(
                            new ContentStorageOperations.OriginalUsage("WORK", "IMAGE", 257, 257));
            assertThat(operations.snapshot().usage().pending())
                    .isEqualTo(new ContentStorageOperations.Inventory(0, 0));
            Files.write(object(last), new byte[] {2});
            recover(store, size);
            assertThat(store.ready()).isTrue();
            assertThatThrownBy(() -> recover(store, full)).isInstanceOf(ApiException.class);
            assertThat(store.ready()).isFalse();
            Files.write(object(last), new byte[] {1});
            jdbc.sql("UPDATE laslog.works SET body='no inline image' WHERE work_id=:work")
                    .param("work", work)
                    .update();
            assertThatThrownBy(() -> recover(store, size)).isInstanceOf(ApiException.class);
            assertThat(store.ready()).isFalse();
            jdbc.sql("DELETE FROM laslog.work_file_uses WHERE purpose='INLINE_IMAGE'").update();
            recover(store, size);
            assertThat(store.ready()).isTrue();
            var orphan = new UUID(1, 1);
            Files.write(object(orphan), new byte[] {3});
            Files.setLastModifiedTime(object(orphan), FileTime.from(Instant.EPOCH));
            Files.setLastModifiedTime(object(last), FileTime.from(Instant.EPOCH));
            new ContentFileMaintenance(deletions, catalog, store, size.storageSettings(), time, tx)
                    .cleanup();
            assertThat(object(orphan)).doesNotExist();
            assertThat(object(last)).exists();
            Files.delete(object(last));
            assertThatThrownBy(() -> recover(store, size)).isInstanceOf(ApiException.class);
            assertThat(store.ready()).isFalse();
        }
    }

    @Test
    void aBusyIntentDoesNotStarveLaterIntentsOrOrphansWithABatchOfOne() throws Exception {
        var p = properties(ContentStorageSettings.VerificationMode.SIZE, 1);
        var coordinator = new ContentStorageCoordinator(p.storageSettings());
        var cutoff = Instant.parse("2026-01-01T00:00:00Z");
        var cutoffTime = new TimeAuthority(Clock.fixed(cutoff, ZoneOffset.UTC), System::nanoTime);
        var pinned = new UUID(1, 1);
        var orphan = new UUID(2, 1);
        try (var store =
                new LocalContentFileStore(p.storageSettings(), coordinator, time, catalog::known)) {
            store.initialize(null, true);
            store.markReady();
            var maintenance =
                    new ContentFileMaintenance(
                            deletions, catalog, store, p.storageSettings(), cutoffTime, tx);
            var held = store.receive(pinned, 1, new ByteArrayInputStream(new byte[] {1}));
            intent(pinned, held.sha256(), cutoff.minusSeconds(10));
            Files.setLastModifiedTime(object(pinned), FileTime.from(Instant.EPOCH));
            store.receive(orphan, 1, new ByteArrayInputStream(new byte[] {2}));
            Files.setLastModifiedTime(object(orphan), FileTime.from(Instant.EPOCH));
            try (var lease = store.pinRead(pinned, 1, held.sha256())) {
                var next = new UUID(3, 0);
                var other = store.receive(next, 1, new ByteArrayInputStream(new byte[] {3}));
                intent(next, other.sha256(), cutoff.minusSeconds(9));
                Files.setLastModifiedTime(object(next), FileTime.from(Instant.EPOCH));
                maintenance.cleanup();
                assertThat(object(orphan)).doesNotExist();
                assertThat(object(next)).exists();
                assertThat(intentAttempts(pinned)).isZero();
                assertThat(intentCode(pinned)).isEmpty();

                var laterOrphan = new UUID(2, 64);
                store.receive(laterOrphan, 1, new ByteArrayInputStream(new byte[] {2}));
                Files.setLastModifiedTime(object(laterOrphan), FileTime.from(Instant.EPOCH));
                // Keep another intent due on every pass, including one waiting behind this batch.
                for (int i = 4; i < 8; i++) {
                    var following = new UUID(i, 1);
                    var queued =
                            store.receive(following, 1, new ByteArrayInputStream(new byte[] {4}));
                    intent(following, queued.sha256(), cutoff.minusSeconds(8 - i));
                    maintenance.cleanup();
                    assertThat(object(next)).doesNotExist();
                    assertThat(object(following)).exists();
                    next = following;
                }
                assertThat(object(laterOrphan)).doesNotExist();
                try (var input = lease.open()) {
                    assertThat(input.read()).isEqualTo(1);
                }
                maintenance.cleanup();
                assertThat(object(next)).doesNotExist();
            }
            var later =
                    new TimeAuthority(
                            Clock.fixed(cutoff.plus(Duration.ofMinutes(15)), ZoneOffset.UTC),
                            System::nanoTime);
            new ContentFileMaintenance(deletions, catalog, store, p.storageSettings(), later, tx)
                    .cleanup();
            assertThat(object(pinned)).doesNotExist();
            assertThat(intentCode(pinned)).isEmpty();
            assertThat(
                            jdbc.sql(
                                            "SELECT count(*) FROM laslog.content_file_deletions WHERE store_id=:store")
                                    .param("store", volume)
                                    .query(Integer.class)
                                    .single())
                    .isZero();
        } finally {
            clearIntents();
        }
    }

    @Test
    void physicalIoFailureRemainsPendingAndIsRecordedAsAFailure() throws Exception {
        var p = properties(ContentStorageSettings.VerificationMode.SIZE, 1);
        var coordinator = new ContentStorageCoordinator(p.storageSettings());
        var id = new UUID(1, 1);
        try (var store =
                new LocalContentFileStore(p.storageSettings(), coordinator, time, catalog::known)) {
            store.initialize(null, true);
            store.markReady();
            var saved = store.receive(id, 1, new ByteArrayInputStream(new byte[] {1}));
            intent(id, saved.sha256(), time.instant().minusSeconds(1));
            var invalidVariant = object(id).resolveSibling(id + ".thumb");
            Files.createDirectory(invalidVariant);
            var maintenance =
                    new ContentFileMaintenance(
                            deletions, catalog, store, p.storageSettings(), time, tx);
            maintenance.processDeletions();
            assertThat(object(id)).exists();
            assertThat(intentAttempts(id)).isOne();
            assertThat(intentCode(id)).contains("DELETE_IO_FAILED");
            Files.delete(invalidVariant);
            maintenance.processDeletions();
            assertThat(object(id)).exists();
            assertThat(intentAttempts(id)).isOne();
        } finally {
            clearIntents();
        }
    }

    private void intent(UUID id, String sha256, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO laslog.content_file_deletions
                          (store_id,file_id,expected_size,expected_sha256,created_at,retry_at)
                        VALUES(:store,:file,1,:hash,:at,:at)
                        """)
                .param("store", volume)
                .param("file", id)
                .param("hash", sha256)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    private int intentAttempts(UUID file) {
        return jdbc.sql(
                        "SELECT attempts FROM laslog.content_file_deletions WHERE store_id=:store AND file_id=:file")
                .param("store", volume)
                .param("file", file)
                .query(Integer.class)
                .single();
    }

    private Optional<String> intentCode(UUID file) {
        return jdbc.sql(
                        "SELECT last_code FROM laslog.content_file_deletions WHERE store_id=:store AND file_id=:file")
                .param("store", volume)
                .param("file", file)
                .query(String.class)
                .optional();
    }

    private void clearIntents() {
        jdbc.sql("DELETE FROM laslog.content_file_deletions WHERE store_id=:store")
                .param("store", volume)
                .update();
    }

    @Test
    void pinnedReadAndCommitDuringSweepBothProtectOldObjects() throws Exception {
        var p = properties(ContentStorageSettings.VerificationMode.SIZE);
        var coordinator = new ContentStorageCoordinator(p.storageSettings());
        try (var store =
                new LocalContentFileStore(p.storageSettings(), coordinator, time, catalog::known)) {
            store.initialize(null, true);
            store.markReady();
            var pinned = new UUID(1, 0);
            var racing = new UUID(2, 0);
            var future = new UUID(3, 255);
            var stored = store.receive(pinned, 1, new ByteArrayInputStream(new byte[] {1}));
            store.receive(racing, 1, new ByteArrayInputStream(new byte[] {2}));
            store.receive(future, 1, new ByteArrayInputStream(new byte[] {3}));
            var cutoff = Instant.now().plusSeconds(10);
            try (var lease = store.pinRead(pinned, 1, stored.sha256());
                    var pool = Executors.newSingleThreadExecutor()) {
                var calls = new java.util.concurrent.atomic.AtomicInteger();
                var sweep =
                        pool.submit(
                                () ->
                                        store.cleanupOrphans(
                                                cutoff,
                                                ids ->
                                                        calls.getAndIncrement() == 0
                                                                ? Set.of()
                                                                : Set.of(racing),
                                                10));
                assertThat(sweep.get(5, TimeUnit.SECONDS)).isZero();
                try (var input = lease.open()) {
                    assertThat(input.read()).isEqualTo(1);
                }
                assertThat(object(racing)).exists();
            }
            // Complete the rotation, including the last shard before returning to the first.
            for (int i = 0; i < 32; i++) store.cleanupOrphans(cutoff, ids -> Set.of(racing), 10);
            assertThat(object(pinned)).doesNotExist();
            assertThat(object(future)).doesNotExist();
            assertThat(object(racing)).exists();
        }
    }
}
