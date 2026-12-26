package org.las.log.poll;

import static org.las.log.api.BrowserRequest.text;

import java.util.List;
import org.las.log.project.ProjectAuthority.InterventionContext;
import tools.jackson.databind.JsonNode;

final class PollInterventionRequest {
    private PollInterventionRequest() {}

    static List<String> interventionFields(boolean intervention) {
        return intervention ? List.of("context", "reason") : List.of();
    }

    static InterventionContext intervention(JsonNode body, boolean platform) {
        return platform
                ? new InterventionContext(text(body, "context"), text(body, "reason"))
                : null;
    }
}
