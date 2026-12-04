import FHIR from "fhirclient/browser";

// EHR launch passes a launch token; a standalone launch asks the user to pick a patient.
const ehrLaunch = new URLSearchParams(window.location.search).has("launch");

FHIR.oauth2
  .authorize({
    clientId: import.meta.env.VITE_CLIENT_ID ?? "smart-ckd-monitor",
    scope: `${ehrLaunch ? "launch" : "launch/patient"} openid fhirUser patient/Patient.rs patient/Observation.rs`,
    redirectUri: "index.html",
    pkceMode: "required", // public client: PKCE (S256), as SMART App Launch 2 requires
  })
  .catch((error: unknown) => {
    const status = document.getElementById("status");
    if (status) {
      status.textContent = `Could not start the SMART launch: ${error instanceof Error ? error.message : String(error)}`;
    }
  });
