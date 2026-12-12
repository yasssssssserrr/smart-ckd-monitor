package de.ibourk.ckd.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * One lab result (eGFR in mL/min/1.73 m², or UACR in mg/g), on the day it was measured.
 *
 * @param source where the value came from; {@code null} if it did not come from an Observation
 */
public record Reading(double value, LocalDate date, Source source) {

    /** The Observation behind a reading: its id (may be {@code null}), matched LOINC code, and result as reported. */
    public record Source(String observationId, String loinc, String reported) {
    }

    public Reading {
        if (!(value >= 0)) {
            throw new IllegalArgumentException("A result must be a non-negative number: " + value);
        }
        Objects.requireNonNull(date, "date");
    }

    public Reading(double value, LocalDate date) {
        this(value, date, null);
    }
}
