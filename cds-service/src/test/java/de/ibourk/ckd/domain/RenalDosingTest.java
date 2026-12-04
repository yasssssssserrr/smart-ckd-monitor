package de.ibourk.ckd.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.domain.RenalDosing.DrugAlert;
import de.ibourk.ckd.domain.RenalDosing.Severity;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RenalDosingTest {

    private static Optional<DrugAlert> check(String medication, double egfr) {
        return RenalDosing.check(medication, new Reading(egfr, LocalDate.parse("2026-01-01")));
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

    @Test
    void otherDrugsAndLookalikeNamesGetNoAlert() {
        assertThat(check("Paracetamol 500 mg", 10)).isEmpty();
        assertThat(check("Aspirin 100 mg", 10)).isEmpty();
        assertThat(check("ibuprofenol", 10)).isEmpty();
    }
}
