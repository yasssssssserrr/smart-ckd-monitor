import FHIR from "fhirclient/browser";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import { loadEgfr, type Patient } from "./fhir";
import "./styles.css";

const root = createRoot(document.getElementById("root")!);

async function start() {
  const client = await FHIR.oauth2.ready();
  const [patient, readings] = await Promise.all([client.patient.read() as Promise<Patient>, loadEgfr(client)]);
  root.render(
    <StrictMode>
      <App patient={patient} readings={readings} />
    </StrictMode>,
  );
}

start().catch((error: unknown) => {
  root.render(
    <main className="status" role="alert">
      <h1>CKD Monitor could not load</h1>
      <p>{error instanceof Error ? error.message : String(error)}</p>
      <p>Open the app from an EHR or the SMART launcher, which starts it through launch.html.</p>
    </main>,
  );
});
