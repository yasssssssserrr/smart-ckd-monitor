import { describe, expect, it } from "vitest";
import fixture from "../../shared/kdigo-stages.json";
import { albuminuriaOf } from "./ckd";
import {
  displayName,
  EGFR,
  patientDetails,
  readingsFrom,
  toReading,
  UACR,
  type Observation,
  type Patient,
} from "./fhir";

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
    for (const code of EGFR.codes) {
      const observation = egfr(42.5, "2026-01-15", { code: { coding: [{ system: "http://loinc.org", code }] } });
      expect(toReading(observation)).toMatchObject({ value: 42.5, date: "2026-01-15" });
    }
  });

  it("uses the date as recorded", () => {
    expect(toReading(egfr(50, "2026-01-15T23:30:00-05:00"))?.date).toBe("2026-01-15");
    expect(toReading(egfr(50, "2026-01-15T00:30:00+09:00"))?.date).toBe("2026-01-15");
  });

  it("skips results that are not final, other codes and other units", () => {
    expect(toReading(egfr(50, "2026-01-15", { status: "preliminary" }))).toBeNull();
    expect(toReading(egfr(50, "2026-01-15", { code: { coding: [{ system: "http://loinc.org", code: "2160-0" }] } }))).toBeNull();
    expect(toReading(egfr(50, "2026-01-15", { valueQuantity: { value: 50, system: "http://unitsofmeasure.org", code: "mL/min" } }))).toBeNull();
  });

  it("skips results without a day or with an impossible date", () => {
    expect(toReading(egfr(50, undefined))).toBeNull();
    expect(toReading(egfr(50, "2026-01"))).toBeNull();
    expect(toReading(egfr(50, "2026-02-30"))).toBeNull();
    expect(toReading(egfr(50, "2026-13-01"))).toBeNull();
  });

  it("counts > 60 as 60 and skips other bounds", () => {
    const bound = (comparator: string, value: number) =>
      egfr(value, "2026-01-15", { valueQuantity: { value, comparator, system: "http://unitsofmeasure.org", code: "mL/min/{1.73_m2}" } });
    expect(toReading(bound(">", 60))?.value).toBe(60);
    expect(toReading(bound(">", 30))).toBeNull();
    expect(toReading(bound("<", 15))).toBeNull();
  });
});

describe("readingsFrom", () => {
  it("skips search entries that are not Observations, such as an OperationOutcome", () => {
    const outcome = { resourceType: "OperationOutcome", issue: [{ severity: "warning", code: "informational" }] };
    const withoutCode = { resourceType: "Observation", status: "final" };
    expect(readingsFrom([outcome, egfr(42, "2026-01-15"), withoutCode])).toMatchObject([
      { value: 42, date: "2026-01-15" },
    ]);
  });

  it("reads UACR in mg/g and keeps each test apart", () => {
    const uacr = egfr(120, "2026-01-15", {
      code: { coding: [{ system: "http://loinc.org", code: "9318-7" }] },
      valueQuantity: { value: 120, system: "http://unitsofmeasure.org", code: "mg/g" },
    });
    expect(readingsFrom([uacr, egfr(42, "2026-01-15")], UACR)).toMatchObject([{ value: 120, date: "2026-01-15" }]);
    expect(readingsFrom([uacr, egfr(42, "2026-01-15")], EGFR)).toMatchObject([{ value: 42, date: "2026-01-15" }]);
  });

  it.each(fixture.albuminuriaMgPerMmol)("reads UACR $uacr mg/mmol as stage $stage", ({ uacr, stage }) => {
    const observation = egfr(0, "2026-01-15", {
      code: { coding: [{ system: "http://loinc.org", code: "9318-7" }] },
      valueQuantity: { value: uacr, system: "http://unitsofmeasure.org", code: "mg/mmol" },
    });
    expect(albuminuriaOf(toReading(observation, UACR)!.value)).toBe(stage);
  });

  it("skips UACR given as a bound", () => {
    const uacr = (quantity: Observation["valueQuantity"]) =>
      egfr(0, "2026-01-15", { code: { coding: [{ system: "http://loinc.org", code: "14959-1" }] }, valueQuantity: quantity });
    expect(toReading(uacr({ value: 30, comparator: "<", system: "http://unitsofmeasure.org", code: "mg/g" }), UACR)).toBeNull();
    expect(toReading(uacr({ value: 300, comparator: ">", system: "http://unitsofmeasure.org", code: "mg/g" }), UACR)).toBeNull();
  });
});

describe("displayName", () => {
  it("joins given and family names", () => {
    expect(displayName({ resourceType: "Patient", name: [{ given: ["Ada", "M."], family: "Lovelace" }] })).toBe("Ada M. Lovelace");
  });

  it("handles a patient without a name", () => {
    expect(displayName({ resourceType: "Patient" })).toBe("Unnamed patient");
  });

  it("prefers the official name over a maiden or old one", () => {
    const patient: Patient = {
      resourceType: "Patient",
      name: [
        { use: "maiden", given: ["Ada"], family: "Byron" },
        { use: "official", given: ["Ada"], family: "Lovelace" },
      ],
    };
    expect(displayName(patient)).toBe("Ada Lovelace");
  });
});

describe("patientDetails", () => {
  it("gives gender, age and birth date", () => {
    expect(patientDetails({ resourceType: "Patient", gender: "male", birthDate: "1946-10-19" }, "2026-12-04")).toBe(
      "Male, 80 years, born 1946-10-19",
    );
  });

  it("gives no age for a partial birth date", () => {
    expect(patientDetails({ resourceType: "Patient", birthDate: "1946" }, "2026-12-04")).toBe("born 1946");
    expect(patientDetails({ resourceType: "Patient", birthDate: "1946-10" }, "2026-12-04")).toBe("born 1946-10");
  });

  it("is empty when nothing is known", () => {
    expect(patientDetails({ resourceType: "Patient" }, "2026-12-04")).toBe("");
  });
});
