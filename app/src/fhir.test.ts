import { describe, expect, it } from "vitest";
import { displayName, EGFR_CODES, toReading, type Observation } from "./fhir";

function egfr(value: number, date: string | undefined, changes: Partial<Observation> = {}): Observation {
  return {
    resourceType: "Observation",
    status: "final",
    code: { coding: [{ system: "http://loinc.org", code: "98979-8" }] },
    valueQuantity: { value, system: "http://unitsofmeasure.org", code: "mL/min/{1.73_m2}" },
    effectiveDateTime: date,
    ...changes,
  };
}

describe("toReading", () => {
  it("reads final eGFR results with all three LOINC codes", () => {
    for (const code of EGFR_CODES) {
      const observation = egfr(42.5, "2026-01-15", { code: { coding: [{ system: "http://loinc.org", code }] } });
      expect(toReading(observation)).toEqual({ value: 42.5, date: "2026-01-15" });
    }
  });

  it("uses the date as recorded", () => {
    expect(toReading(egfr(50, "2026-01-15T23:30:00+01:00"))?.date).toBe("2026-01-15");
  });

  it("skips results that are not final, other codes and other units", () => {
    expect(toReading(egfr(50, "2026-01-15", { status: "preliminary" }))).toBeNull();
    expect(toReading(egfr(50, "2026-01-15", { code: { coding: [{ system: "http://loinc.org", code: "2160-0" }] } }))).toBeNull();
    expect(toReading(egfr(50, "2026-01-15", { valueQuantity: { value: 50, system: "http://unitsofmeasure.org", code: "mL/min" } }))).toBeNull();
  });

  it("skips results without a day", () => {
    expect(toReading(egfr(50, undefined))).toBeNull();
    expect(toReading(egfr(50, "2026-01"))).toBeNull();
  });

  it("counts > 60 as 60 and skips other bounds", () => {
    const bound = (comparator: string, value: number) =>
      egfr(value, "2026-01-15", { valueQuantity: { value, comparator, system: "http://unitsofmeasure.org", code: "mL/min/{1.73_m2}" } });
    expect(toReading(bound(">", 60))?.value).toBe(60);
    expect(toReading(bound(">", 30))).toBeNull();
    expect(toReading(bound("<", 15))).toBeNull();
  });
});

describe("displayName", () => {
  it("joins given and family names", () => {
    expect(displayName({ resourceType: "Patient", name: [{ given: ["Ada", "M."], family: "Lovelace" }] })).toBe("Ada M. Lovelace");
  });

  it("handles a patient without a name", () => {
    expect(displayName({ resourceType: "Patient" })).toBe("Unnamed patient");
  });
});
