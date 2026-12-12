package de.ibourk.ckd.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * CKD classification at the latest results (KDIGO 2024). CKD needs a marker that lasts more than 3 months:
 * eGFR below 60, or albuminuria of at least 30 mg/g.
 *
 * @param latestEgfr       the most recent eGFR
 * @param stage            GFR category of the latest eGFR
 * @param reducedSince     oldest date of the unbroken run of eGFR below 60 that ends with the latest eGFR; {@code null}
 *                         if the latest eGFR is not reduced
 * @param latestUacr       the most recent UACR; {@code null} if albuminuria was never measured
 * @param albuminuria      albuminuria category of the latest UACR; {@code null} if never measured
 * @param albuminuriaSince oldest date of the unbroken run of UACR of at least 30 mg/g that ends with the latest UACR;
 *                         {@code null} if the latest UACR is below 30 or there is none
 */
public record KidneyFunctionAssessment(
        Reading latestEgfr,
        CkdStage stage,
        LocalDate reducedSince,
        Reading latestUacr,
        AlbuminuriaStage albuminuria,
        LocalDate albuminuriaSince) {

    /** eGFR below this (mL/min/1.73 m²) is reduced kidney function (KDIGO 2024). */
    public static final double REDUCED_BELOW = 60;

    /** CKD requires its marker for more than 3 months. */
    public static final int CHRONIC_AFTER_DAYS = 90;

    /** Needs at least one eGFR: the GFR category is the axis everything else is read against. */
    public static Optional<KidneyFunctionAssessment> of(List<Reading> egfr, List<Reading> uacr) {
        List<Reading> egfrNewestFirst = newestFirst(egfr);
        if (egfrNewestFirst.isEmpty()) {
            return Optional.empty();
        }
        List<Reading> uacrNewestFirst = newestFirst(uacr);
        Reading latestEgfr = egfrNewestFirst.get(0);
        Reading latestUacr = uacrNewestFirst.isEmpty() ? null : uacrNewestFirst.get(0);
        return Optional.of(new KidneyFunctionAssessment(
                latestEgfr,
                CkdStage.of(latestEgfr.value()),
                abnormalSince(egfrNewestFirst, reading -> reading.value() < REDUCED_BELOW),
                latestUacr,
                latestUacr == null ? null : AlbuminuriaStage.of(latestUacr.value()),
                abnormalSince(uacrNewestFirst, reading -> reading.value() >= AlbuminuriaStage.INCREASED_FROM)));
    }

    public static Optional<KidneyFunctionAssessment> of(List<Reading> egfr) {
        return of(egfr, List.of());
    }

    private static List<Reading> newestFirst(List<Reading> readings) {
        return readings.stream().sorted(Comparator.comparing(Reading::date).reversed()).toList();
    }

    private static LocalDate abnormalSince(List<Reading> newestFirst, Predicate<Reading> abnormal) {
        LocalDate since = null;
        for (Reading reading : newestFirst) {
            if (!abnormal.test(reading)) {
                break;
            }
            since = reading.date();
        }
        return since;
    }

    private static boolean lasting(LocalDate since, Reading latest) {
        return since != null && ChronoUnit.DAYS.between(since, latest.date()) >= CHRONIC_AFTER_DAYS;
    }

    /** Latest eGFR below 60. */
    public boolean reduced() {
        return reducedSince != null;
    }

    /** Latest UACR at least 30 mg/g. */
    public boolean albuminuric() {
        return albuminuriaSince != null;
    }

    /** A CKD marker in the latest results, confirmed or not. */
    public boolean abnormal() {
        return reduced() || albuminuric();
    }

    /** CKD: a marker that has lasted at least 90 days. */
    public boolean chronic() {
        return lasting(reducedSince, latestEgfr) || lasting(albuminuriaSince, latestUacr);
    }

    /** eGFR below 30 or UACR above 300 mg/g. */
    public boolean referralIndicated() {
        return stage.compareTo(CkdStage.G4) >= 0 || albuminuria == AlbuminuriaStage.A3;
    }

    public boolean albuminuriaMeasured() {
        return latestUacr != null;
    }

    /** Heat map risk; without a UACR it is the A1 column, the lowest risk the eGFR alone supports. */
    public CkdRisk risk() {
        return CkdRisk.of(stage, albuminuria == null ? AlbuminuriaStage.A1 : albuminuria);
    }
}
