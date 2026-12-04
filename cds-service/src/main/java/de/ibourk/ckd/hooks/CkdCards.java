package de.ibourk.ckd.hooks;

import de.ibourk.ckd.domain.CkdStage;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import de.ibourk.ckd.hooks.CdsHooksApi.Card;
import de.ibourk.ckd.hooks.CdsHooksApi.Link;
import de.ibourk.ckd.hooks.CdsHooksApi.Source;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/** Turns a kidney function assessment into a CDS Hooks card; normal eGFR gets no card. */
public final class CkdCards {

    private static final Source SOURCE = new Source("SMART CKD Monitor (KDIGO 2024)");
    private static final String UNIT = "mL/min/1.73 m²";

    private final Link appLink;

    public CkdCards(String appLaunchUrl) {
        this.appLink = new Link("Open CKD Monitor", appLaunchUrl, "smart");
    }

    public Optional<Card> cardFor(KidneyFunctionAssessment assessment) {
        if (!assessment.reduced()) {
            return Optional.empty();
        }
        String egfr = format(assessment.latest().value()) + " " + UNIT;
        String stage = assessment.stage().label();
        if (!assessment.chronic()) {
            return Optional.of(new Card(
                    "Reduced eGFR: " + egfr + " (" + stage + "), repeat to confirm CKD",
                    "info",
                    "eGFR " + egfr + " on " + assessment.latest().date() + ". CKD requires reduced kidney function"
                            + " for more than 3 months (KDIGO 2024): repeat eGFR within 3 months to confirm.",
                    SOURCE,
                    List.of(appLink)));
        }
        boolean severe = assessment.stage().compareTo(CkdStage.G4) >= 0;
        return Optional.of(new Card(
                "CKD " + stage + ": eGFR " + egfr,
                severe ? "critical" : "warning",
                "eGFR below 60 since " + assessment.reducedSince() + ", latest " + egfr + " on "
                        + assessment.latest().date() + ": chronic kidney disease, GFR category " + stage
                        + " (KDIGO 2024)." + (severe ? " Consider referral to nephrology." : ""),
                SOURCE,
                List.of(appLink)));
    }

    /** Cut (not rounded) to one decimal, so the shown value never crosses a stage boundary: 59.96 → "59.9". */
    static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }
}
