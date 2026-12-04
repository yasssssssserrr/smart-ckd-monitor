import { assess, type Reading } from "./ckd";
import { EgfrChart } from "./components/EgfrChart";
import { PatientHeader } from "./components/PatientHeader";
import { RiskMatrix } from "./components/RiskMatrix";
import { StageSummary } from "./components/StageSummary";
import type { Patient } from "./fhir";

export function App({ patient, egfr, uacr }: { patient: Patient; egfr: Reading[]; uacr: Reading[] }) {
  const assessment = assess(egfr, uacr);
  const oldestFirst = [...egfr].sort((a, b) => a.date.localeCompare(b.date));

  return (
    <main>
      <PatientHeader patient={patient} />
      <StageSummary assessment={assessment} />
      {assessment && <RiskMatrix assessment={assessment} uacr={uacr} />}
      {oldestFirst.length > 0 && <EgfrChart readings={oldestFirst} />}
      <p className="source">Rules: KDIGO 2024 Clinical Practice Guideline for the Evaluation and Management of CKD.</p>
    </main>
  );
}
