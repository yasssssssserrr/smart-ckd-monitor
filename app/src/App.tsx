import { assess, type EgfrReading } from "./ckd";
import { EgfrChart } from "./components/EgfrChart";
import { PatientHeader } from "./components/PatientHeader";
import { StageSummary } from "./components/StageSummary";
import type { Patient } from "./fhir";

export function App({ patient, readings }: { patient: Patient; readings: EgfrReading[] }) {
  const assessment = assess(readings);
  const oldestFirst = [...readings].sort((a, b) => a.date.localeCompare(b.date));

  return (
    <main>
      <PatientHeader patient={patient} />
      <StageSummary assessment={assessment} />
      {oldestFirst.length > 0 && <EgfrChart readings={oldestFirst} />}
      <p className="source">Rules: KDIGO 2024 Clinical Practice Guideline for the Evaluation and Management of CKD.</p>
    </main>
  );
}
