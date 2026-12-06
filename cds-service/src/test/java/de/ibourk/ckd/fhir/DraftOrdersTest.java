package de.ibourk.ckd.fhir;

import static de.ibourk.ckd.fhir.TestBundles.bundle;
import static de.ibourk.ckd.fhir.TestBundles.medicationOrder;
import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.domain.Medication;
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
                .containsExactly(new DraftMedication("MedicationRequest/2", Medication.named("Ibuprofen 400 mg")));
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
    void skipsAReferenceToAMedicationThatWasNotSent() {
        MedicationRequest byReference = medicationOrder("1", "x");
        byReference.setMedication(new Reference("Medication/5"));

        assertThat(DraftOrders.selectedMedications(bundle(byReference), List.of("MedicationRequest/1"))).isEmpty();
    }

    @Test
    void readsTheCodingsOfAnOrder() {
        MedicationRequest order = medicationOrder("1", null);
        order.setMedication(new CodeableConcept()
                .addCoding(new Coding(Medication.RXNORM, "6809", "metformin"))
                .addCoding(new Coding(Medication.ATC, "A10BA02", "metformin"))
                .addCoding(new Coding("http://example.org/local", null, "no code")));

        Medication medication = DraftOrders.selectedMedications(bundle(order), List.of("MedicationRequest/1"))
                .get(0).medication();

        assertThat(medication.codes()).containsExactly(
                new Medication.Code(Medication.RXNORM, "6809"), new Medication.Code(Medication.ATC, "A10BA02"));
        assertThat(medication.name()).isEqualTo("metformin / metformin / no code");
    }

    @Test
    void resolvesAMedicationResourceInTheDraftOrders() {
        org.hl7.fhir.r4.model.Medication resource = new org.hl7.fhir.r4.model.Medication();
        resource.setId("m5");
        resource.setCode(new CodeableConcept(new Coding(Medication.ATC, "M01AE01", "ibuprofen")));
        MedicationRequest order = medicationOrder("1", "x");
        order.setMedication(new Reference("Medication/m5"));

        assertThat(DraftOrders.selectedMedications(bundle(order, resource), List.of("MedicationRequest/1")))
                .extracting(draft -> draft.medication().codes())
                .containsExactly(List.of(new Medication.Code(Medication.ATC, "M01AE01")));
    }

    @Test
    void resolvesAContainedMedication() {
        org.hl7.fhir.r4.model.Medication contained = new org.hl7.fhir.r4.model.Medication();
        contained.setId("med");
        contained.setCode(new CodeableConcept().setText("Metformin 500 mg"));
        MedicationRequest order = medicationOrder("1", "x");
        order.addContained(contained);
        order.setMedication(new Reference("#med"));

        assertThat(DraftOrders.selectedMedications(bundle(order), List.of("MedicationRequest/1")))
                .extracting(DraftMedication::name)
                .containsExactly("Metformin 500 mg");
    }

    @Test
    void marksTopicalAndOphthalmicRoutesAsNonSystemic() {
        for (String route : List.of("6064005", "54485002")) {
            MedicationRequest order = medicationOrder("1", "Ibuprofen");
            order.addDosageInstruction().setRoute(new CodeableConcept(new Coding("http://snomed.info/sct", route, "route")));

            assertThat(DraftOrders.selectedMedications(bundle(order), List.of("MedicationRequest/1")).get(0).medication()
                    .nonSystemic()).as(route).isTrue();
        }
        MedicationRequest byText = medicationOrder("2", "Ibuprofen");
        byText.addDosageInstruction().setRoute(new CodeableConcept().setText("Topical"));
        MedicationRequest oral = medicationOrder("3", "Ibuprofen");
        oral.addDosageInstruction().setRoute(new CodeableConcept(new Coding("http://snomed.info/sct", "26643006", "Oral route")));

        assertThat(DraftOrders.selectedMedications(bundle(byText, oral), List.of("MedicationRequest/2", "MedicationRequest/3")))
                .extracting(draft -> draft.medication().nonSystemic())
                .containsExactly(true, false);
    }
}
