// KDIGO 2024 rules; the same as the CDS service (cds-service/.../domain). shared/kdigo-stages.json tests both.

export type Stage = "G1" | "G2" | "G3a" | "G3b" | "G4" | "G5";

/** One eGFR result in mL/min/1.73 m², on the day (YYYY-MM-DD) it was measured. */
export interface EgfrReading {
  value: number;
  date: string;
}

export interface Assessment {
  latest: EgfrReading;
  stage: Stage;
  /** Oldest date of the unbroken run of readings below 60 that ends with the latest; null if not reduced. */
  reducedSince: string | null;
  reduced: boolean;
  chronic: boolean;
}

/** eGFR below this is reduced kidney function. */
export const REDUCED_BELOW = 60;
/** CKD requires reduced kidney function for more than 3 months. */
export const CHRONIC_AFTER_DAYS = 90;

const LOWER_BOUNDS: ReadonlyArray<readonly [Stage, number]> = [
  ["G1", 90],
  ["G2", 60],
  ["G3a", 45],
  ["G3b", 30],
  ["G4", 15],
  ["G5", 0],
];

export function stageOf(egfr: number): Stage {
  const match = LOWER_BOUNDS.find(([, lowerBound]) => egfr >= lowerBound);
  if (!match) {
    throw new RangeError(`eGFR must be a non-negative number: ${egfr}`);
  }
  return match[0];
}

/** eGFR for display, cut (not rounded) to one decimal so it never shows across a stage boundary: 59.96 → "59.9". */
export function formatEgfr(egfr: number): string {
  return String(Math.trunc(egfr * 10) / 10);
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

export function assess(readings: readonly EgfrReading[]): Assessment | null {
  const newestFirst = [...readings].sort((a, b) => b.date.localeCompare(a.date));
  const latest = newestFirst[0];
  if (!latest) {
    return null;
  }
  let reducedSince: string | null = null;
  for (const reading of newestFirst) {
    if (reading.value >= REDUCED_BELOW) {
      break;
    }
    reducedSince = reading.date;
  }
  return {
    latest,
    stage: stageOf(latest.value),
    reducedSince,
    reduced: reducedSince !== null,
    chronic: reducedSince !== null && daysBetween(reducedSince, latest.date) >= CHRONIC_AFTER_DAYS,
  };
}
