package de.ibourk.ckd.fhir;

import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.model.Quantity.QuantityComparator;

/** The lab tests the service reads, with the LOINC codes and the UCUM unit it accepts for each. */
public enum LabTest {
    /** CKD-EPI 2021, CKD-EPI, and MDRD (discouraged by LOINC, still common in test data). */
    EGFR(List.of("98979-8", "62238-1", "33914-3"), Map.of("mL/min/{1.73_m2}", 1.0)),
    /**
     * Albumin/Creatinine and Microalbumin/Creatinine [Mass Ratio] in Urine. mg/mmol × 10 = mg/g: the exact factor is
     * 8.84, but KDIGO 2024 prints its categories as 30/300 mg/g next to 3/30 mg/mmol, so 10 keeps both columns on the
     * same boundaries.
     */
    UACR(List.of("9318-7", "14959-1"), Map.of("mg/g", 1.0, "mg/mmol", 10.0));

    public static final String LOINC = "http://loinc.org";

    private final List<String> loincCodes;
    /** UCUM unit → factor that converts it to the unit the service stages in. */
    private final Map<String, Double> units;

    LabTest(List<String> loincCodes, Map<String, Double> units) {
        this.loincCodes = loincCodes;
        this.units = units;
    }

    public List<String> loincCodes() {
        return loincCodes;
    }

    /** The factor to the staging unit for a UCUM unit; {@code null} if the test is not reported in it. */
    Double factorFor(String ucumUnit) {
        return units.get(ucumUnit);
    }

    /** The patient's results as a CDS Hooks prefetch template, newest first. */
    public String prefetchQuery() {
        return "Observation?patient={{context.patientId}}&code="
                + loincCodes.stream().map(code -> LOINC + "|" + code).collect(Collectors.joining(","))
                + "&_sort=-date&_count=50";
    }

    /**
     * Whether a value with this comparator can be staged. Labs often report eGFR as "&gt;60" or "&gt;90": a lower
     * bound of at least 60 proves eGFR is not reduced, so it counts as that value. Any other bound leaves the value
     * unknown.
     */
    boolean accepts(QuantityComparator comparator, double value) {
        if (comparator == null || comparator == QuantityComparator.NULL) {
            return true;
        }
        boolean lowerBound = comparator == QuantityComparator.GREATER_THAN
                || comparator == QuantityComparator.GREATER_OR_EQUAL;
        return this == EGFR && lowerBound && value >= KidneyFunctionAssessment.REDUCED_BELOW;
    }
}
