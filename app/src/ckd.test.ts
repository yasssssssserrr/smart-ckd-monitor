import { describe, expect, it } from "vitest";
import fixture from "../../shared/kdigo-stages.json";
import { assess, formatEgfr, monthsBetween, stageOf, timeAgo, type EgfrReading } from "./ckd";

const reading = (value: number, date: string): EgfrReading => ({ value, date });

describe("stageOf", () => {
  // the same cases the CDS service's Java tests use
  it.each(fixture.cases)("stages eGFR $egfr as $stage", ({ egfr, stage }) => {
    expect(stageOf(egfr)).toBe(stage);
  });

  it("rejects negative eGFR", () => {
    expect(() => stageOf(-1)).toThrow(RangeError);
  });
});

describe("formatEgfr", () => {
  it("cuts to one decimal so the shown value keeps its stage", () => {
    expect(formatEgfr(23.638868966538634)).toBe("23.6");
    expect(formatEgfr(59.96)).toBe("59.9");
    expect(formatEgfr(45)).toBe("45");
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
    expect(assessment?.latest.value).toBe(40);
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
});
