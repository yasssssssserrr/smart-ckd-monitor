package de.ibourk.ckd.fhir;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.TemporalPrecisionEnum;
import ca.uhn.fhir.parser.DataFormatException;
import ca.uhn.fhir.parser.IParser;
import ca.uhn.fhir.parser.LenientErrorHandler;
import de.ibourk.ckd.domain.Reading;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Observation.ObservationStatus;
import org.hl7.fhir.r4.model.Quantity;

/** Reads lab results (eGFR, UACR) from FHIR R4 Observations. */
public final class LabObservations {

    private static final String UCUM = "http://unitsofmeasure.org";
    private static final Set<ObservationStatus> RESULT_STATUSES =
            EnumSet.of(ObservationStatus.FINAL, ObservationStatus.AMENDED, ObservationStatus.CORRECTED);
    private static final FhirContext FHIR = FhirContext.forR4Cached();

    private LabObservations() {
    }

    /**
     * Parses a FHIR R4 Bundle. One malformed value (say an impossible date) must not cost the whole Bundle: it is left
     * empty, and the code that reads it skips it.
     *
     * @throws DataFormatException if the JSON is not a FHIR R4 Bundle
     */
    public static Bundle parseBundle(String bundleJson) {
        IParser parser = FHIR.newJsonParser()
                .setParserErrorHandler(new LenientErrorHandler(false).setErrorOnInvalidValue(false));
        return parser.parseResource(Bundle.class, bundleJson);
    }

    /** Whether the server cut the search short: a {@code next} link means older results were not sent. */
    public static boolean truncated(String bundleJson) {
        return parseBundle(bundleJson).getLink(Bundle.LINK_NEXT) != null;
    }

    /**
     * The results of one test in a Bundle (a search result). Entries that are not usable results are skipped.
     *
     * @throws DataFormatException if the JSON is not a FHIR R4 Bundle
     */
    public static List<Reading> readings(String bundleJson, LabTest test) {
        return parseBundle(bundleJson).getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(Observation.class::isInstance)
                .map(Observation.class::cast)
                .map(observation -> toReading(observation, test))
                .flatMap(Optional::stream)
                .toList();
    }

    /** The reading, if the Observation is a final result of the test with its UCUM unit and a date to the day. */
    public static Optional<Reading> toReading(Observation observation, LabTest test) {
        String loinc = observation.getCode().getCoding().stream()
                .filter(coding -> LabTest.LOINC.equals(coding.getSystem()) && test.loincCodes().contains(coding.getCode()))
                .map(coding -> coding.getCode())
                .findFirst()
                .orElse(null);
        if (!RESULT_STATUSES.contains(observation.getStatus())
                || loinc == null
                || !observation.hasValueQuantity()
                || !observation.hasEffectiveDateTimeType()) {
            return Optional.empty();
        }
        Quantity quantity = observation.getValueQuantity();
        DateTimeType effective = observation.getEffectiveDateTimeType();
        if (!UCUM.equals(quantity.getSystem())
                || test.factorFor(quantity.getCode()) == null
                || !quantity.hasValue()
                || quantity.getValue().signum() < 0
                || !test.accepts(quantity.getComparator(), quantity.getValue().doubleValue())
                || effective.getValue() == null
                || effective.getPrecision().compareTo(TemporalPrecisionEnum.DAY) < 0) {
            return Optional.empty();
        }
        // the date as recorded, in the time zone of the value
        LocalDate date = LocalDate.of(effective.getYear(), effective.getMonth() + 1, effective.getDay());
        double value = quantity.getValue().doubleValue() * test.factorFor(quantity.getCode());
        String comparator = quantity.getComparator() == null || quantity.getComparator().toCode() == null
                ? "" : quantity.getComparator().toCode() + " ";
        String reported = comparator + quantity.getValue().toPlainString() + " " + quantity.getCode();
        String id = observation.getIdElement().getIdPart();
        return Optional.of(new Reading(value, date, new Reading.Source(id, loinc, reported)));
    }
}
