package de.ibourk.ckd.domain;

/** KDIGO 2024 GFR category, from eGFR in mL/min/1.73 m². */
public enum CkdStage {
    G1("G1", 90),
    G2("G2", 60),
    G3A("G3a", 45),
    G3B("G3b", 30),
    G4("G4", 15),
    G5("G5", 0);

    private final String label;
    private final double lowerBound;

    CkdStage(String label, double lowerBound) {
        this.label = label;
        this.lowerBound = lowerBound;
    }

    public static CkdStage of(double egfr) {
        for (CkdStage stage : values()) {
            if (egfr >= stage.lowerBound) {
                return stage;
            }
        }
        throw new IllegalArgumentException("eGFR must be a non-negative number: " + egfr);
    }

    /** The label KDIGO uses, such as {@code G3a}. */
    public String label() {
        return label;
    }
}
