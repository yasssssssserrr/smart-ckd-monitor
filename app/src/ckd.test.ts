import { describe, expect, it } from "vitest";
import fixture from "../../shared/kdigo-stages.json";
import {
  albuminuriaOf,
  ALBUMINURIA,
  assess,
  formatValue,
  monthsBetween,
  riskOf,
  stageOf,
  STAGES,
  timeAgo,
  type Albuminuria,
  type Reading,
  type Stage,
  explain,
  referralIndicated,
} from "./ckd";

const reading = (value: number, date: string): Reading => ({ value, date });

describe("stageOf", () => {
  // the same cases the CDS service's Java tests use
  it.each(fixture.cases)("stages eGFR $egfr as $stage", ({ egfr, stage }) => {
    expect(stageOf(egfr)).toBe(stage);
  });

  it("rejects negative eGFR", () => {
    expect(() => stageOf(-1)).toThrow(RangeError);
  });
});

describe("albuminuriaOf", () => {
  it.each(fixture.albuminuria)("categorises UACR $uacr mg/g as $stage", ({ uacr, stage }) => {
    expect(albuminuriaOf(uacr)).toBe(stage);
  });

  it("rejects negative UACR", () => {
    expect(() => albuminuriaOf(-1)).toThrow(RangeError);
  });
});

describe("riskOf", () => {
  it.each(fixture.heatMap)("reads $g $a as $risk risk", ({ g, a, risk }) => {
    expect(riskOf(g as Stage, a as Albuminuria)).toBe(risk);
  });

  it("has a fixture case for every cell", () => {
    expect(fixture.heatMap).toHaveLength(STAGES.length * ALBUMINURIA.length);
  });
});

describe("formatValue", () => {
  it("cuts to one decimal so the shown value keeps its stage", () => {
    expect(formatValue(23.638868966538634)).toBe("23.6");
    expect(formatValue(59.96)).toBe("59.9");
    expect(formatValue(45)).toBe("45");
  });
});

describe("timeAgo", () => {
  it("counts whole calendar months", () => {
    expect(monthsBetween("2026-01-31", "2026-02-28")).toBe(0);
    expect(monthsBetween("2026-01-31", "2026-03-01")).toBe(1);
    expect(monthsBetween("1946-10-19", "2026-12-04")).toBe(961);
  });

  it("says how old a result is", () => {
    expect(timeAgo("2026-11-20", "2026-12-04")).toBe("less than a month ago");
    expect(timeAgo("2026-11-04", "2026-12-04")).toBe("1 month ago");
    expect(timeAgo("2025-01-04", "2026-12-04")).toBe("23 months ago");
    expect(timeAgo("2021-01-31", "2026-12-04")).toBe("5 years ago");
  });
});

describe("assess", () => {
  it("returns null without readings", () => {
    expect(assess([])).toBeNull();
  });

  it("uses the latest reading whatever the order", () => {
    const assessment = assess([reading(40, "2026-03-01"), reading(95, "2025-01-01")]);
    expect(assessment?.latestEgfr.value).toBe(40);
    expect(assessment?.stage).toBe("G3b");
  });

  it("is not reduced when the latest reading is normal", () => {
    const assessment = assess([reading(40, "2025-01-01"), reading(75, "2026-01-01")]);
    expect(assessment).toMatchObject({ reduced: false, chronic: false, reducedSince: null });
  });

  it("is chronic after 90 days below 60, not after 89", () => {
    expect(assess([reading(50, "2026-01-01"), reading(55, "2026-04-01")])?.chronic).toBe(true);
    expect(assess([reading(50, "2026-01-02"), reading(55, "2026-04-01")])?.chronic).toBe(false);
  });

  it("restarts the count after a normal reading", () => {
    const assessment = assess([reading(50, "2025-01-01"), reading(70, "2025-12-01"), reading(50, "2026-01-01")]);
    expect(assessment).toMatchObject({ reduced: true, chronic: false, reducedSince: "2026-01-01" });
  });

  it("counts albuminuria lasting 90 days as CKD with normal eGFR", () => {
    const assessment = assess([reading(85, "2026-04-01")], [reading(45, "2026-01-01"), reading(60, "2026-04-01")]);
    expect(assessment).toMatchObject({ reduced: false, albuminuria: "A2", albuminuric: true, chronic: true, risk: "moderate" });
  });

  it("uses the A1 column without a UACR, and the latest UACR with one", () => {
    expect(assess([reading(40, "2026-01-01")])).toMatchObject({ latestUacr: null, albuminuria: null, risk: "high" });
    expect(assess([reading(40, "2026-01-01")], [reading(450, "2026-01-01")])?.risk).toBe("very high");
  });

  it("treats a normal latest UACR as no marker", () => {
    const assessment = assess([reading(85, "2026-04-01")], [reading(45, "2025-01-01"), reading(12, "2026-04-01")]);
    expect(assessment).toMatchObject({ albuminuria: "A1", albuminuric: false, chronic: false });
  });
});

describe("explain", () => {
  it.each(fixture.decisions)("$name", ({ egfr, uacr, chronic, referral, steps }) => {
    const readings = (pairs: (number | string)[][]) => pairs.map(([value, date]) => ({ value: value as number, date: date as string }));
    const assessment = assess(readings(egfr), readings(uacr))!;
    expect(assessment.chronic).toBe(chronic);
    expect(referralIndicated(assessment)).toBe(referral);
    expect(explain(assessment)).toEqual(steps);
  });
});
