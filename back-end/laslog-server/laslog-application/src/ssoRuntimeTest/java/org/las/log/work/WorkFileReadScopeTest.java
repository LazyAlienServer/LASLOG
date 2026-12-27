package org.las.log.work;

import static org.assertj.core.api.Assertions.*;

import jakarta.servlet.http.HttpServletRequest;
import java.io.*;
import java.nio.file.Path;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.BinaryResponse;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageSettings;
import org.las.log.storage.LocalContentFileStore;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.time.TimeAuthority;
import org.springframework.mock.web.*;
import tools.jackson.databind.json.JsonMapper;

class WorkFileReadScopeTest {
    @TempDir Path root;

    @Test
    void jsonErrorCannotOverwriteHandedOffBytesBeforeServletCommit() throws IOException {
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var errors = new ApiErrorWriter(JsonMapper.builder().build());
        byte[] bytes = {1, 2, 3};
        response.getOutputStream().write(bytes);
        BinaryResponse.handoff(request);

        assertThat(response.isCommitted()).isFalse();
        assertThatThrownBy(
                        () ->
                                errors.write(
                                        request, response, ApiErrorCode.FILE_STORAGE_UNAVAILABLE))
                .isInstanceOf(IOException.class)
                .hasMessage("Binary response cannot be replaced with JSON");
        assertThat(response.getContentAsByteArray()).containsExactly(bytes);
    }

    @Test
    void streamFailureReleasesRequestSlotButNotAnUnconfirmedPin() throws IOException {
        var properties =
                new WorkProperties(
                        new ContentStorageSettings.Storage(
                                root,
                                UUID.randomUUID(),
                                0,
                                ContentStorageSettings.VerificationMode.SIZE),
                        new WorkProperties.Files(50_000_000),
                        new WorkProperties.Text(128, 2000, 100000),
                        new ContentStorageSettings.Transfer(Duration.ofSeconds(20), 8192),
                        new ContentStorageSettings.Upload(4, 2),
                        new ContentStorageSettings.Download(32, 24, 8, 4),
                        new ContentStorageSettings.Cleanup(
                                Duration.ofMinutes(15), 100, Duration.ofDays(1)),
                        new WorkProperties.Http(1572864),
                        new WorkProperties.Uses(100),
                        new ContentStorageSettings.Images(262144));
        var time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        var coordinator = new ContentStorageCoordinator(properties.storageSettings());
        try (var store =
                new LocalContentFileStore(
                        properties.storageSettings(), coordinator, time, file -> true)) {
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
                                                            ContentFileReadScope.current(
                                                                    (HttpServletRequest) req);
                                                    scope.adopt(
                                                            UUID.randomUUID(),
                                                            broken,
                                                            time.proof(),
                                                            null);
                                                    scope.preflight();
                                                    assertThat(store.delete(file.fileId()))
                                                            .isFalse();
                                                    BinaryResponse.handoff(
                                                            (HttpServletRequest) req);
                                                    scope.response(
                                                                    "file",
                                                                    "application/octet-stream",
                                                                    ReadMode.ATTACHMENT)
                                                            .resource()
                                                            .getInputStream()
                                                            .read();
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
