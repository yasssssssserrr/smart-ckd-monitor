import type Client from "fhirclient/Client";
import { monthsBetween, REDUCED_BELOW, type Reading } from "./ckd";

// Only the FHIR R4 fields the app reads.
interface Coding {
  system?: string;
  code?: string;
}

export interface Observation {
  resourceType: "Observation";
  id?: string;
  status: string;
  code?: { coding?: Coding[] };
  valueQuantity?: { value?: number; comparator?: string; system?: string; code?: string };
  effectiveDateTime?: string;
}

export interface Patient {
  resourceType: "Patient";
  id?: string;
  name?: { use?: string; text?: string; given?: string[]; family?: string }[];
  gender?: string;
  birthDate?: string;
}

export const LOINC = "http://loinc.org";

/** A lab test the app reads: its LOINC codes, its UCUM units, and the lowest lower bound that can stand for the value. */
export interface LabTest {
  codes: readonly string[];
  /** UCUM unit → factor to the unit the app stages in. */
  units: Readonly<Record<string, number>>;
  /** "> 60" proves eGFR is not reduced, so it counts as 60; null: no bound is accepted. */
  lowerBoundFrom: number | null;
}

/** CKD-EPI 2021, CKD-EPI, and MDRD (discouraged by LOINC, still common in test data). */
export const EGFR: LabTest = {
  codes: ["98979-8", "62238-1", "33914-3"],
  units: { "mL/min/{1.73_m2}": 1 },
  lowerBoundFrom: REDUCED_BELOW,
};

/**
 * Albumin/Creatinine and Microalbumin/Creatinine [Mass Ratio] in Urine. mg/mmol × 10 = mg/g: the exact factor is 8.84,
 * but KDIGO 2024 prints its categories as 30/300 mg/g next to 3/30 mg/mmol, so 10 keeps both on the same boundaries.
 */
export const UACR: LabTest = {
  codes: ["9318-7", "14959-1"],
  units: { "mg/g": 1, "mg/mmol": 10 },
  lowerBoundFrom: null,
};

const UCUM = "http://unitsofmeasure.org";
const RESULT_STATUSES = ["final", "amended", "corrected"];
const DAY_PRECISION = /^\d{4}-\d{2}-\d{2}/;

/** The reading, if the Observation is a final result of the test, in its UCUM unit, with a date to the day. */
export function toReading(observation: Observation, test: LabTest = EGFR): Reading | null {
  const quantity = observation.valueQuantity;
  const date = observation.effectiveDateTime;
  const loinc = observation.code?.coding?.find((c) => c.system === LOINC && test.codes.includes(c.code ?? ""))?.code;
  if (
    !RESULT_STATUSES.includes(observation.status) ||
    !loinc ||
    quantity?.system !== UCUM ||
    !Object.hasOwn(test.units, quantity.code ?? "") ||
    typeof quantity.value !== "number" ||
    quantity.value < 0 ||
    !acceptsComparator(test, quantity.comparator, quantity.value) ||
    !date ||
    !DAY_PRECISION.test(date) ||
    !isRealDay(date.slice(0, 10))
  ) {
    return null;
  }
  // the date as recorded, without converting time zones
  const reported = `${quantity.comparator ? `${quantity.comparator} ` : ""}${quantity.value} ${quantity.code}`;
  return {
    value: quantity.value * test.units[quantity.code!],
    date: date.slice(0, 10),
    source: { observationId: observation.id, loinc, reported },
  };
}

/** Rejects dates JavaScript would roll over, such as 2026-02-30 (→ 2 March). */
function isRealDay(day: string): boolean {
  const time = Date.parse(day);
  return !Number.isNaN(time) && new Date(time).toISOString().slice(0, 10) === day;
}

/** Readings of one test from search results; entries that are not Observations (an OperationOutcome) are skipped. */
export function readingsFrom(resources: ReadonlyArray<{ resourceType?: string }>, test: LabTest = EGFR): Reading[] {
  return resources
    .filter((resource): resource is Observation => resource.resourceType === "Observation")
    .map((observation) => toReading(observation, test))
    .filter((reading) => reading !== null);
}

/** An exact value, or a lower bound the test accepts; any other comparator leaves the value unknown. */
function acceptsComparator(test: LabTest, comparator: string | undefined, value: number): boolean {
  if (comparator === undefined) {
    return true;
  }
  return test.lowerBoundFrom !== null && (comparator === ">" || comparator === ">=") && value >= test.lowerBoundFrom;
}

export function displayName(patient: Patient): string {
  const names = patient.name ?? [];
  const name =
    names.find((n) => n.use === "official") ??
    names.find((n) => n.use !== "old" && n.use !== "maiden") ??
    names[0];
  if (!name) {
    return "Unnamed patient";
  }
  return name.text ?? [...(name.given ?? []), name.family].filter(Boolean).join(" ");
}

/** "Male, 80 years, born 1946-10-19"; no age when the birth date is only a year or a month. */
export function patientDetails(patient: Patient, today: string): string {
  const { gender, birthDate } = patient;
  const born = birthDate && (isRealDay(birthDate)
    ? `${Math.floor(monthsBetween(birthDate, today) / 12)} years, born ${birthDate}`
    : `born ${birthDate}`);
  return [gender && gender.charAt(0).toUpperCase() + gender.slice(1), born].filter(Boolean).join(", ");
}

/** All results of one test for the patient in context. */
export async function loadReadings(client: Client, test: LabTest): Promise<Reading[]> {
  const codes = test.codes.map((code) => `${LOINC}|${code}`).join(",");
  const resources = await client.patient.request<Array<{ resourceType?: string }>>(
    `Observation?code=${encodeURIComponent(codes)}&_sort=-date&_count=100`,
    { pageLimit: 0, flat: true },
  );
  return readingsFrom(resources, test);
}
