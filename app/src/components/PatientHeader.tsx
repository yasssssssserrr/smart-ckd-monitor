import { today } from "../ckd";
import { displayName, patientDetails, type Patient } from "../fhir";

export function PatientHeader({ patient }: { patient: Patient }) {
  const details = patientDetails(patient, today());
  return (
    <header className="patient">
      <h1>{displayName(patient)}</h1>
      {details && <p>{details}</p>}
    </header>
  );
}
