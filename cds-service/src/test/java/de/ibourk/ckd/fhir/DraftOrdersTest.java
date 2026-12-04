package de.ibourk.ckd.fhir;

import static de.ibourk.ckd.fhir.TestBundles.bundle;
import static de.ibourk.ckd.fhir.TestBundles.medicationOrder;
import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.fhir.DraftOrders.DraftMedication;
import java.util.List;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.MedicationRequest;
import org.hl7.fhir.r4.model.Reference;
import org.junit.jupiter.api.Test;

class DraftOrdersTest {

    @Test
    void readsOnlyTheSelectedOrders() {
        String draftOrders = bundle(medicationOrder("1", "Metformin 500 mg tablet"), medicationOrder("2", "Ibuprofen 400 mg"));

        assertThat(DraftOrders.selectedMedications(draftOrders, List.of("MedicationRequest/2")))
                .containsExactly(new DraftMedication("MedicationRequest/2", "Ibuprofen 400 mg"));
    }

    @Test
    void fallsBackToTheCodingDisplay() {
        MedicationRequest coded = medicationOrder("1", null);
        coded.setMedication(new CodeableConcept(new Coding("http://www.nlm.nih.gov/research/umls/rxnorm", "861007",
                "metformin hydrochloride 500 MG Oral Tablet")));

        assertThat(DraftOrders.selectedMedications(bundle(coded), List.of("MedicationRequest/1")))
                .extracting(DraftMedication::name)
                .containsExactly("metformin hydrochloride 500 MG Oral Tablet");
    }

    @Test
    void skipsMedicationsGivenOnlyByReference() {
        MedicationRequest byReference = medicationOrder("1", "x");
        byReference.setMedication(new Reference("Medication/5"));

        assertThat(DraftOrders.selectedMedications(bundle(byReference), List.of("MedicationRequest/1"))).isEmpty();
    }
}
