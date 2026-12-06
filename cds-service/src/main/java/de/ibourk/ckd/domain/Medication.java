package de.ibourk.ckd.domain;

import java.util.List;

/**
 * A medication as ordered.
 *
 * @param name        the order's text, or the displays of its codings
 * @param codes       its codings
 * @param nonSystemic the route says it is not taken systemically (topical, eye drops); the kidney rules do not apply
 */
public record Medication(String name, List<Code> codes, boolean nonSystemic) {

    public static final String RXNORM = "http://www.nlm.nih.gov/research/umls/rxnorm";
    public static final String ATC = "http://www.whocc.no/atc";

    public record Code(String system, String value) {
    }

    public Medication {
        codes = List.copyOf(codes);
    }

    public static Medication named(String name) {
        return new Medication(name, List.of(), false);
    }
}
