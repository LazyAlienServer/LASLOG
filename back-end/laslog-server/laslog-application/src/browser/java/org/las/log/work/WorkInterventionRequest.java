package org.las.log.work;

import static org.las.log.api.BrowserRequest.text;

import java.util.List;
import org.las.log.project.ProjectAuthority.InterventionContext;
import tools.jackson.databind.JsonNode;

final class WorkInterventionRequest {
    static final List<String> INTERVENTION_FIELDS = List.of("context", "reason");

    private WorkInterventionRequest() {}

    static List<String> interventionFields(boolean intervention) {
        return intervention ? INTERVENTION_FIELDS : List.of();
    }

    static InterventionContext intervention(JsonNode body, boolean platform) {
        return platform
                ? new InterventionContext(text(body, "context"), text(body, "reason"))
                : null;
    }
}
