package de.ibourk.ckd.fhir;

import de.ibourk.ckd.domain.Medication;
import de.ibourk.ckd.domain.Medication.Code;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Dosage;
import org.hl7.fhir.r4.model.MedicationRequest;
import org.hl7.fhir.r4.model.Resource;

/** Reads the draft medication orders an {@code order-select} hook sends. */
public final class DraftOrders {

    private static final String SNOMED = "http://snomed.info/sct";
    /** SNOMED CT routes that are not systemic: topical (6064005) and ophthalmic (54485002). */
    private static final Set<String> NON_SYSTEMIC_ROUTES = Set.of("6064005", "54485002");
    private static final Pattern NON_SYSTEMIC_ROUTE_TEXT = Pattern.compile("\\b(topical|ophthalmic|cutaneous)\\b");

    /** A selected draft order: its relative reference and the medication ordered. */
    public record DraftMedication(String reference, Medication medication) {

        public String name() {
            return medication.name();
        }
    }

    private DraftOrders() {
    }

    /**
     * The MedicationRequests the user just selected, among the draft orders. The medication is read from the order's
     * own code, or from the {@code Medication} it refers to in the draft orders or as a contained resource. A
     * medication with neither text nor codes has nothing to check and is skipped.
     */
    public static List<DraftMedication> selectedMedications(String draftOrdersJson, Collection<String> selections) {
        Bundle bundle = LabObservations.parseBundle(draftOrdersJson);
        Map<String, org.hl7.fhir.r4.model.Medication> medications = medicationsById(bundle);
        return bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(MedicationRequest.class::isInstance)
                .map(MedicationRequest.class::cast)
                .filter(order -> selections.contains(reference(order)))
                .map(order -> medication(order, medications).map(medication -> new DraftMedication(reference(order), medication)))
                .flatMap(Optional::stream)
                .toList();
    }

    private static String reference(MedicationRequest order) {
        return "MedicationRequest/" + order.getIdElement().getIdPart();
    }

    private static Map<String, org.hl7.fhir.r4.model.Medication> medicationsById(Bundle bundle) {
        Map<String, org.hl7.fhir.r4.model.Medication> byReference = new HashMap<>();
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            Resource resource = entry.getResource();
            if (resource instanceof org.hl7.fhir.r4.model.Medication medication) {
                byReference.put("Medication/" + medication.getIdElement().getIdPart(), medication);
            } else if (resource instanceof MedicationRequest order) {
                for (Resource contained : order.getContained()) {
                    if (contained instanceof org.hl7.fhir.r4.model.Medication medication) {
                        byReference.put("#" + contained.getIdElement().getIdPart(), medication);
                    }
                }
            }
        }
        return byReference;
    }

    private static Optional<Medication> medication(MedicationRequest order,
            Map<String, org.hl7.fhir.r4.model.Medication> medications) {
        CodeableConcept concept = null;
        if (order.hasMedicationCodeableConcept()) {
            concept = order.getMedicationCodeableConcept();
        } else if (order.hasMedicationReference()) {
            org.hl7.fhir.r4.model.Medication referred = medications.get(order.getMedicationReference().getReference());
            concept = referred == null ? null : referred.getCode();
        }
        if (concept == null) {
            return Optional.empty();
        }
        String name = name(concept);
        List<Code> codes = concept.getCoding().stream()
                .filter(coding -> coding.hasSystem() && coding.hasCode())
                .map(coding -> new Code(coding.getSystem(), coding.getCode()))
                .toList();
        if (name.isBlank() && codes.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Medication(name.isBlank() ? codes.get(0).value() : name, codes, nonSystemic(order)));
    }

    private static boolean nonSystemic(MedicationRequest order) {
        return order.getDosageInstruction().stream().map(Dosage::getRoute).anyMatch(route ->
                route.getCoding().stream().anyMatch(coding ->
                        SNOMED.equals(coding.getSystem()) && NON_SYSTEMIC_ROUTES.contains(coding.getCode()))
                        || route.hasText() && NON_SYSTEMIC_ROUTE_TEXT.matcher(route.getText().toLowerCase(Locale.ROOT)).find());
    }

    private static String name(CodeableConcept concept) {
        if (concept.hasText()) {
            return concept.getText();
        }
        return concept.getCoding().stream()
                .map(Coding::getDisplay)
                .filter(display -> display != null && !display.isBlank())
                .collect(Collectors.joining(" / "));
    }
}
