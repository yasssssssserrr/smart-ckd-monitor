package de.ibourk.ckd.domain;

import java.time.LocalDate;
import java.util.Objects;

/** One eGFR result in mL/min/1.73 m², on the day it was measured. */
public record EgfrReading(double value, LocalDate date) {

    public EgfrReading {
        if (!(value >= 0)) {
            throw new IllegalArgumentException("eGFR must be a non-negative number: " + value);
        }
        Objects.requireNonNull(date, "date");
    }
}
