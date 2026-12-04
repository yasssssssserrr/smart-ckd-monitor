package de.ibourk.ckd.hooks;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.domain.EgfrReading;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.hooks.CdsHooksApi.Card;
import de.ibourk.ckd.hooks.CdsHooksApi.Link;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CkdCardsTest {

    private static final String LAUNCH_URL = "https://app.example/launch.html";
    private static final int MAX_SUMMARY_LENGTH = 140; // CDS Hooks 2.0

    private final CkdCards cards = new CkdCards(LAUNCH_URL);

    private static KidneyFunctionAssessment assess(double earlier, double latest) {
        return KidneyFunctionAssessment.of(List.of(
                new EgfrReading(earlier, LocalDate.parse("2025-06-01")),
                new EgfrReading(latest, LocalDate.parse("2026-01-01")))).orElseThrow();
    }

    private Card card(double earlier, double latest) {
        return cards.cardFor(assess(earlier, latest)).orElseThrow();
    }

    @Test
    void noCardForNormalEgfr() {
        assertThat(cards.cardFor(assess(40, 75))).isEmpty();
    }

    @Test
    void infoWhenReducedButNotYetChronic() {
        Card card = card(80, 52);

        assertThat(card.indicator()).isEqualTo("info");
        assertThat(card.summary()).contains("52", "G3a", "repeat");
    }

    @Test
    void warningForChronicG3() {
        Card card = card(50, 44.5);

        assertThat(card.indicator()).isEqualTo("warning");
        assertThat(card.summary()).isEqualTo("CKD G3b: eGFR 44.5 mL/min/1.73 m²");
        assertThat(card.detail()).contains("since 2025-06-01");
    }

    @Test
    void criticalForChronicG4AndG5() {
        assertThat(card(25, 20).indicator()).isEqualTo("critical");
        assertThat(card(20, 10).indicator()).isEqualTo("critical");
        assertThat(card(20, 10).detail()).contains("nephrology");
    }

    @Test
    void showsEgfrCutToOneDecimal() {
        assertThat(CkdCards.format(23.638868966538634)).isEqualTo("23.6");
        assertThat(CkdCards.format(59.96)).isEqualTo("59.9");
        assertThat(CkdCards.format(45)).isEqualTo("45");
    }

    @Test
    void cardsLinkToTheSmartAppAndFitTheSummaryLimit() {
        for (Card card : List.of(card(80, 52), card(50, 44.5), card(20, 10))) {
            assertThat(card.links()).containsExactly(new Link("Open CKD Monitor", LAUNCH_URL, "smart"));
            assertThat(card.source().label()).isNotBlank();
            assertThat(card.summary()).hasSizeLessThan(MAX_SUMMARY_LENGTH);
        }
    }
}
