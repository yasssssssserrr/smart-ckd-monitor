package de.ibourk.ckd.fhir;

import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import java.util.List;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.model.Quantity.QuantityComparator;

/** The lab tests the service reads, with the LOINC codes and the UCUM unit it accepts for each. */
public enum LabTest {
    /** CKD-EPI 2021, CKD-EPI, and MDRD (discouraged by LOINC, still common in test data). */
    EGFR(List.of("98979-8", "62238-1", "33914-3"), "mL/min/{1.73_m2}"),
    /** Albumin/Creatinine and Microalbumin/Creatinine [Mass Ratio] in Urine. */
    UACR(List.of("9318-7", "14959-1"), "mg/g");

    public static final String LOINC = "http://loinc.org";

    private final List<String> loincCodes;
    private final String ucumUnit;

    LabTest(List<String> loincCodes, String ucumUnit) {
        this.loincCodes = loincCodes;
        this.ucumUnit = ucumUnit;
    }

    public List<String> loincCodes() {
        return loincCodes;
    }

    public String ucumUnit() {
        return ucumUnit;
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
