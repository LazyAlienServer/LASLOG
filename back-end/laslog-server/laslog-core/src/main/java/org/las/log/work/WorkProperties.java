package org.las.log.work;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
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
    public enum VerificationMode {
        SIZE,
        FULL
    }

    public record Storage(
            Path root,
            UUID id,
            @DefaultValue("1073741824") long minFreeBytes,
            @DefaultValue("SIZE") VerificationMode verificationMode) {
        public Storage {
            if (minFreeBytes < 0 || verificationMode == null) invalid();
        }
    }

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

    public record Transfer(
            @DefaultValue("PT30M") Duration softTimeout, @DefaultValue("65536") int bufferBytes) {
        public Transfer {
            duration(softTimeout);
            positive(bufferBytes);
        }
    }

    public record Upload(
            @DefaultValue("4") int concurrent, @DefaultValue("2") int perActorConcurrent) {
        public Upload {
            positive(concurrent);
            positive(perActorConcurrent);
        }
    }

    public record Download(
            @DefaultValue("32") int concurrent,
            @DefaultValue("24") int nonPreviewConcurrent,
            @DefaultValue("8") int perActorConcurrent,
            @DefaultValue("4") int perActorNonPreviewConcurrent) {
        public Download {
            positive(concurrent);
            positive(nonPreviewConcurrent);
            positive(perActorConcurrent);
            positive(perActorNonPreviewConcurrent);
        }

        int ordinaryLimit() {
            return Math.min(concurrent, nonPreviewConcurrent);
        }

        int actorLimit() {
            return Math.min(concurrent, perActorConcurrent);
        }

        int actorOrdinaryLimit() {
            return Math.min(Math.min(actorLimit(), ordinaryLimit()), perActorNonPreviewConcurrent);
        }
    }

    public record Cleanup(
            @DefaultValue("PT15M") Duration interval,
            @DefaultValue("100") int batch,
            @DefaultValue("PT24H") Duration orphanGrace) {
        public Cleanup {
            duration(interval);
            positive(batch);
            duration(orphanGrace);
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

    public record Images(@DefaultValue("262144") int headerMaxBytes) {
        public Images {
            positive(headerMaxBytes);
        }
    }

    private static void positive(int n) {
        if (n <= 0) invalid();
    }

    private static void duration(Duration value) {
        if (value == null || value.isZero() || value.isNegative()) invalid();
        try {
            value.toNanos();
        } catch (ArithmeticException overflow) {
            invalid();
        }
    }

    private static void invalid() {
        throw new IllegalArgumentException("Invalid laslog.work configuration");
    }
}
