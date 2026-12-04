package de.ibourk.ckd.domain;

import java.time.LocalDate;
import java.util.Objects;

/** One lab result (eGFR in mL/min/1.73 m², or UACR in mg/g), on the day it was measured. */
public record Reading(double value, LocalDate date) {

    public Reading {
        if (!(value >= 0)) {
            throw new IllegalArgumentException("A result must be a non-negative number: " + value);
        }
        Objects.requireNonNull(date, "date");
    }
}
