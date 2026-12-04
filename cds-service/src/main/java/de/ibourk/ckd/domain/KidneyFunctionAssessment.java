package de.ibourk.ckd.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Kidney function at the latest eGFR reading.
 *
 * @param latest       the most recent reading
 * @param stage        GFR category of the latest reading
 * @param reducedSince date of the oldest reading in the unbroken run of readings below 60 that ends with the
 *                     latest one; {@code null} if the latest reading is not reduced
 */
public record KidneyFunctionAssessment(EgfrReading latest, CkdStage stage, LocalDate reducedSince) {

    /** eGFR below this (mL/min/1.73 m²) is reduced kidney function (KDIGO 2024). */
    public static final double REDUCED_BELOW = 60;

    /** CKD requires reduced kidney function for more than 3 months. */
    public static final int CHRONIC_AFTER_DAYS = 90;

    public static Optional<KidneyFunctionAssessment> of(List<EgfrReading> readings) {
        List<EgfrReading> newestFirst = readings.stream()
                .sorted(Comparator.comparing(EgfrReading::date).reversed())
                .toList();
        if (newestFirst.isEmpty()) {
            return Optional.empty();
        }
        EgfrReading latest = newestFirst.get(0);
        LocalDate reducedSince = null;
        for (EgfrReading reading : newestFirst) {
            if (reading.value() >= REDUCED_BELOW) {
                break;
            }
            reducedSince = reading.date();
        }
        return Optional.of(new KidneyFunctionAssessment(latest, CkdStage.of(latest.value()), reducedSince));
    }

    public boolean reduced() {
        return reducedSince != null;
    }

    public boolean chronic() {
        return reduced() && ChronoUnit.DAYS.between(reducedSince, latest.date()) >= CHRONIC_AFTER_DAYS;
    }
}
