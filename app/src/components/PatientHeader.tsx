import { displayName, type Patient } from "../fhir";

export function PatientHeader({ patient }: { patient: Patient }) {
  const details = [patient.gender, patient.birthDate && `born ${patient.birthDate}`].filter(Boolean).join(", ");
  return (
    <header className="patient">
      <h1>{displayName(patient)}</h1>
      {details && <p>{details}</p>}
    </header>
  );
}
