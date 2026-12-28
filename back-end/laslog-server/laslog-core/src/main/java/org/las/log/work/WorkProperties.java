package org.las.log.work;

import org.las.log.storage.ContentStorageSettings;
import org.las.log.storage.ContentStorageSettings.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Single-instance limits. Storage identity is deliberately supplied by the operator. */
@ConfigurationProperties("laslog.work")
public record WorkProperties(
        @DefaultValue Storage storage,
        @DefaultValue Files files,
        @DefaultValue Text text,
        @DefaultValue Transfer transfer,
        @DefaultValue Upload upload,
        @DefaultValue Download download,
        @DefaultValue Cleanup cleanup,
        @DefaultValue Http http,
        @DefaultValue Uses uses,
        @DefaultValue Images images) {
    public record Files(@DefaultValue("50000000") long maxTotalBytes) {
        public Files {
            if (maxTotalBytes <= 0 || maxTotalBytes >= 2_000_000_000L) invalid();
        }
    }

    public record Text(
            @DefaultValue("128") int titleMaxCodepoints,
            @DefaultValue("2000") int summaryMaxCodepoints,
            @DefaultValue("100000") int bodyMaxCodepoints) {
        public Text {
            positive(titleMaxCodepoints);
            positive(summaryMaxCodepoints);
            positive(bodyMaxCodepoints);
        }
    }

    public record Http(@DefaultValue("1572864") int jsonMaxBytes) {
        public Http {
            positive(jsonMaxBytes);
        }
    }

    public record Uses(@DefaultValue("100") int batchMax) {
        public Uses {
            positive(batchMax);
        }
    }

    public ContentStorageSettings storageSettings() {
        return new ContentStorageSettings(storage, transfer, upload, download, cleanup, images);
    }

    private static void positive(int n) {
        if (n <= 0) invalid();
    }

    private static void invalid() {
        throw new IllegalArgumentException("Invalid laslog.work configuration");
    }
}
