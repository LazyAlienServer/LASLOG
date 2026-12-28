package org.las.log.project;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Image;
import org.commonmark.parser.Parser;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;

public final class ProjectMediaReferences {
    private static final String ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern OWNER_ROUTE =
            Pattern.compile("/api/v1/projects/" + ID + "/media/.*");
    private static final Pattern IMAGE =
            Pattern.compile("(" + ID + ")/content\\?disposition=inline$");
    private static final Parser MARKDOWN = Parser.builder().build();

    private ProjectMediaReferences() {}

    public static Set<UUID> description(UUID project, String markdown) {
        return images(Key.root(project, Kind.DESCRIPTION), markdown);
    }

    public static Set<UUID> images(Key key, String markdown) {
        if (markdown == null) return Set.of();
        var references = new HashSet<UUID>();
        MARKDOWN.parse(markdown)
                .accept(
                        new AbstractVisitor() {
                            @Override
                            public void visit(Image image) {
                                String destination = image.getDestination();
                                if (destination.startsWith("laslog-draft-image:"))
                                    throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                                if (!OWNER_ROUTE.matcher(destination).matches()) return;
                                var matched = IMAGE.matcher(destination);
                                if (!matched.find())
                                    throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                                UUID file = UUID.fromString(matched.group(1));
                                if (!key.imagePath(file).equals(destination))
                                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                references.add(file);
                            }
                        });
        return references;
    }
}
