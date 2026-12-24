package org.las.log.work;

import static org.assertj.core.api.Assertions.*;

import java.io.*;
import java.nio.file.Path;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.time.TimeAuthority;
import org.springframework.mock.web.*;

class WorkFileReadScopeTest {
    @TempDir Path root;

    @Test
    void streamFailureReleasesRequestSlotButNotAnUnconfirmedPin() throws IOException {
        var properties =
                new WorkProperties(
                        new WorkProperties.Storage(
                                root, UUID.randomUUID(), 0, WorkProperties.VerificationMode.SIZE),
                        new WorkProperties.Files(50_000_000),
                        new WorkProperties.Text(128, 2000, 100000),
                        new WorkProperties.Transfer(Duration.ofSeconds(20), 8192),
                        new WorkProperties.Upload(4, 2),
                        new WorkProperties.Download(32, 24, 8, 4),
                        new WorkProperties.Cleanup(Duration.ofMinutes(15), 100, Duration.ofDays(1)),
                        new WorkProperties.Http(1572864),
                        new WorkProperties.Uses(100),
                        new WorkProperties.Images(262144));
        var time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        var coordinator = new ContentStorageCoordinator(properties);
        try (var store = new LocalContentFileStore(properties, coordinator, time, file -> true)) {
            store.initialize(null, true);
            store.markReady();
            var filter = new WorkFileReadScopeFilter(properties, coordinator, time);
            var file =
                    store.receive(UUID.randomUUID(), 1, new ByteArrayInputStream(new byte[] {7}));
            for (boolean closeFails : new boolean[] {false, true}) {
                var request =
                        new MockHttpServletRequest(
                                "GET",
                                "/api/v1/works/"
                                        + UUID.randomUUID()
                                        + "/files/"
                                        + file.fileId()
                                        + "/content");
                var pinned = store.pinRead(file.fileId(), 1, file.sha256());
                var broken =
                        new ContentFileStore.FileReadLease() {
                            public UUID fileId() {
                                return pinned.fileId();
                            }

                            public long length() {
                                return pinned.length();
                            }

                            public String sha256() {
                                return pinned.sha256();
                            }

                            public InputStream open() throws IOException {
                                return new FilterInputStream(pinned.open()) {
                                    public int read() throws IOException {
                                        throw new IOException("source read failed");
                                    }

                                    public void close() throws IOException {
                                        if (closeFails)
                                            throw new IOException("unconfirmed stream close");
                                        super.close();
                                    }
                                };
                            }

                            public void close() throws IOException {
                                pinned.close();
                            }
                        };
                assertThatThrownBy(
                                () ->
                                        filter.doFilter(
                                                request,
                                                new MockHttpServletResponse(),
                                                (req, res) -> {
                                                    var scope =
                                                            WorkFileReadScope.current(
                                                                    (jakarta.servlet.http
                                                                                    .HttpServletRequest)
                                                                            req);
                                                    scope.adopt(
                                                            UUID.randomUUID(),
                                                            broken,
                                                            time.proof(),
                                                            null);
                                                    scope.preflight();
                                                    assertThat(store.delete(file.fileId()))
                                                            .isFalse();
                                                    scope.binaryHandoff();
                                                    scope.open().read();
                                                }))
                        .isInstanceOf(IOException.class)
                        .hasMessage("source read failed");
                assertThat(coordinator.snapshot().downloads()).isZero();
                assertThat(store.ready()).isEqualTo(!closeFails);
                if (!closeFails)
                    try (var claim = coordinator.claimDelete(file.fileId())) {
                        assertThat(claim).isNotNull();
                    }
                // Test-only shutdown hygiene; the production read scope must not claim that close
                // succeeded.
                if (closeFails) pinned.close();
            }
            assertThat(coordinator.snapshot().ordinary().failed()).isEqualTo(2);
        }
    }
}
