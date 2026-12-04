package de.ibourk.ckd.fhir;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.MedicationRequest;

/** Reads the draft medication orders an {@code order-select} hook sends. */
public final class DraftOrders {

    /** A selected draft order: its relative reference and the medication as text. */
    public record DraftMedication(String reference, String name) {
    }

    private DraftOrders() {
    }

    /**
     * The MedicationRequests the user just selected, among the draft orders. Medications given only by reference
     * have no text to check and are skipped.
     */
    public static List<DraftMedication> selectedMedications(String draftOrdersJson, Collection<String> selections) {
        Bundle bundle = LabObservations.parseBundle(draftOrdersJson);
        return bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(MedicationRequest.class::isInstance)
                .map(MedicationRequest.class::cast)
                .filter(order -> selections.contains("MedicationRequest/" + order.getIdElement().getIdPart()))
                .filter(MedicationRequest::hasMedicationCodeableConcept)
                .map(order -> new DraftMedication(
                        "MedicationRequest/" + order.getIdElement().getIdPart(),
                        text(order.getMedicationCodeableConcept())))
                .filter(medication -> !medication.name().isBlank())
                .toList();
    }

    private static String text(CodeableConcept concept) {
        if (concept.hasText()) {
            return concept.getText();
        }
        return concept.getCoding().stream()
                .map(Coding::getDisplay)
                .filter(display -> display != null && !display.isBlank())
                .collect(Collectors.joining(" / "));
    }
}
