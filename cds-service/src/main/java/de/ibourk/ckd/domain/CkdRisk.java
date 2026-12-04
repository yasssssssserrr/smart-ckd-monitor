package de.ibourk.ckd.domain;

/** Risk of CKD progression from the KDIGO 2024 heat map (GFR category × albuminuria category). */
public enum CkdRisk {
    LOW("low"),
    MODERATE("moderate"),
    HIGH("high"),
    VERY_HIGH("very high");

    /** Rows G1 to G5 in {@link CkdStage} order, columns A1 to A3. */
    private static final CkdRisk[][] HEAT_MAP = {
        {LOW, MODERATE, HIGH},
        {LOW, MODERATE, HIGH},
        {MODERATE, HIGH, VERY_HIGH},
        {HIGH, VERY_HIGH, VERY_HIGH},
        {VERY_HIGH, VERY_HIGH, VERY_HIGH},
        {VERY_HIGH, VERY_HIGH, VERY_HIGH},
    };

    private final String label;

    CkdRisk(String label) {
        this.label = label;
    }

    public static CkdRisk of(CkdStage gfr, AlbuminuriaStage albuminuria) {
        return HEAT_MAP[gfr.ordinal()][albuminuria.ordinal()];
    }

    public String label() {
        return label;
    }
}
