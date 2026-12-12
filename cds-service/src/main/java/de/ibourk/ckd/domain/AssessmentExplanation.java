package de.ibourk.ckd.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * How an assessment was reached, one rule per line. It only restates what {@link KidneyFunctionAssessment} computed.
 * The app builds the same lines ({@code explain} in ckd.ts); shared/kdigo-stages.json tests both.
 */
public final class AssessmentExplanation {

    private AssessmentExplanation() {
    }

    /** @param truncated the results sent were cut short, so an older marker may exist */
    public static List<String> steps(KidneyFunctionAssessment a, boolean truncated) {
        List<String> steps = new ArrayList<>();
        Reading egfr = a.latestEgfr();
        steps.add("eGFR used: " + format(egfr.value()) + " mL/min/1.73 m² on " + egfr.date() + provenance(egfr) + ".");
        addSourceWarnings(steps, egfr);
        steps.add("GFR category " + a.stage().label() + ": " + range(a.stage()) + ".");

        Reading uacr = a.latestUacr();
        if (uacr == null) {
            steps.add("UACR: not measured, so the risk is read in the A1 column, the lowest the eGFR alone supports.");
        } else {
            steps.add("UACR used: " + format(uacr.value()) + " mg/g on " + uacr.date() + provenance(uacr) + ".");
            if (uacr.source() != null && uacr.source().reported().endsWith("mg/mmol")) {
                steps.add("mg/mmol was converted to mg/g with the factor 10 of the KDIGO tables, not 8.84.");
            }
            steps.add("Albuminuria category " + a.albuminuria().label() + ": " + range(a.albuminuria()) + ".");
        }

        if (a.reducedSince() != null) {
            steps.add(duration("eGFR below 60", a.reducedSince(), egfr));
        }
        if (a.albuminuriaSince() != null) {
            steps.add(duration("UACR of 30 mg/g or more", a.albuminuriaSince(), uacr));
        }
        steps.add("KDIGO 2024 heat map, " + a.stage().label() + " with "
                + (a.albuminuria() == null ? "A1" : a.albuminuria().label()) + ": " + a.risk().label() + " risk.");
        if (a.abnormal() && !a.chronic()) {
            steps.add(truncated
                    ? "Not confirmed: the EHR sent only the newest results, so an older marker may exist."
                    : "Not confirmed: no marker has lasted at least 90 days in the results received.");
        }
        if (a.chronic() && a.referralIndicated()) {
            steps.add("Nephrology referral: eGFR below 30 or UACR above 300 mg/g.");
        }
        return List.copyOf(steps);
    }

    private static void addSourceWarnings(List<String> steps, Reading egfr) {
        if (egfr.source() == null) {
            return;
        }
        if (egfr.source().reported().startsWith(">")) {
            steps.add("The lab reported a lower bound, counted as that value: the true GFR category may be better.");
        }
        if ("33914-3".equals(egfr.source().loinc())) {
            steps.add("LOINC 33914-3 is an MDRD estimate, which LOINC discourages.");
        }
    }

    private static String provenance(Reading reading) {
        Reading.Source source = reading.source();
        if (source == null) {
            return "";
        }
        String observation = source.observationId() == null ? "" : "Observation/" + source.observationId() + ", ";
        return " (" + observation + "LOINC " + source.loinc() + ", reported as " + source.reported() + ")";
    }

    private static String duration(String marker, LocalDate since, Reading latest) {
        return marker + " since " + since + ": " + ChronoUnit.DAYS.between(since, latest.date())
                + " days (CKD needs at least 90).";
    }

    private static String range(CkdStage stage) {
        return switch (stage) {
            case G1 -> "eGFR 90 or more";
            case G2 -> "eGFR from 60 to below 90";
            case G3A -> "eGFR from 45 to below 60";
            case G3B -> "eGFR from 30 to below 45";
            case G4 -> "eGFR from 15 to below 30";
            case G5 -> "eGFR below 15";
        };
    }

    private static String range(AlbuminuriaStage stage) {
        return switch (stage) {
            case A1 -> "UACR below 30 mg/g";
            case A2 -> "UACR from 30 to 300 mg/g";
            case A3 -> "UACR above 300 mg/g";
        };
    }

    /** Cut (not rounded) to one decimal, so the shown value never crosses a stage boundary: 59.96 → "59.9". */
    private static String format(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }
}
