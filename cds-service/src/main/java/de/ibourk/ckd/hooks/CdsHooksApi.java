package de.ibourk.ckd.hooks;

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

    /** A hook call. Fields the service does not use, such as {@code context} and {@code fhirServer}, are ignored. */
    public record HookRequest(String hook, Map<String, JsonNode> prefetch) {
    }

    public record CardsResponse(List<Card> cards) {
    }

    public record Card(String summary, String indicator, String detail, Source source, List<Link> links) {
    }

    public record Source(String label) {
    }

    /** A link; type {@code smart} makes the EHR launch the app as a SMART app. */
    public record Link(String label, String url, String type) {
    }
}
