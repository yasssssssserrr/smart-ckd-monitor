package de.ibourk.ckd.fhir;

import static de.ibourk.ckd.fhir.EgfrBundles.bundle;
import static de.ibourk.ckd.fhir.EgfrBundles.egfr;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import ca.uhn.fhir.parser.DataFormatException;
import de.ibourk.ckd.domain.EgfrReading;
import java.time.LocalDate;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Quantity.QuantityComparator;
import org.junit.jupiter.api.Test;

class EgfrObservationsTest {

    @Test
    void readsFinalEgfrResults() {
        assertThat(EgfrObservations.fromBundle(bundle(egfr(42.5, "2026-01-15"), new Patient())))
                .containsExactly(new EgfrReading(42.5, LocalDate.parse("2026-01-15")));
    }

    @Test
    void acceptsAllThreeLoincCodes() {
        for (String code : EgfrObservations.LOINC_CODES) {
            Observation observation = egfr(50, "2026-01-15");
            observation.getCode().getCodingFirstRep().setCode(code);
            assertThat(EgfrObservations.toReading(observation)).as(code).isPresent();
        }
    }

    @Test
    void usesTheDateAsRecorded() {
        // 23:30 in New York is already the next day in UTC and in Europe
        Observation lateEvening = egfr(50, "2026-01-15T23:30:00-05:00");
        Observation earlyMorning = egfr(50, "2026-01-15T00:30:00+09:00");

        assertThat(EgfrObservations.toReading(lateEvening).orElseThrow().date()).isEqualTo(LocalDate.parse("2026-01-15"));
        assertThat(EgfrObservations.toReading(earlyMorning).orElseThrow().date()).isEqualTo(LocalDate.parse("2026-01-15"));
    }

    @Test
    void skipsResultsThatAreNotFinal() {
        Observation preliminary = egfr(50, "2026-01-15").setStatus(Observation.ObservationStatus.PRELIMINARY);

        assertThat(EgfrObservations.toReading(preliminary)).isEmpty();
    }

    @Test
    void skipsOtherCodes() {
        Observation creatinine = egfr(50, "2026-01-15");
        creatinine.getCode().getCodingFirstRep().setCode("2160-0");

        assertThat(EgfrObservations.toReading(creatinine)).isEmpty();
    }

    @Test
    void skipsOtherUnits() {
        Observation observation = egfr(50, "2026-01-15");
        observation.getValueQuantity().setCode("mL/min");

        assertThat(EgfrObservations.toReading(observation)).isEmpty();
    }

    @Test
    void skipsResultsWithoutADay() {
        Observation noDate = egfr(50, "2026-01-15").setEffective(null);
        Observation monthOnly = egfr(50, "2026-01-15").setEffective(new DateTimeType("2026-01"));

        assertThat(EgfrObservations.toReading(noDate)).isEmpty();
        assertThat(EgfrObservations.toReading(monthOnly)).isEmpty();
    }

    @Test
    void countsGreaterThan60AsNotReduced() {
        Observation observation = egfr(60, "2026-01-15");
        observation.getValueQuantity().setComparator(QuantityComparator.GREATER_THAN);

        assertThat(EgfrObservations.toReading(observation)).map(EgfrReading::value).contains(60.0);
    }

    @Test
    void skipsValuesThatAreOnlyBounds() {
        Observation below15 = egfr(15, "2026-01-15");
        below15.getValueQuantity().setComparator(QuantityComparator.LESS_THAN);
        Observation above30 = egfr(30, "2026-01-15");
        above30.getValueQuantity().setComparator(QuantityComparator.GREATER_THAN);

        assertThat(EgfrObservations.toReading(below15)).isEmpty();
        assertThat(EgfrObservations.toReading(above30)).isEmpty();
    }

    @Test
    void skipsResultsWithAnImpossibleDateAndKeepsTheRest() {
        String json = bundle(egfr(40, "2026-01-15"), egfr(41, "2026-01-16"))
                .replace("2026-01-16", "2026-02-30");

        assertThat(EgfrObservations.fromBundle(json))
                .containsExactly(new EgfrReading(40, LocalDate.parse("2026-01-15")));
    }

    @Test
    void rejectsJsonThatIsNotABundle() {
        assertThatExceptionOfType(DataFormatException.class)
                .isThrownBy(() -> EgfrObservations.fromBundle("{\"resourceType\":\"Patient\"}"));
    }
}
