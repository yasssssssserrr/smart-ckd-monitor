package de.ibourk.ckd.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Drugs whose use depends on kidney function: metformin and systemic NSAIDs. */
public final class RenalDosing {

    public enum Severity { WARNING, CRITICAL }

    /** What to tell the prescriber about one drug at the latest eGFR. */
    public record DrugAlert(Severity severity, String summary, String detail) {
    }

    private static final Pattern METFORMIN = Pattern.compile("\\bmetformin\\b");
    // shortcut: matches ingredient names in the order text, which also catches topical gels; upgrade to an RxNorm
    // ingredient lookup when orders arrive coded only.
    private static final Pattern NSAID = Pattern.compile("\\b(" + String.join("|", List.of(
            "ibuprofen", "naproxen", "diclofenac", "ketorolac", "indomethacin", "meloxicam", "celecoxib", "etoricoxib",
            "etodolac", "piroxicam", "ketoprofen", "dexketoprofen", "nabumetone", "sulindac", "flurbiprofen",
            "oxaprozin", "mefenamic acid")) + ")\\b");

    private RenalDosing() {
    }

    /** The alert for a medication at the latest eGFR, if its dose or use depends on kidney function there. */
    public static Optional<DrugAlert> check(String medication, Reading latestEgfr) {
        String name = medication.toLowerCase(Locale.ROOT);
        String egfr = "eGFR " + format(latestEgfr.value());
        String measured = "Latest " + egfr + " mL/min/1.73 m² on " + latestEgfr.date() + ". ";
        double value = latestEgfr.value();
        if (METFORMIN.matcher(name).find()) {
            if (value < 30) {
                return Optional.of(new DrugAlert(Severity.CRITICAL,
                        "Metformin is contraindicated at " + egfr,
                        measured + "Metformin is contraindicated below eGFR 30 (FDA label; KDIGO 2022 Diabetes in CKD)."));
            }
            if (value < 45) {
                return Optional.of(new DrugAlert(Severity.WARNING,
                        "Metformin at " + egfr + ": at most 1000 mg/day",
                        measured + "At eGFR 30–44 the maximum metformin dose is 1000 mg/day and kidney function should"
                                + " be checked every 3–6 months (KDIGO 2022 Diabetes in CKD). FDA labelling advises"
                                + " against starting metformin in this range."));
            }
            return Optional.empty();
        }
        var nsaid = NSAID.matcher(name);
        if (nsaid.find()) {
            String drug = nsaid.group(1);
            if (value < 30) {
                return Optional.of(new DrugAlert(Severity.CRITICAL,
                        "Avoid " + drug + " (NSAID) at " + egfr,
                        measured + "NSAIDs should not be used below eGFR 30 (KDIGO): they can lower kidney function"
                                + " further and cause hyperkalaemia."));
            }
            if (value < KidneyFunctionAssessment.REDUCED_BELOW) {
                return Optional.of(new DrugAlert(Severity.WARNING,
                        capitalize(drug) + " (NSAID) at " + egfr + ": avoid prolonged use",
                        measured + "Prolonged NSAID use is not recommended below eGFR 60 (KDIGO). Prefer the"
                                + " shortest course, or an alternative such as paracetamol."));
            }
        }
        return Optional.empty();
    }

    private static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
