package de.ibourk.ckd.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.domain.RenalDosing.DrugAlert;
import de.ibourk.ckd.domain.RenalDosing.Severity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RenalDosingTest {

    private static Optional<DrugAlert> check(String medication, double egfr) {
        return RenalDosing.check(Medication.named(medication), new Reading(egfr, LocalDate.parse("2026-01-01")));
    }

    @Test
    void metforminIsContraindicatedBelow30() {
        assertThat(check("Metformin 500 mg tablet", 29.9)).map(DrugAlert::severity).contains(Severity.CRITICAL);
    }

    @Test
    void metforminIsCappedFrom30To44() {
        DrugAlert alert = check("metformin hydrochloride 1000 MG", 30).orElseThrow();

        assertThat(alert.severity()).isEqualTo(Severity.WARNING);
        assertThat(alert.summary()).contains("1000 mg/day");
        assertThat(check("metformin", 44.9)).isPresent();
        assertThat(check("metformin", 45)).isEmpty();
    }

    @Test
    void nsaidsAreAvoidedBelow30AndLimitedBelow60() {
        assertThat(check("Ibuprofen 400 mg", 25)).map(DrugAlert::severity).contains(Severity.CRITICAL);
        assertThat(check("Naproxen 250 mg", 50)).map(DrugAlert::severity).contains(Severity.WARNING);
        assertThat(check("Naproxen 250 mg", 60)).isEmpty();
    }

    private static Optional<DrugAlert> check(Medication medication, double egfr) {
        return RenalDosing.check(medication, new Reading(egfr, LocalDate.parse("2026-01-01")));
    }

    private static Medication coded(String name, String system, String code) {
        return new Medication(name, List.of(new Medication.Code(system, code)), false);
    }

    @ParameterizedTest(name = "{0} {1} is {2}")
    @CsvSource({
        "http://www.nlm.nih.gov/research/umls/rxnorm, 6809, metformin",
        "http://www.nlm.nih.gov/research/umls/rxnorm, 5640, ibuprofen",
        "http://www.nlm.nih.gov/research/umls/rxnorm, 7258, naproxen",
        "http://www.nlm.nih.gov/research/umls/rxnorm, 3355, diclofenac",
        "http://www.nlm.nih.gov/research/umls/rxnorm, 35827, ketorolac",
        "http://www.nlm.nih.gov/research/umls/rxnorm, 140587, celecoxib",
        "http://www.whocc.no/atc, A10BA02, metformin",
        "http://www.whocc.no/atc, M01AE01, ibuprofen",
        "http://www.whocc.no/atc, M01AE02, naproxen",
        "http://www.whocc.no/atc, M01AB05, diclofenac",
        "http://www.whocc.no/atc, M01AB15, ketorolac",
        "http://www.whocc.no/atc, M01AH01, celecoxib",
    })
    void recognisesCodedDrugsWithoutAnyText(String system, String code, String drug) {
        // the order's name says nothing about the drug: only the code does
        DrugAlert alert = check(coded("Order 4711", system, code), 20).orElseThrow();

        assertThat(alert.severity()).isEqualTo(Severity.CRITICAL);
        assertThat(alert.summary().toLowerCase()).contains(drug);
    }

    @Test
    void recognisesMetforminCombinationsAndNsaidFamiliesByAtc() {
        assertThat(check(coded("Janumet", Medication.ATC, "A10BD07"), 20)).isPresent();
        assertThat(check(coded("Meloxicam 15 mg", Medication.ATC, "M01AC06"), 20)).isPresent();
        assertThat(check(coded("Glucosamine", Medication.ATC, "M01AX05"), 20)).isEmpty();
        assertThat(check(coded("Sitagliptin", Medication.ATC, "A10BH01"), 20)).isEmpty();
    }

    @Test
    void anUnrecognisedCodeLeavesTheDecisionToTheText() {
        // an RxNorm clinical-drug code (SCD) is not in the table, but the text names the ingredient
        Medication scd = coded("Metformin hydrochloride 500 MG Oral Tablet", Medication.RXNORM, "861007");

        assertThat(check(scd, 20)).map(DrugAlert::severity).contains(Severity.CRITICAL);
        assertThat(check(coded("Paracetamol 500 mg", Medication.RXNORM, "161"), 20)).isEmpty();
    }

    @Test
    void aRecognisedCodeWinsOverTheText() {
        assertThat(check(coded("Paracetamol 500 mg", Medication.RXNORM, "6809"), 20)).isPresent();
    }

    @Test
    void topicalAndEyeDropProductsAreNotFlagged() {
        Medication byRoute = new Medication("Ibuprofen", List.of(new Medication.Code(Medication.RXNORM, "5640")), true);

        assertThat(check(byRoute, 20)).isEmpty();
        assertThat(check("Diclofenac 1% gel", 20)).isEmpty();
        assertThat(check("Ketorolac eye drops", 20)).isEmpty();
        assertThat(check("Ibuprofen 400 mg tablet", 20)).isPresent();
    }

    @Test
    void otherDrugsAndLookalikeNamesGetNoAlert() {
        assertThat(check("Paracetamol 500 mg", 10)).isEmpty();
        assertThat(check("Aspirin 100 mg", 10)).isEmpty();
        assertThat(check("ibuprofenol", 10)).isEmpty();
    }
}
