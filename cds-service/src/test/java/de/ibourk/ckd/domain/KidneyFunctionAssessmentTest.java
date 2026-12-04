package de.ibourk.ckd.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class KidneyFunctionAssessmentTest {

    private static EgfrReading reading(double value, String date) {
        return new EgfrReading(value, LocalDate.parse(date));
    }

    private static KidneyFunctionAssessment assess(EgfrReading... readings) {
        return KidneyFunctionAssessment.of(List.of(readings)).orElseThrow();
    }

    @Test
    void noReadingsNoAssessment() {
        assertThat(KidneyFunctionAssessment.of(List.of())).isEmpty();
    }

    @Test
    void latestReadingDecidesWhateverTheOrder() {
        KidneyFunctionAssessment assessment = assess(reading(40, "2026-03-01"), reading(95, "2025-01-01"));

        assertThat(assessment.latest().value()).isEqualTo(40);
        assertThat(assessment.stage()).isEqualTo(CkdStage.G3B);
    }

    @Test
    void normalLatestReadingIsNotReduced() {
        KidneyFunctionAssessment assessment = assess(reading(40, "2025-01-01"), reading(75, "2026-01-01"));

        assertThat(assessment.reduced()).isFalse();
        assertThat(assessment.chronic()).isFalse();
        assertThat(assessment.reducedSince()).isNull();
    }

    @Test
    void singleReducedReadingIsNotChronic() {
        KidneyFunctionAssessment assessment = assess(reading(50, "2026-01-01"));

        assertThat(assessment.reduced()).isTrue();
        assertThat(assessment.chronic()).isFalse();
    }

    @Test
    void reducedFor90DaysIsChronic() {
        KidneyFunctionAssessment assessment = assess(reading(50, "2026-01-01"), reading(55, "2026-04-01"));

        assertThat(assessment.reducedSince()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(assessment.chronic()).isTrue();
    }

    @Test
    void reducedFor89DaysIsNotChronic() {
        assertThat(assess(reading(50, "2026-01-02"), reading(55, "2026-04-01")).chronic()).isFalse();
    }

    @Test
    void normalReadingInBetweenRestartsTheCount() {
        KidneyFunctionAssessment assessment =
                assess(reading(50, "2025-01-01"), reading(70, "2025-12-01"), reading(50, "2026-01-01"));

        assertThat(assessment.reducedSince()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(assessment.chronic()).isFalse();
    }
}
