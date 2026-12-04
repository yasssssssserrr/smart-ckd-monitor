import { formatEgfr, timeAgo, today, type Assessment } from "../ckd";

type Severity = "normal" | "info" | "warning" | "critical";

function describe(assessment: Assessment): { severity: Severity; title: string; text: string } {
  const { latest, stage, reducedSince } = assessment;
  const egfr = `Latest eGFR ${formatEgfr(latest.value)} mL/min/1.73 m² on ${latest.date} (${timeAgo(latest.date, today())})`;
  if (!assessment.reduced) {
    return { severity: "normal", title: `${stage}: kidney function not reduced`, text: `${egfr}.` };
  }
  if (!assessment.chronic) {
    return {
      severity: "info",
      title: `${stage}: reduced eGFR, not yet confirmed`,
      text: `${egfr}. CKD requires reduced kidney function for more than 3 months: repeat eGFR within 3 months.`,
    };
  }
  const severe = stage === "G4" || stage === "G5";
  return {
    severity: severe ? "critical" : "warning",
    title: `Chronic kidney disease ${stage}`,
    text: `${egfr}, below 60 since ${reducedSince}.${severe ? " Consider referral to nephrology." : ""}`,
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
      <span className={`badge ${severity}`}>{assessment.stage}</span>
      <div>
        <h2>{title}</h2>
        <p>{text}</p>
      </div>
    </section>
  );
}
