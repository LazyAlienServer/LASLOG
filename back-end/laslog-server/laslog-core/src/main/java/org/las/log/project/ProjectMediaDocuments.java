package org.las.log.project;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformMutation;
import org.las.log.project.ProjectMediaService.StoredImage;
import org.las.log.project.ProjectMediaService.Upload;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exact document inventory. Callers own the business authorization, document lock, version and
 * audit.
 */
public final class ProjectMediaDocuments {
    public enum Kind {
        DESCRIPTION("description", true),
        COVER("cover", true),
        TASK("task", false),
        TASK_COMPLETION("task-completion", false),
        STAGE("stage", false),
        MILESTONE("milestone", false),
        PROJECT_POST("post", false),
        PROJECT_COMPLETION("completion", false);

        private final String path;
        private final boolean root;

        Kind(String path, boolean root) {
            this.path = path;
            this.root = root;
        }

        public String path() {
            return path;
        }

        public boolean root() {
            return root;
        }
    }

    public record Key(UUID project, Kind kind, UUID document) {
        public Key {
            Objects.requireNonNull(project);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(document);
            if (kind.root() && !project.equals(document))
                throw new IllegalArgumentException("Invalid root document key");
        }

        public static Key root(UUID project, Kind kind) {
            return new Key(project, kind, project);
        }

        public String imagePath(UUID image) {
            return "/api/v1/projects/"
                    + project
                    + "/media/"
                    + kind.path()
                    + "/"
                    + (kind.root() ? "" : document + "/")
                    + image
                    + "/content?disposition=inline";
        }
    }

    public record Budget(int maxImages, long perImageBytes, long totalBytes) {
        public static final Budget DOCUMENT =
                new Budget(Integer.MAX_VALUE, 10_000_000L, 50_000_000L);

        public Budget {
            if (maxImages < 1 || perImageBytes < 1 || totalBytes < perImageBytes)
                throw new IllegalArgumentException("Invalid media budget");
        }
    }

    /** base is the owning command's canonical version tuple, not a browser permission proof. */
    public record AttemptOwner(UUID project, Kind kind, UUID principal, UUID target, String base) {
        public AttemptOwner {
            Objects.requireNonNull(project);
            Objects.requireNonNull(principal);
            Objects.requireNonNull(target);
            if (kind != Kind.PROJECT_POST && kind != Kind.PROJECT_COMPLETION
                    || base == null
                    || base.isEmpty()
                    || base.length() > 240)
                throw new IllegalArgumentException("Invalid prospective document owner");
        }

        Key key(UUID id) {
            return new Key(project, kind, id);
        }
    }

    public record Content(boolean exists, String markdown) {}

    public record Capacity(
            Integer maxImages,
            int usedImages,
            long perImageBytes,
            long totalBytes,
            long usedBytes) {}

    /** Required for every live later-module kind; an unknown or missing source fails recovery. */
    public interface OwnerProbe {
        Kind kind();

        Budget budget();

        Content content(Key key);

        /** Verify independently stored references whose owner might not have a ledger row. */
        void verifySources();
    }

    public record UploadPlan(
            Key key,
            UUID principal,
            UUID uploadKey,
            long size,
            Budget budget,
            AttemptOwner attempt) {}

    private static final Duration GRACE = Duration.ofDays(7);
    private final ProjectMediaMapper media;
    private final ProjectMediaStorage storage;
    private final ProjectMembershipMapper membership;
    private final PlatformMutation platform;
    private final TimeAuthority time;
    private final TransactionTemplate tx;

    public ProjectMediaDocuments(
            ProjectMediaMapper media,
            ProjectMediaStorage storage,
            ProjectMembershipMapper membership,
            PlatformMutation platform,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        this.media = media;
        this.storage = storage;
        this.membership = membership;
        this.platform = platform;
        this.time = time;
        tx = new TransactionTemplate(transactions);
    }

    /** Call from the first authorized image upload, never from a form inspection. */
    public Key reserve(AttemptOwner owner, UUID existingDocument, Instant now) {
        transaction();
        if (existingDocument != null) {
            var key = owner.key(existingDocument);
            requireAttempt(key, owner, now);
            return key;
        }
        var key = owner.key(BusinessIds.at(now));
        required(media.reserve(key, owner, now.plus(GRACE)));
        return key;
    }

    public UploadPlan prepare(
            Key key,
            UUID principal,
            UUID uploadKey,
            long size,
            Budget budget,
            AttemptOwner attempt,
            Instant now) {
        transaction();
        if (size < 1 || size > budget.perImageBytes()) limit();
        checkUploadScope(key, principal, attempt, now);
        var prior = upload(key, principal, uploadKey);
        if (prior != null && !expired(prior, now)) conflict();
        capacity(key, size, budget, prior);
        return new UploadPlan(key, principal, uploadKey, size, budget, attempt);
    }

    /**
     * The owner obtains a second current proof and lock and invokes the supplied commit in that
     * transaction.
     */
    public Upload stage(
            UploadPlan plan,
            InputStream input,
            Function<Function<Instant, Upload>, Upload> reauthorize) {
        var key = plan.key();
        try {
            return storage.upload(
                    plan.principal(),
                    plan.uploadKey(),
                    key + ":" + plan.size(),
                    plan.size(),
                    input,
                    image ->
                            reauthorize.apply(
                                    at -> {
                                        transaction();
                                        checkUploadScope(key, plan.principal(), plan.attempt(), at);
                                        if (plan.attempt() == null && media.document(key) == null)
                                            required(media.bind(key));
                                        var prior = upload(key, plan.principal(), plan.uploadKey());
                                        if (prior != null
                                                && !media.retire(
                                                        key.project(),
                                                        prior.imageId(),
                                                        at.minus(GRACE),
                                                        at)) conflict();
                                        capacity(key, image.size(), plan.budget(), null);
                                        if (key.kind() == Kind.COVER && image.animated())
                                            throw new ApiException(
                                                    ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
                                        required(media.inventory(key.project(), image, at));
                                        required(
                                                media.insert(
                                                        key.project(),
                                                        key.kind().name(),
                                                        key.document(),
                                                        image,
                                                        plan.principal(),
                                                        plan.uploadKey(),
                                                        at));
                                        return new Upload(image.id(), true);
                                    }));
        } catch (IOException failure) {
            throw new ApiException(ApiErrorCode.FILE_TRANSFER_FAILED);
        }
    }

    public Upload uploaded(
            Key key, UUID principal, UUID request, AttemptOwner attempt, Instant now) {
        transaction();
        checkUploadScope(key, principal, attempt, now);
        var existing = upload(key, principal, request);
        return existing == null || expired(existing, now)
                ? new Upload(null, false)
                : new Upload(existing.imageId(), true);
    }

    /**
     * Exact live document save; call within the owning business command, before its required audit
     * and receipt.
     */
    public void adopt(Key key, String markdown, Budget budget, Instant now) {
        adoptReferences(key, ProjectMediaReferences.images(key, markdown), budget, now);
    }

    /**
     * The real owner row must have been inserted by the domain in this transaction so the FK can
     * bind it.
     */
    public void adopt(Key key, AttemptOwner attempt, String markdown, Budget budget, Instant now) {
        transaction();
        requireAttempt(key, attempt, now);
        required(media.adoptAttempt(key, attempt, now));
        adopt(key, markdown, budget, now);
    }

    void adoptCover(Key key, UUID cover, Instant now) {
        adoptReferences(key, cover == null ? Set.of() : Set.of(cover), Budget.DOCUMENT, now);
    }

    private void adoptReferences(Key key, Set<UUID> refs, Budget budget, Instant now) {
        transaction();
        var document = media.document(key);
        if (document == null && refs.isEmpty()) return;
        if (document == null || !"BOUND".equals(document.state())) missing();
        if (refs.size() > budget.maxImages()) limit();
        var pending = new HashSet<>(refs);
        var rows = media.referenced(key.project(), key.kind().name(), key.document(), refs);
        long bytes = 0;
        for (var image : rows) {
            if (!refs.contains(image.imageId()) || expired(image, now)) continue;
            pending.remove(image.imageId());
            if (image.size() > budget.perImageBytes() || bytes > budget.totalBytes() - image.size())
                limit();
            bytes += image.size();
        }
        if (!pending.isEmpty()) missing();
        for (var image : rows) {
            if (image.unreferencedAt() == null && !refs.contains(image.imageId()))
                reference(key, image.imageId(), now);
        }
        for (var image : rows) {
            if (image.unreferencedAt() != null && refs.contains(image.imageId()))
                reference(key, image.imageId(), null);
        }
    }

    /**
     * Before a hard owner delete: detach the FK and hide bytes, retaining the existing grace and
     * deletion queue.
     */
    public void release(Key key, Instant now) {
        transaction();
        var document = media.document(key);
        if (document == null) return;
        if (!"BOUND".equals(document.state())) missing();
        media.unlinkAll(key, now);
        required(media.release(key));
    }

    /** The caller has already confirmed current read authority for this exact document. */
    public StoredImage published(Key key, UUID image) {
        transaction();
        return current(key, image);
    }

    /** For an already-authorized, current project projection only. */
    UUID coverReference(UUID project) {
        transaction();
        return media.cover(project);
    }

    public StoredImage currentCover(UUID project, UUID supplied) {
        transaction();
        UUID current = media.cover(project);
        if (current == null || supplied != null && !current.equals(supplied)) missing();
        return current(Key.root(project, Kind.COVER), current);
    }

    private StoredImage current(Key key, UUID image) {
        var stored = media.visible(key.project(), key.kind().name(), key.document(), image);
        if (stored == null) missing();
        return stored;
    }

    public int expireBatch(int maximum) {
        if (maximum < 1 || maximum > 100)
            throw new IllegalArgumentException("Invalid media expiry batch");
        Instant cutoff = now().minus(GRACE);
        var due = tx.execute(s -> media.due(cutoff, maximum));
        int retired = 0;
        for (var row : Objects.requireNonNull(due))
            if (Boolean.TRUE.equals(
                    tx.execute(
                            s -> {
                                if (!platform.exclusiveGate()) unavailable();
                                if (membership.lock(row.projectId()) == null) return false;
                                Instant at = now();
                                return media.retire(
                                        row.projectId(), row.imageId(), at.minus(GRACE), at);
                            }))) retired++;
        var empty = tx.execute(s -> media.emptyExpired(now(), maximum));
        for (var row : Objects.requireNonNull(empty))
            tx.executeWithoutResult(
                    s -> {
                        if (!platform.exclusiveGate()) unavailable();
                        if (membership.lock(row.project()) != null) media.forget(key(row), now());
                    });
        return retired;
    }

    private void checkUploadScope(Key key, UUID principal, AttemptOwner attempt, Instant now) {
        if (attempt != null) {
            if (!principal.equals(attempt.principal())) missing();
            requireAttempt(key, attempt, now);
            return;
        }
        var document = media.document(key);
        if (document != null && !"BOUND".equals(document.state())) missing();
    }

    private void requireAttempt(Key key, AttemptOwner attempt, Instant now) {
        if (!attempt.key(key.document()).equals(key)) missing();
        var row = media.document(key);
        if (row == null
                || !"STAGING".equals(row.state())
                || !attempt.principal().equals(row.principal())
                || !attempt.target().equals(row.target())
                || !attempt.base().equals(row.base())
                || !now.isBefore(row.until())) missing();
        time.before(row.until());
    }

    public Capacity capacity(Key key, Budget budget) {
        transaction();
        var used = media.usage(key);
        return new Capacity(
                budget.maxImages() == Integer.MAX_VALUE ? null : budget.maxImages(),
                used.images(),
                budget.perImageBytes(),
                budget.totalBytes(),
                used.bytes());
    }

    private void capacity(Key key, long size, Budget budget, StoredImage expired) {
        var usage = media.usage(key);
        if (usage.images() - (expired == null ? 0 : 1) >= budget.maxImages()
                || usage.bytes() - (expired == null ? 0 : expired.size())
                        > budget.totalBytes() - size) limit();
    }

    private void reference(Key key, UUID image, Instant at) {
        required(media.reference(key.project(), key.kind().name(), key.document(), image, at));
    }

    private StoredImage upload(Key key, UUID principal, UUID uploadKey) {
        return media.upload(key.project(), key.kind().name(), key.document(), principal, uploadKey);
    }

    private static boolean expired(StoredImage image, Instant now) {
        return image.unreferencedAt() != null && !now.isBefore(image.unreferencedAt().plus(GRACE));
    }

    private static Key key(ProjectMediaMapper.DocumentRow row) {
        return new Key(row.project(), row.kind(), row.document());
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void transaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Project media needs its owner transaction");
    }

    private static void required(int count) {
        if (count != 1) unavailable();
    }

    private static void limit() {
        throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
