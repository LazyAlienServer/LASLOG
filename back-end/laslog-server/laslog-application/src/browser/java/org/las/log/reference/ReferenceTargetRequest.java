package org.las.log.reference;

import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.text;
import static org.las.log.api.BrowserRequest.uuid;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** The reference-target lookup input used by each resource's editing endpoint. */
public final class ReferenceTargetRequest {
    private ReferenceTargetRequest() {}

    public static List<ReferenceKey> parse(JsonNode body) {
        fields(body, "targets");
        var items = body.get("targets");
        if (!items.isArray() || items.size() < 1 || items.size() > 100) invalid();
        var keys = new ArrayList<ReferenceKey>(items.size());
        for (var item : items) {
            fields(item, "kind", "id");
            keys.add(
                    new ReferenceKey(
                            ReferenceKey.fromDirective(text(item, "kind")),
                            uuid(text(item, "id"))));
        }
        return keys;
    }
}
