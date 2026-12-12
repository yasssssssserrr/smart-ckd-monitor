package de.ibourk.ckd.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AssessmentExplanationTest {

    private static List<Reading> readings(JsonNode pairs) {
        List<Reading> readings = new ArrayList<>();
        pairs.forEach(pair -> readings.add(
                new Reading(pair.get(0).asDouble(), LocalDate.parse(pair.get(1).asString()))));
        return readings;
    }

    @Test
    void sharedDecisionCases() {
        JsonNode cases = JsonMapper.builder().build()
                .readTree(Path.of("../shared/kdigo-stages.json").toFile()).get("decisions");
        assertThat(cases.size()).isPositive();
        cases.forEach(expected -> {
            KidneyFunctionAssessment assessment = KidneyFunctionAssessment.of(
                    readings(expected.get("egfr")), readings(expected.get("uacr"))).orElseThrow();
            List<String> steps = new ArrayList<>();
            expected.get("steps").forEach(step -> steps.add(step.asString()));
            String name = expected.get("name").asString();

            assertThat(assessment.chronic()).as(name).isEqualTo(expected.get("chronic").asBoolean());
            assertThat(assessment.referralIndicated()).as(name).isEqualTo(expected.get("referral").asBoolean());
            assertThat(AssessmentExplanation.steps(assessment, false)).as(name).containsExactlyElementsOf(steps);
        });
    }

    @Test
    void namesTheObservationAndFlagsALowerBound() {
        Reading egfr = new Reading(60, LocalDate.parse("2026-01-01"),
                new Reading.Source("abc", "33914-3", "> 60 mL/min/{1.73_m2}"));
        KidneyFunctionAssessment assessment = KidneyFunctionAssessment.of(List.of(egfr)).orElseThrow();

        assertThat(AssessmentExplanation.steps(assessment, false))
                .contains("eGFR used: 60 mL/min/1.73 m² on 2026-01-01 (Observation/abc, LOINC 33914-3, "
                        + "reported as > 60 mL/min/{1.73_m2}).")
                .contains("The lab reported a lower bound, counted as that value: the true GFR category may be better.")
                .contains("LOINC 33914-3 is an MDRD estimate, which LOINC discourages.");
    }

    @Test
    void saysSoWhenTheHistoryWasCutShort() {
        KidneyFunctionAssessment assessment = KidneyFunctionAssessment.of(
                List.of(new Reading(52, LocalDate.parse("2026-01-01")))).orElseThrow();

        assertThat(AssessmentExplanation.steps(assessment, true))
                .contains("Not confirmed: the EHR sent only the newest results, so an older marker may exist.");
    }
}
