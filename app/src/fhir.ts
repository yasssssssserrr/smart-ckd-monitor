import type Client from "fhirclient/Client";
import { monthsBetween, REDUCED_BELOW, type EgfrReading } from "./ckd";

// Only the FHIR R4 fields the app reads.
interface Coding {
  system?: string;
  code?: string;
}

export interface Observation {
  resourceType: "Observation";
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
/** CKD-EPI 2021, CKD-EPI, and MDRD (discouraged by LOINC, still common in test data). */
export const EGFR_CODES = ["98979-8", "62238-1", "33914-3"];

const UCUM = "http://unitsofmeasure.org";
const EGFR_UNIT = "mL/min/{1.73_m2}";
const RESULT_STATUSES = ["final", "amended", "corrected"];
const DAY_PRECISION = /^\d{4}-\d{2}-\d{2}/;

/** The reading, if the Observation is a final eGFR result with a UCUM value and a date to the day. */
export function toReading(observation: Observation): EgfrReading | null {
  const quantity = observation.valueQuantity;
  const date = observation.effectiveDateTime;
  const isEgfr = observation.code?.coding?.some((c) => c.system === LOINC && EGFR_CODES.includes(c.code ?? ""));
  if (
    !RESULT_STATUSES.includes(observation.status) ||
    !isEgfr ||
    quantity?.system !== UCUM ||
    quantity.code !== EGFR_UNIT ||
    typeof quantity.value !== "number" ||
    quantity.value < 0 ||
    !isExactOrNotReduced(quantity.comparator, quantity.value) ||
    !date ||
    !DAY_PRECISION.test(date) ||
    !isRealDay(date.slice(0, 10))
  ) {
    return null;
  }
  // the date as recorded, without converting time zones
  return { value: quantity.value, date: date.slice(0, 10) };
}

/** Rejects dates JavaScript would roll over, such as 2026-02-30 (→ 2 March). */
function isRealDay(day: string): boolean {
  const time = Date.parse(day);
  return !Number.isNaN(time) && new Date(time).toISOString().slice(0, 10) === day;
}

/** eGFR readings from search results; entries that are not Observations (an OperationOutcome) are skipped. */
export function readingsFrom(resources: ReadonlyArray<{ resourceType?: string }>): EgfrReading[] {
  return resources
    .filter((resource): resource is Observation => resource.resourceType === "Observation")
    .map(toReading)
    .filter((reading) => reading !== null);
}

/** "> 60" proves eGFR is not reduced, so it counts as 60; any other comparator leaves the value unknown. */
function isExactOrNotReduced(comparator: string | undefined, value: number): boolean {
  if (comparator === undefined) {
    return true;
  }
  return (comparator === ">" || comparator === ">=") && value >= REDUCED_BELOW;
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

/** All eGFR results of the patient in context. */
export async function loadEgfr(client: Client): Promise<EgfrReading[]> {
  const codes = EGFR_CODES.map((code) => `${LOINC}|${code}`).join(",");
  const resources = await client.patient.request<Array<{ resourceType?: string }>>(
    `Observation?code=${encodeURIComponent(codes)}&_sort=-date&_count=100`,
    { pageLimit: 0, flat: true },
  );
  return readingsFrom(resources);
}
