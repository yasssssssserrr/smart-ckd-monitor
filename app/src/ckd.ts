// KDIGO 2024 rules; the same as the CDS service (cds-service/.../domain). shared/kdigo-stages.json tests both.

export type Stage = "G1" | "G2" | "G3a" | "G3b" | "G4" | "G5";
export type Albuminuria = "A1" | "A2" | "A3";
export type Risk = "low" | "moderate" | "high" | "very high";

/** One lab result (eGFR in mL/min/1.73 m², UACR in mg/g) on the day (YYYY-MM-DD) it was measured. */
export interface Reading {
  value: number;
  date: string;
  /** The Observation behind the value: its id, matched LOINC code, and the result as reported. */
  source?: { observationId?: string; loinc: string; reported: string };
}

export interface Assessment {
  latestEgfr: Reading;
  stage: Stage;
  /** Oldest date of the unbroken run of eGFR below 60 that ends with the latest; null if not reduced. */
  reducedSince: string | null;
  /** null if albuminuria was never measured. */
  latestUacr: Reading | null;
  albuminuria: Albuminuria | null;
  /** Oldest date of the unbroken run of UACR of at least 30 mg/g that ends with the latest; null if none. */
  albuminuriaSince: string | null;
  reduced: boolean;
  albuminuric: boolean;
  /** A CKD marker (reduced eGFR or albuminuria) that has lasted at least 90 days. */
  chronic: boolean;
  /** Heat map risk; without a UACR it is the A1 column, the lowest the eGFR alone supports. */
  risk: Risk;
}

/** eGFR below this is reduced kidney function. */
export const REDUCED_BELOW = 60;
/** UACR from this value (mg/g) is moderately increased albuminuria. */
export const ALBUMINURIA_FROM = 30;
/** UACR above this value (mg/g) is severely increased albuminuria. */
export const SEVERE_ALBUMINURIA_ABOVE = 300;
/** CKD requires its marker for more than 3 months. */
export const CHRONIC_AFTER_DAYS = 90;

const LOWER_BOUNDS: ReadonlyArray<readonly [Stage, number]> = [
  ["G1", 90],
  ["G2", 60],
  ["G3a", 45],
  ["G3b", 30],
  ["G4", 15],
  ["G5", 0],
];

export const STAGES: readonly Stage[] = LOWER_BOUNDS.map(([stage]) => stage);
export const ALBUMINURIA: readonly Albuminuria[] = ["A1", "A2", "A3"];

/** KDIGO 2024 heat map: risk of CKD progression per GFR category, for A1, A2 and A3. */
export const HEAT_MAP: Readonly<Record<Stage, readonly [Risk, Risk, Risk]>> = {
  G1: ["low", "moderate", "high"],
  G2: ["low", "moderate", "high"],
  G3a: ["moderate", "high", "very high"],
  G3b: ["high", "very high", "very high"],
  G4: ["very high", "very high", "very high"],
  G5: ["very high", "very high", "very high"],
};

export function stageOf(egfr: number): Stage {
  const match = LOWER_BOUNDS.find(([, lowerBound]) => egfr >= lowerBound);
  if (!match) {
    throw new RangeError(`eGFR must be a non-negative number: ${egfr}`);
  }
  return match[0];
}

export function albuminuriaOf(uacr: number): Albuminuria {
  if (!(uacr >= 0)) {
    throw new RangeError(`UACR must be a non-negative number: ${uacr}`);
  }
  if (uacr > SEVERE_ALBUMINURIA_ABOVE) {
    return "A3";
  }
  return uacr >= ALBUMINURIA_FROM ? "A2" : "A1";
}

export function riskOf(stage: Stage, albuminuria: Albuminuria): Risk {
  return HEAT_MAP[stage][ALBUMINURIA.indexOf(albuminuria)];
}

/** A value for display, cut (not rounded) to one decimal so it never shows across a boundary: 59.96 → "59.9". */
export function formatValue(value: number): string {
  return String(Math.trunc(value * 10) / 10);
}

export function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(to) - Date.parse(from)) / 86_400_000);
}

/** Whole calendar months from one YYYY-MM-DD date to a later one. */
export function monthsBetween(from: string, to: string): number {
  const [fy, fm, fd] = from.split("-").map(Number);
  const [ty, tm, td] = to.split("-").map(Number);
  return (ty - fy) * 12 + (tm - fm) - (td < fd ? 1 : 0);
}

/** How long ago a result was taken, so an old result is not read as current: "3 months ago", "5 years ago". */
export function timeAgo(date: string, today: string): string {
  const months = monthsBetween(date, today);
  if (months < 1) {
    return "less than a month ago";
  }
  if (months < 24) {
    return months === 1 ? "1 month ago" : `${months} months ago`;
  }
  return `${Math.floor(months / 12)} years ago`;
}

/** Today as YYYY-MM-DD in the user's time zone. */
export function today(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
}

/** Newest first; the date of the oldest reading in the unbroken abnormal run that starts with the newest. */
function abnormalSince(newestFirst: readonly Reading[], abnormal: (value: number) => boolean): string | null {
  let since: string | null = null;
  for (const reading of newestFirst) {
    if (!abnormal(reading.value)) {
      break;
    }
    since = reading.date;
  }
  return since;
}

const newestFirst = (readings: readonly Reading[]) => [...readings].sort((a, b) => b.date.localeCompare(a.date));
const lasting = (since: string | null, latest: Reading | null) =>
  since !== null && latest !== null && daysBetween(since, latest.date) >= CHRONIC_AFTER_DAYS;

/** Needs at least one eGFR: the GFR category is the axis everything else is read against. */
export function assess(egfr: readonly Reading[], uacr: readonly Reading[] = []): Assessment | null {
  const egfrNewestFirst = newestFirst(egfr);
  const latestEgfr = egfrNewestFirst[0];
  if (!latestEgfr) {
    return null;
  }
  const uacrNewestFirst = newestFirst(uacr);
  const latestUacr = uacrNewestFirst[0] ?? null;
  const stage = stageOf(latestEgfr.value);
  const albuminuria = latestUacr ? albuminuriaOf(latestUacr.value) : null;
  const reducedSince = abnormalSince(egfrNewestFirst, (value) => value < REDUCED_BELOW);
  const albuminuriaSince = abnormalSince(uacrNewestFirst, (value) => value >= ALBUMINURIA_FROM);
  return {
    latestEgfr,
    stage,
    reducedSince,
    latestUacr,
    albuminuria,
    albuminuriaSince,
    reduced: reducedSince !== null,
    albuminuric: albuminuriaSince !== null,
    chronic: lasting(reducedSince, latestEgfr) || lasting(albuminuriaSince, latestUacr),
    risk: riskOf(stage, albuminuria ?? "A1"),
  };
}

/** eGFR below 30 or UACR above 300 mg/g. */
export function referralIndicated({ stage, albuminuria }: Assessment): boolean {
  return stage === "G4" || stage === "G5" || albuminuria === "A3";
}

const GFR_RANGE: Readonly<Record<Stage, string>> = {
  G1: "eGFR 90 or more",
  G2: "eGFR from 60 to below 90",
  G3a: "eGFR from 45 to below 60",
  G3b: "eGFR from 30 to below 45",
  G4: "eGFR from 15 to below 30",
  G5: "eGFR below 15",
};

const UACR_RANGE: Readonly<Record<Albuminuria, string>> = {
  A1: "UACR below 30 mg/g",
  A2: "UACR from 30 to 300 mg/g",
  A3: "UACR above 300 mg/g",
};

function provenance({ source }: Reading): string {
  if (!source) {
    return "";
  }
  const observation = source.observationId ? `Observation/${source.observationId}, ` : "";
  return ` (${observation}LOINC ${source.loinc}, reported as ${source.reported})`;
}

/**
 * How an assessment was reached, one rule per line. The CDS service builds the same lines (AssessmentExplanation);
 * shared/kdigo-stages.json tests both. The app loads every result, so it has no "history cut short" case.
 */
export function explain(assessment: Assessment): string[] {
  const { latestEgfr, latestUacr, stage, albuminuria, reducedSince, albuminuriaSince, risk, chronic } = assessment;
  const steps = [`eGFR used: ${formatValue(latestEgfr.value)} mL/min/1.73 m² on ${latestEgfr.date}${provenance(latestEgfr)}.`];
  if (latestEgfr.source?.reported.startsWith(">")) {
    steps.push("The lab reported a lower bound, counted as that value: the true GFR category may be better.");
  }
  if (latestEgfr.source?.loinc === "33914-3") {
    steps.push("LOINC 33914-3 is an MDRD estimate, which LOINC discourages.");
  }
  steps.push(`GFR category ${stage}: ${GFR_RANGE[stage]}.`);
  if (latestUacr && albuminuria) {
    steps.push(`UACR used: ${formatValue(latestUacr.value)} mg/g on ${latestUacr.date}${provenance(latestUacr)}.`);
    if (latestUacr.source?.reported.endsWith("mg/mmol")) {
      steps.push("mg/mmol was converted to mg/g with the factor 10 of the KDIGO tables, not 8.84.");
    }
    steps.push(`Albuminuria category ${albuminuria}: ${UACR_RANGE[albuminuria]}.`);
  } else {
    steps.push("UACR: not measured, so the risk is read in the A1 column, the lowest the eGFR alone supports.");
  }
  if (reducedSince) {
    steps.push(`eGFR below 60 since ${reducedSince}: ${daysBetween(reducedSince, latestEgfr.date)} days (CKD needs at least 90).`);
  }
  if (albuminuriaSince && latestUacr) {
    steps.push(`UACR of 30 mg/g or more since ${albuminuriaSince}: ${daysBetween(albuminuriaSince, latestUacr.date)} days (CKD needs at least 90).`);
  }
  steps.push(`KDIGO 2024 heat map, ${stage} with ${albuminuria ?? "A1"}: ${risk} risk.`);
  if ((assessment.reduced || assessment.albuminuric) && !chronic) {
    steps.push("Not confirmed: no marker has lasted at least 90 days in the results received.");
  }
  if (chronic && referralIndicated(assessment)) {
    steps.push("Nephrology referral: eGFR below 30 or UACR above 300 mg/g.");
  }
  return steps;
}
