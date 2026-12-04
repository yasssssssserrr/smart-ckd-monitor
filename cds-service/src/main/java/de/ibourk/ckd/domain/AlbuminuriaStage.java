package de.ibourk.ckd.domain;

/** KDIGO 2024 albuminuria category, from the urine albumin-to-creatinine ratio (UACR) in mg/g. */
public enum AlbuminuriaStage {
    A1("A1"),
    A2("A2"),
    A3("A3");

    /** UACR from this value (mg/g) is moderately increased albuminuria, a marker of kidney damage. */
    public static final double INCREASED_FROM = 30;
    /** UACR above this value (mg/g) is severely increased albuminuria. */
    public static final double SEVERELY_INCREASED_ABOVE = 300;

    private final String label;

    AlbuminuriaStage(String label) {
        this.label = label;
    }

    public static AlbuminuriaStage of(double uacr) {
        if (!(uacr >= 0)) {
            throw new IllegalArgumentException("UACR must be a non-negative number: " + uacr);
        }
        if (uacr > SEVERELY_INCREASED_ABOVE) {
            return A3;
        }
        return uacr >= INCREASED_FROM ? A2 : A1;
    }

    public String label() {
        return label;
    }
}
