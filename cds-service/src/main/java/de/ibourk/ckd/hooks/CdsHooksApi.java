package de.ibourk.ckd.hooks;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** The parts of the CDS Hooks 2.0 JSON API this service uses. */
public final class CdsHooksApi {

    private CdsHooksApi() {
    }

    public record Discovery(List<Service> services) {
    }

    public record Service(String hook, String id, String title, String description, Map<String, String> prefetch) {
    }

    /** A hook call. Fields the service does not use, such as {@code fhirServer}, are ignored. */
    public record HookRequest(String hook, Map<String, JsonNode> context, Map<String, JsonNode> prefetch) {
    }

    public record CardsResponse(List<Card> cards) {
    }

    /** {@code selectionBehavior} is required when the card has suggestions, and left out otherwise. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Card(
            String summary,
            String indicator,
            String detail,
            Source source,
            List<Suggestion> suggestions,
            String selectionBehavior,
            List<Link> links) {
    }

    public record Source(String label) {
    }

    /** A change the clinician can accept with one click. */
    public record Suggestion(String label, List<Action> actions) {
    }

    /**
     * {@code create} carries a FHIR resource (as JSON, encoded by HAPI); {@code delete} names the resource by its
     * relative reference, such as {@code MedicationRequest/123}.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Action(String type, String description, @JsonRawValue String resource, String resourceId) {

        static Action create(String description, String resourceJson) {
            return new Action("create", description, resourceJson, null);
        }

        static Action delete(String description, String reference) {
            return new Action("delete", description, null, reference);
        }
    }

    /** A link; type {@code smart} makes the EHR launch the app as a SMART app. */
    public record Link(String label, String url, String type) {
    }
}
