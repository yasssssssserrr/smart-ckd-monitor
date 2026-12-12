import { explain, formatValue, referralIndicated, timeAgo, today, type Assessment, type Risk } from "../ckd";

type Severity = "normal" | "info" | "warning" | "critical";

/** The same severity the CDS card gives, from the heat map risk. */
const SEVERITY: Record<Risk, Severity> = { low: "info", moderate: "info", high: "warning", "very high": "critical" };

function describe(assessment: Assessment): { severity: Severity; title: string; text: string } {
  const { latestEgfr, latestUacr, stage, albuminuria, reducedSince, albuminuriaSince, risk } = assessment;
  const now = today();
  const egfr = `Latest eGFR ${formatValue(latestEgfr.value)} mL/min/1.73 m² on ${latestEgfr.date} (${timeAgo(latestEgfr.date, now)})`;
  const uacr = latestUacr
    ? `latest UACR ${formatValue(latestUacr.value)} mg/g on ${latestUacr.date} (${timeAgo(latestUacr.date, now)})`
    : "albuminuria not measured: order a urine albumin-to-creatinine ratio to complete staging";
  const results = `${egfr}; ${uacr}.`;
  const category = albuminuria ? `${stage} ${albuminuria}` : stage;

  if (!assessment.reduced && !assessment.albuminuric) {
    return { severity: "normal", title: `${category}: no marker of kidney disease`, text: results };
  }
  if (!assessment.chronic) {
    const marker = assessment.reduced ? "reduced eGFR" : "albuminuria";
    return {
      severity: "info",
      title: `${category}: ${marker}, not yet confirmed`,
      text: `${results} CKD requires a marker that lasts more than 3 months: repeat within 3 months.`,
    };
  }
  const since = [
    reducedSince && `eGFR below 60 since ${reducedSince}`,
    albuminuriaSince && `UACR 30 mg/g or more since ${albuminuriaSince}`,
  ].filter(Boolean).join("; ");
  const referral = referralIndicated(assessment) ? " Consider referral to nephrology." : "";
  return {
    severity: SEVERITY[risk],
    title: `Chronic kidney disease ${category}: ${risk} risk`,
    // both clauses start with a unit name (eGFR, UACR), which keeps its own case
    text: `${results} ${since}.${referral}`,
  };
}

export function StageSummary({ assessment }: { assessment: Assessment | null }) {
  if (!assessment) {
    return (
      <section className="summary">
        <span className="badge none" aria-hidden="true">–</span>
        <div>
          <h2>No eGFR results</h2>
          <p>
            This patient has no final eGFR results (LOINC 98979-8, 62238-1 or 33914-3) in mL/min/1.73 m², so no stage
            can be given.
          </p>
        </div>
      </section>
    );
  }
  const { severity, title, text } = describe(assessment);
  return (
    <section className="summary">
      <span className={`badge ${severity}`}>
        {assessment.stage}
        {assessment.albuminuria && <span className="badge-albuminuria">{assessment.albuminuria}</span>}
      </span>
      <div>
        <h2>{title}</h2>
        <p>{text}</p>
        <details>
          <summary>How this was decided</summary>
          <ul>
            {explain(assessment).map((step) => (
              <li key={step}>{step}</li>
            ))}
          </ul>
        </details>
      </div>
    </section>
  );
}
