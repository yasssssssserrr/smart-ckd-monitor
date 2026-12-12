package de.ibourk.ckd.fhir;

import static de.ibourk.ckd.fhir.TestBundles.bundle;
import static de.ibourk.ckd.fhir.TestBundles.egfr;
import static de.ibourk.ckd.fhir.TestBundles.uacr;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import ca.uhn.fhir.parser.DataFormatException;
import de.ibourk.ckd.domain.AlbuminuriaStage;
import de.ibourk.ckd.domain.Reading;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Quantity.QuantityComparator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class LabObservationsTest {

    @Test
    void readsFinalEgfrResults() {
        assertThat(LabObservations.readings(bundle(egfr(42.5, "2026-01-15"), new Patient()), LabTest.EGFR))
                .extracting(Reading::value, Reading::date).containsExactly(tuple(42.5, LocalDate.parse("2026-01-15")));
    }

    @Test
    void acceptsAllThreeLoincCodes() {
        for (String code : LabTest.EGFR.loincCodes()) {
            Observation observation = egfr(50, "2026-01-15");
            observation.getCode().getCodingFirstRep().setCode(code);
            assertThat(LabObservations.toReading(observation, LabTest.EGFR)).as(code).isPresent();
        }
    }

    @Test
    void usesTheDateAsRecorded() {
        // 23:30 in New York is already the next day in UTC and in Europe
        Observation lateEvening = egfr(50, "2026-01-15T23:30:00-05:00");
        Observation earlyMorning = egfr(50, "2026-01-15T00:30:00+09:00");

        assertThat(LabObservations.toReading(lateEvening, LabTest.EGFR).orElseThrow().date()).isEqualTo(LocalDate.parse("2026-01-15"));
        assertThat(LabObservations.toReading(earlyMorning, LabTest.EGFR).orElseThrow().date()).isEqualTo(LocalDate.parse("2026-01-15"));
    }

    @Test
    void skipsResultsThatAreNotFinal() {
        Observation preliminary = egfr(50, "2026-01-15").setStatus(Observation.ObservationStatus.PRELIMINARY);

        assertThat(LabObservations.toReading(preliminary, LabTest.EGFR)).isEmpty();
    }

    @Test
    void skipsOtherCodes() {
        Observation creatinine = egfr(50, "2026-01-15");
        creatinine.getCode().getCodingFirstRep().setCode("2160-0");

        assertThat(LabObservations.toReading(creatinine, LabTest.EGFR)).isEmpty();
    }

    @Test
    void skipsOtherUnits() {
        Observation observation = egfr(50, "2026-01-15");
        observation.getValueQuantity().setCode("mL/min");

        assertThat(LabObservations.toReading(observation, LabTest.EGFR)).isEmpty();
    }

    @Test
    void skipsResultsWithoutADay() {
        Observation noDate = egfr(50, "2026-01-15").setEffective(null);
        Observation monthOnly = egfr(50, "2026-01-15").setEffective(new DateTimeType("2026-01"));

        assertThat(LabObservations.toReading(noDate, LabTest.EGFR)).isEmpty();
        assertThat(LabObservations.toReading(monthOnly, LabTest.EGFR)).isEmpty();
    }

    @Test
    void countsGreaterThan60AsNotReduced() {
        Observation observation = egfr(60, "2026-01-15");
        observation.getValueQuantity().setComparator(QuantityComparator.GREATER_THAN);

        assertThat(LabObservations.toReading(observation, LabTest.EGFR)).map(Reading::value).contains(60.0);
    }

    @Test
    void skipsValuesThatAreOnlyBounds() {
        Observation below15 = egfr(15, "2026-01-15");
        below15.getValueQuantity().setComparator(QuantityComparator.LESS_THAN);
        Observation above30 = egfr(30, "2026-01-15");
        above30.getValueQuantity().setComparator(QuantityComparator.GREATER_THAN);

        assertThat(LabObservations.toReading(below15, LabTest.EGFR)).isEmpty();
        assertThat(LabObservations.toReading(above30, LabTest.EGFR)).isEmpty();
    }

    @Test
    void skipsResultsWithAnImpossibleDateAndKeepsTheRest() {
        String json = bundle(egfr(40, "2026-01-15"), egfr(41, "2026-01-16"))
                .replace("2026-01-16", "2026-02-30");

        assertThat(LabObservations.readings(json, LabTest.EGFR))
                .extracting(Reading::value, Reading::date).containsExactly(tuple(40.0, LocalDate.parse("2026-01-15")));
    }

    @Test
    void rejectsJsonThatIsNotABundle() {
        assertThatExceptionOfType(DataFormatException.class)
                .isThrownBy(() -> LabObservations.readings("{\"resourceType\":\"Patient\"}", LabTest.EGFR));
    }

    @Test
    void readsUacrAndKeepsEachTestApart() {
        String json = bundle(egfr(42, "2026-01-15"), uacr(120, "2026-01-15"));

        assertThat(LabObservations.readings(json, LabTest.UACR)).extracting(Reading::value, Reading::date).containsExactly(tuple(120.0, LocalDate.parse("2026-01-15")));
        assertThat(LabObservations.readings(json, LabTest.EGFR)).extracting(Reading::value, Reading::date).containsExactly(tuple(42.0, LocalDate.parse("2026-01-15")));
    }

    /** The same cases the app's TypeScript tests use. */
    static List<Arguments> mgPerMmolCases() {
        JsonNode fixture = JsonMapper.builder().build().readTree(Path.of("../shared/kdigo-stages.json").toFile());
        List<Arguments> cases = new ArrayList<>();
        for (JsonNode c : fixture.get("albuminuriaMgPerMmol")) {
            cases.add(Arguments.of(c.get("uacr").asDouble(), c.get("stage").asString()));
        }
        return cases;
    }

    @ParameterizedTest(name = "{0} mg/mmol is {1}")
    @MethodSource("mgPerMmolCases")
    void stagesUacrReportedInMgPerMmolLikeKdigo(double mgPerMmol, String stage) {
        Observation observation = uacr(mgPerMmol, "2026-01-15");
        observation.getValueQuantity().setCode("mg/mmol");

        double mgPerG = LabObservations.toReading(observation, LabTest.UACR).orElseThrow().value();

        assertThat(AlbuminuriaStage.of(mgPerG).label()).isEqualTo(stage);
    }

    @Test
    void noticesASearchThatWasCutShort() {
        String page = ca.uhn.fhir.context.FhirContext.forR4Cached().newJsonParser().encodeResourceToString(
                new org.hl7.fhir.r4.model.Bundle().addLink(new org.hl7.fhir.r4.model.Bundle.BundleLinkComponent()
                        .setRelation("next").setUrl("https://ehr.example/fhir?page=2")));

        assertThat(LabObservations.truncated(page)).isTrue();
        assertThat(LabObservations.truncated(bundle(egfr(42, "2026-01-15")))).isFalse();
    }

    @Test
    void skipsUacrAsABound() {
        Observation bound = uacr(30, "2026-01-15");
        bound.getValueQuantity().setComparator(QuantityComparator.LESS_THAN);

        assertThat(LabObservations.toReading(bound, LabTest.UACR)).isEmpty();
    }

    @Test
    void prefetchQueryAsksForEveryCodeNewestFirst() {
        assertThat(LabTest.UACR.prefetchQuery()).isEqualTo("Observation?patient={{context.patientId}}"
                + "&code=http://loinc.org|9318-7,http://loinc.org|14959-1&_sort=-date&_count=50");
    }
}
