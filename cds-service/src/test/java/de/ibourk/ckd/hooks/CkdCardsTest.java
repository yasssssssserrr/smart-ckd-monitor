package de.ibourk.ckd.hooks;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.domain.Medication;
import de.ibourk.ckd.domain.Reading;
import de.ibourk.ckd.domain.RenalDosing.DrugAlert;
import de.ibourk.ckd.domain.RenalDosing.Severity;
import de.ibourk.ckd.fhir.DraftOrders.DraftMedication;
import de.ibourk.ckd.hooks.CdsHooksApi.Action;
import de.ibourk.ckd.hooks.CdsHooksApi.Card;
import de.ibourk.ckd.hooks.CdsHooksApi.Link;
import de.ibourk.ckd.hooks.CdsHooksApi.Suggestion;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CkdCardsTest {

    private static final String LAUNCH_URL = "https://app.example/launch.html";
    private static final int MAX_SUMMARY_LENGTH = 140; // CDS Hooks 2.0
    private static final String PATIENT = "p1";

    private final CkdCards cards = new CkdCards(LAUNCH_URL);

    private static List<Reading> readings(double earlier, double latest) {
        return List.of(new Reading(earlier, LocalDate.parse("2025-06-01")), new Reading(latest, LocalDate.parse("2026-01-01")));
    }

    private Card card(double earlierEgfr, double latestEgfr) {
        return cards.cardFor(KidneyFunctionAssessment.of(readings(earlierEgfr, latestEgfr)).orElseThrow(), PATIENT)
                .orElseThrow();
    }

    private Card card(double earlierEgfr, double latestEgfr, double earlierUacr, double latestUacr) {
        return cards.cardFor(KidneyFunctionAssessment.of(
                readings(earlierEgfr, latestEgfr), readings(earlierUacr, latestUacr)).orElseThrow(), PATIENT).orElseThrow();
    }

    private static List<String> labels(Card card) {
        return card.suggestions() == null ? List.of() : card.suggestions().stream().map(Suggestion::label).toList();
    }

    @Test
    void noCardWithoutAMarker() {
        assertThat(cards.cardFor(KidneyFunctionAssessment.of(readings(40, 75), readings(50, 10)).orElseThrow(), PATIENT))
                .isEmpty();
    }

    @Test
    void doesNotClaimThatCkdIsUnconfirmedWhenTheHistoryWasCutShort() {
        Card card = cards.cardFor(KidneyFunctionAssessment.of(readings(80, 52)).orElseThrow(), PATIENT, true).orElseThrow();

        assertThat(card.detail()).contains("older marker may exist").doesNotContain("lasts more than 3 months");
    }

    @Test
    void infoWithRepeatOrdersWhenNotYetChronic() {
        Card card = card(80, 52);

        assertThat(card.indicator()).isEqualTo("info");
        assertThat(card.summary()).contains("G3a", "repeat");
        assertThat(labels(card)).containsExactly(
                "Order serum creatinine (repeat eGFR)", "Order urine albumin-to-creatinine ratio");
        assertThat(card.selectionBehavior()).isEqualTo("any");
    }

    @Test
    void indicatorFollowsTheHeatMapRisk() {
        assertThat(card(50, 50, 10, 10).indicator()).isEqualTo("info"); // G3a A1: moderate
        assertThat(card(50, 44.5, 10, 10).indicator()).isEqualTo("warning"); // G3b A1: high
        assertThat(card(50, 50, 100, 100).indicator()).isEqualTo("warning"); // G3a A2: high
        assertThat(card(50, 44.5, 100, 100).indicator()).isEqualTo("critical"); // G3b A2: very high
    }

    @Test
    void chronicCardNamesBothCategoriesAndTheRisk() {
        Card card = card(50, 44.5, 100, 120);

        assertThat(card.summary()).isEqualTo("CKD G3b A2: very high risk");
        assertThat(card.detail()).contains("eGFR 44.5", "UACR 120 mg/g");
        assertThat(card.suggestions()).isNull();
        assertThat(card.selectionBehavior()).isNull();
    }

    @Test
    void ordersUacrWhenAlbuminuriaWasNeverMeasured() {
        Card card = card(50, 44.5);

        assertThat(card.summary()).isEqualTo("CKD G3b: high risk");
        assertThat(labels(card)).containsExactly("Order urine albumin-to-creatinine ratio");
    }

    @Test
    void proposesNephrologyForG4OrA3() {
        assertThat(labels(card(25, 20, 10, 10))).containsExactly("Refer to nephrology");
        assertThat(labels(card(80, 75, 400, 500))).containsExactly("Refer to nephrology");
    }

    @Test
    void suggestionsCarryADraftServiceRequestForThePatient() {
        Action action = card(80, 52).suggestions().get(0).actions().get(0);

        assertThat(action.type()).isEqualTo("create");
        assertThat(action.resource()).contains("\"resourceType\":\"ServiceRequest\"", "\"status\":\"draft\"",
                "\"intent\":\"proposal\"", "\"code\":\"2160-0\"", "\"reference\":\"Patient/p1\"");
    }

    @Test
    void criticalMedicationCardOffersToRemoveTheOrder() {
        DraftMedication ibuprofen = new DraftMedication("MedicationRequest/7", Medication.named("Ibuprofen 400 mg"));
        Card critical = cards.medicationCard(new DrugAlert(Severity.CRITICAL, "Avoid", "detail"), ibuprofen);
        Card warning = cards.medicationCard(new DrugAlert(Severity.WARNING, "Limit", "detail"), ibuprofen);

        assertThat(critical.indicator()).isEqualTo("critical");
        assertThat(critical.selectionBehavior()).isEqualTo("at-most-one");
        assertThat(critical.suggestions().get(0).actions())
                .containsExactly(Action.delete("Remove the draft order for Ibuprofen 400 mg", "MedicationRequest/7"));
        assertThat(warning.indicator()).isEqualTo("warning");
        assertThat(warning.suggestions()).isNull();
    }

    @Test
    void showsValuesCutToOneDecimal() {
        assertThat(CkdCards.format(23.638868966538634)).isEqualTo("23.6");
        assertThat(CkdCards.format(59.96)).isEqualTo("59.9");
        assertThat(CkdCards.format(45)).isEqualTo("45");
    }

    @Test
    void cardsLinkToTheSmartAppAndFitTheSummaryLimit() {
        for (Card card : List.of(card(80, 52), card(50, 44.5), card(20, 10), card(20, 10, 400, 900), card(80, 75, 10, 100))) {
            assertThat(card.links()).containsExactly(new Link("Open CKD Monitor", LAUNCH_URL, "smart"));
            assertThat(card.source().label()).isNotBlank();
            assertThat(card.summary()).hasSizeLessThan(MAX_SUMMARY_LENGTH);
        }
    }
}
