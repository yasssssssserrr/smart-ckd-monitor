package de.ibourk.ckd.fhir;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.TemporalPrecisionEnum;
import ca.uhn.fhir.parser.DataFormatException;
import ca.uhn.fhir.parser.IParser;
import ca.uhn.fhir.parser.LenientErrorHandler;
import de.ibourk.ckd.domain.EgfrReading;
import de.ibourk.ckd.domain.KidneyFunctionAssessment;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Observation.ObservationStatus;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Quantity.QuantityComparator;

/** Reads eGFR results from FHIR R4 Observations. */
public final class EgfrObservations {

    public static final String LOINC = "http://loinc.org";

    /** CKD-EPI 2021, CKD-EPI, and MDRD (discouraged by LOINC, still common in test data). */
    public static final List<String> LOINC_CODES = List.of("98979-8", "62238-1", "33914-3");

    private static final String UCUM = "http://unitsofmeasure.org";
    private static final String EGFR_UNIT = "mL/min/{1.73_m2}";
    private static final Set<ObservationStatus> RESULT_STATUSES =
            EnumSet.of(ObservationStatus.FINAL, ObservationStatus.AMENDED, ObservationStatus.CORRECTED);
    private static final FhirContext FHIR = FhirContext.forR4Cached();

    private EgfrObservations() {
    }

    /**
     * Returns the eGFR readings in a Bundle (a search result). Entries that are not usable eGFR results are skipped.
     *
     * @throws DataFormatException if the JSON is not a FHIR R4 Bundle
     */
    public static List<EgfrReading> fromBundle(String bundleJson) {
        // one malformed value (say an impossible date) must not cost the whole result: it is left empty and skipped
        IParser parser = FHIR.newJsonParser().setParserErrorHandler(new LenientErrorHandler(false).setErrorOnInvalidValue(false));
        Bundle bundle = parser.parseResource(Bundle.class, bundleJson);
        return bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(Observation.class::isInstance)
                .map(Observation.class::cast)
                .map(EgfrObservations::toReading)
                .flatMap(Optional::stream)
                .toList();
    }

    /** The reading, if the Observation is a final eGFR result with a UCUM value and a date to the day. */
    public static Optional<EgfrReading> toReading(Observation observation) {
        if (!RESULT_STATUSES.contains(observation.getStatus())
                || !isEgfr(observation.getCode())
                || !observation.hasValueQuantity()
                || !observation.hasEffectiveDateTimeType()) {
            return Optional.empty();
        }
        Quantity quantity = observation.getValueQuantity();
        DateTimeType effective = observation.getEffectiveDateTimeType();
        if (!UCUM.equals(quantity.getSystem())
                || !EGFR_UNIT.equals(quantity.getCode())
                || !quantity.hasValue()
                || quantity.getValue().signum() < 0
                || !isExactOrNotReduced(quantity)
                || effective.getValue() == null
                || effective.getPrecision().compareTo(TemporalPrecisionEnum.DAY) < 0) {
            return Optional.empty();
        }
        LocalDate date = LocalDate.of(effective.getYear(), effective.getMonth() + 1, effective.getDay());
        return Optional.of(new EgfrReading(quantity.getValue().doubleValue(), date));
    }

    private static boolean isEgfr(CodeableConcept code) {
        return code.getCoding().stream()
                .anyMatch(coding -> LOINC.equals(coding.getSystem()) && LOINC_CODES.contains(coding.getCode()));
    }

    /**
     * Labs often report "&gt;60" or "&gt;90". Such a lower bound of at least 60 proves eGFR is not reduced, so it
     * counts as a reading of that value. Any other comparator leaves the value unknown, and the reading is skipped.
     */
    private static boolean isExactOrNotReduced(Quantity quantity) {
        QuantityComparator comparator = quantity.getComparator();
        if (comparator == null || comparator == QuantityComparator.NULL) {
            return true;
        }
        boolean lowerBound = comparator == QuantityComparator.GREATER_THAN
                || comparator == QuantityComparator.GREATER_OR_EQUAL;
        return lowerBound && quantity.getValue().doubleValue() >= KidneyFunctionAssessment.REDUCED_BELOW;
    }
}
