package org.las.log.reference;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;

/** Called within the source owner's existing authorization, lock and commit boundary. */
public final class ReferenceDocuments {
    private static final int MAX_TARGETS = 100;
    private static final String UNAVAILABLE = "资源不可用";

    public record Reading(String markdown, List<ReferenceProjection> resources) {}

    /** The bounded syntactic reference graph; only the parser can construct one. */
    public static final class Prepared {
        private final String markdown;
        private final List<ReferenceMarkdown.Occurrence> occurrences;
        private final List<ReferenceKey> targets;

        private Prepared(
                String markdown,
                List<ReferenceMarkdown.Occurrence> occurrences,
                List<ReferenceKey> targets) {
            this.markdown = markdown;
            this.occurrences = occurrences;
            this.targets = targets;
        }

        public List<ReferenceKey> targets() {
            return targets;
        }

        public String summarySource() {
            return ReferenceMarkdown.stripForSummary(markdown, occurrences);
        }
    }

    private final ReferenceMapper index;
    private final ReferenceResolver resolver;

    public ReferenceDocuments(ReferenceMapper index, ReferenceResolver resolver) {
        this.index = index;
        this.resolver = resolver;
    }

    /** No I/O or viewer-derived state. The owner persists the exact Markdown it prepared. */
    public static Prepared prepare(String markdown) {
        var occurrences = ReferenceMarkdown.occurrences(markdown);
        var keys = new LinkedHashSet<ReferenceKey>();
        for (var occurrence : occurrences) keys.add(occurrence.key());
        if (keys.size() > MAX_TARGETS) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return new Prepared(markdown, occurrences, List.copyOf(keys));
    }

    private static Set<ReferenceKey> implicitTargets(
            List<ReferenceMarkdown.Occurrence> occurrences) {
        var keys = new LinkedHashSet<ReferenceKey>();
        for (var occurrence : occurrences)
            if (occurrence.implicitLabel()) keys.add(occurrence.key());
        return keys;
    }

    public void replace(
            ResourceReader publisher, ReferenceSource source, String markdown, boolean freeze) {
        replace(publisher, source, prepare(markdown), freeze);
    }

    /** Owner locks the logical document before calling; snapshots are made only at publication. */
    public void replace(
            ResourceReader publisher, ReferenceSource source, Prepared prepared, boolean freeze) {
        var keys = prepared.targets();
        Long document = index.document(source);
        if (document != null && freeze) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (keys.isEmpty()) {
            if (document != null) index.removeEdges(document);
            return;
        }
        var implicit = freeze ? implicitTargets(prepared.occurrences) : Set.<ReferenceKey>of();
        Map<ReferenceKey, ReferenceProjection> authorized =
                implicit.isEmpty() ? Map.of() : resolver.read(publisher, implicit);
        var edges = new ArrayList<ReferenceMapper.Edge>(keys.size());
        for (var key : keys) {
            var resource = authorized.get(key);
            edges.add(
                    new ReferenceMapper.Edge(
                            key.kind(), key.id(), resource == null ? null : resource.title()));
        }
        if (document == null) document = index.create(source);
        else index.removeEdges(document);
        if (document == null || index.insertEdges(document, edges) != edges.size()) {
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
    }

    public List<ReferenceProjection> qualify(ResourceReader caller, List<ReferenceKey> keys) {
        if (keys.isEmpty()
                || keys.size() > MAX_TARGETS
                || new LinkedHashSet<>(keys).size() != keys.size()) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        return List.copyOf(resolver.read(caller, keys).values());
    }

    public boolean tracked(ReferenceSource source, String markdown) {
        return markdown != null && markdown.indexOf(':') >= 0 && index.document(source) != null;
    }

    /** A source owner's approved project page can ask for all markers in a single statement. */
    public Set<UUID> scopedDocuments(UUID project, ReferenceSource.Field field) {
        return Set.copyOf(index.scopedDocuments(project, field));
    }

    /**
     * Stable entity reads never carry indexed Markdown. The authorized body routes own its two
     * projections.
     */
    public static String neutralBody(String markdown, boolean tracked) {
        return tracked && markdown != null ? "" : markdown;
    }

    /**
     * The read page can explicitly request this no-store projection, independently of CAS
     * validators.
     */
    public Reading read(
            ResourceReader reader, ReferenceSource source, String markdown, boolean frozen) {
        if (markdown == null || markdown.indexOf(':') < 0) return new Reading(markdown, null);
        var document = index.document(source);
        if (document == null) return new Reading(markdown, null);
        var edges = index.edges(document);
        var keys = edges.stream().map(ReferenceMapper.Edge::key).toList();
        var readable = resolver.read(reader, keys);
        var occurrences = ReferenceMarkdown.occurrences(markdown);
        var implicit = frozen ? implicitTargets(occurrences) : Set.<ReferenceKey>of();
        var resources = new ArrayList<ReferenceProjection>(readable.size());
        for (var edge : edges) {
            var projection = readable.get(edge.key());
            if (projection != null)
                resources.add(
                        implicit.contains(edge.key())
                                ? projection.withFrozenLabel(
                                        edge.frozenTitle() == null
                                                ? UNAVAILABLE
                                                : edge.frozenTitle())
                                : projection);
        }
        return new Reading(
                ReferenceMarkdown.redact(markdown, occurrences, readable::containsKey), resources);
    }
}
