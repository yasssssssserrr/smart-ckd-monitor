package de.ibourk.ckd.domain;

import de.ibourk.ckd.domain.Medication.Code;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Drugs whose use depends on kidney function: metformin and systemic NSAIDs. */
public final class RenalDosing {

    public enum Severity { WARNING, CRITICAL }

    /** What to tell the prescriber about one drug at the latest eGFR. */
    public record DrugAlert(Severity severity, String summary, String detail) {
    }

    private enum Kind { METFORMIN, NSAID }

    /** What a code or the text says the drug is; {@code name} is null when the code only names a family. */
    private record Ingredient(Kind kind, String name) {
    }

    // RxNorm ingredients (TTY IN) and ATC level-5 codes of metformin and of the NSAIDs named in the KDIGO guidance.
    // Clinical-drug RxNorm codes (SCD, SBD) are not listed: such an order is matched by its text instead.
    private static final Map<String, Ingredient> RXNORM_CODES = Map.of(
            "6809", new Ingredient(Kind.METFORMIN, "metformin"),
            "5640", new Ingredient(Kind.NSAID, "ibuprofen"),
            "7258", new Ingredient(Kind.NSAID, "naproxen"),
            "3355", new Ingredient(Kind.NSAID, "diclofenac"),
            "35827", new Ingredient(Kind.NSAID, "ketorolac"),
            "140587", new Ingredient(Kind.NSAID, "celecoxib"));

    private static final Map<String, Ingredient> ATC_CODES = Map.of(
            "A10BA02", new Ingredient(Kind.METFORMIN, "metformin"),
            "M01AE01", new Ingredient(Kind.NSAID, "ibuprofen"),
            "M01AE02", new Ingredient(Kind.NSAID, "naproxen"),
            "M01AB05", new Ingredient(Kind.NSAID, "diclofenac"),
            "M01AB15", new Ingredient(Kind.NSAID, "ketorolac"),
            "M01AH01", new Ingredient(Kind.NSAID, "celecoxib"));

    // WHO ATC: these A10BD codes are the combinations that contain metformin; A10BD has other combinations too.
    private static final Pattern ATC_METFORMIN_COMBINATION = Pattern.compile(
            "A10BD(02|03|05|07|08|10|11|13|14|15|16|17|18|20|22|23|25|26|27|28|31|34)");
    // Systemic non-steroidal anti-inflammatory families; M01AX is left out because it includes glucosamine.
    private static final Pattern ATC_NSAID_FAMILY = Pattern.compile("M01A[ABCEGH]\\d{2}");

    private static final Pattern METFORMIN = Pattern.compile("\\bmetformin\\b");
    // shortcut: matches ingredient names in the order text when no code is recognised; upgrade to an RxNorm
    // ingredient lookup (RxNav) when orders arrive coded with clinical-drug codes only.
    private static final Pattern NSAID = Pattern.compile("\\b(" + String.join("|", List.of(
            "ibuprofen", "naproxen", "diclofenac", "ketorolac", "indomethacin", "meloxicam", "celecoxib", "etoricoxib",
            "etodolac", "piroxicam", "ketoprofen", "dexketoprofen", "nabumetone", "sulindac", "flurbiprofen",
            "oxaprozin", "mefenamic acid")) + ")\\b");
    // dose forms and routes in the text that mean the drug is not taken systemically
    private static final Pattern NON_SYSTEMIC_TEXT = Pattern.compile(
            "\\b(gel|cream|ointment|lotion|patch|plaster|spray|topical|eye drops?|ophthalmic|cutaneous)\\b");

    private RenalDosing() {
    }

    /** The alert for a medication at the latest eGFR, if its dose or use depends on kidney function there. */
    public static Optional<DrugAlert> check(Medication medication, Reading latestEgfr) {
        String text = medication.name().toLowerCase(Locale.ROOT);
        if (medication.nonSystemic() || NON_SYSTEMIC_TEXT.matcher(text).find()) {
            return Optional.empty();
        }
        // a recognised code decides what the drug is; codes that are not recognised leave it to the text
        Optional<Ingredient> found = fromCodes(medication.codes());
        Ingredient ingredient = found.or(() -> fromText(text)).orElse(null);
        if (ingredient == null) {
            return Optional.empty();
        }
        String egfr = "eGFR " + format(latestEgfr.value());
        String measured = "Latest " + egfr + " mL/min/1.73 m² on " + latestEgfr.date() + ". ";
        if (ingredient.kind() == Kind.METFORMIN) {
            return metformin(latestEgfr.value(), egfr, measured);
        }
        String drug = ingredient.name() != null ? ingredient.name() : medication.name();
        return nsaid(drug, latestEgfr.value(), egfr, measured);
    }

    private static Optional<Ingredient> fromCodes(List<Code> codes) {
        return codes.stream().map(RenalDosing::fromCode).flatMap(Optional::stream).findFirst();
    }

    private static Optional<Ingredient> fromCode(Code code) {
        if (Medication.RXNORM.equals(code.system())) {
            return Optional.ofNullable(RXNORM_CODES.get(code.value()));
        }
        if (!Medication.ATC.equals(code.system())) {
            return Optional.empty();
        }
        String atc = code.value().toUpperCase(Locale.ROOT);
        if (ATC_CODES.containsKey(atc)) {
            return Optional.of(ATC_CODES.get(atc));
        }
        if (ATC_METFORMIN_COMBINATION.matcher(atc).matches()) {
            return Optional.of(new Ingredient(Kind.METFORMIN, "metformin"));
        }
        return ATC_NSAID_FAMILY.matcher(atc).matches()
                ? Optional.of(new Ingredient(Kind.NSAID, null))
                : Optional.empty();
    }

    private static Optional<Ingredient> fromText(String text) {
        if (METFORMIN.matcher(text).find()) {
            return Optional.of(new Ingredient(Kind.METFORMIN, "metformin"));
        }
        Matcher nsaid = NSAID.matcher(text);
        return nsaid.find() ? Optional.of(new Ingredient(Kind.NSAID, nsaid.group(1))) : Optional.empty();
    }

    private static Optional<DrugAlert> metformin(double value, String egfr, String measured) {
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

    private static Optional<DrugAlert> nsaid(String drug, double value, String egfr, String measured) {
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
        return Optional.empty();
    }

    private static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
