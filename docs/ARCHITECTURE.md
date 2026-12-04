# Architecture

SMART CKD Monitor helps a clinician notice reduced kidney function. It has two independent parts that an EHR integrates through two HL7 standards:

| Part | Standard | What it does |
|---|---|---|
| **CKD app** (`app/`) | SMART App Launch 2.x | Launched from the EHR in the context of a patient; shows the eGFR trend and the CKD stage |
| **CDS service** (`cds-service/`) | CDS Hooks 2.0 | Called by the EHR when a patient chart is opened (`patient-view`); returns a card when eGFR is reduced, with a link that launches the app |

Neither part stores data. Both read FHIR R4 data owned by the EHR.

## Clinical logic

Both parts apply the same rules, from KDIGO 2024 (*Clinical Practice Guideline for the Evaluation and Management of CKD*):

- **GFR category** from the latest eGFR in mL/min/1.73 m²: G1 ≥ 90, G2 60–89, G3a 45–59, G3b 30–44, G4 15–29, G5 < 15.
- **Chronicity**: CKD requires reduced kidney function for more than 3 months. The service counts back from the latest reading through the consecutive readings below 60; if the oldest of them is at least 90 days before the latest, the reduction is chronic.
- **Which observations count**: final, amended or corrected Observations with LOINC [98979-8](https://loinc.org/98979-8) (CKD-EPI 2021), [62238-1](https://loinc.org/62238-1) (CKD-EPI) or [33914-3](https://loinc.org/33914-3) (MDRD, discouraged by LOINC but still common in test data), a `valueQuantity` in UCUM `mL/min/{1.73_m2}` and an effective date to the day. Labs often report "> 60" or "> 90": a lower bound of at least 60 proves eGFR is not reduced, so it counts as that value; any other comparator leaves the value unknown. Anything else is ignored rather than guessed.

| Latest eGFR | Chronic | Card |
|---|---|---|
| ≥ 60 | – | none (no alert fatigue for normal values) |
| < 60 | no | `info`: reduced eGFR, repeat within 3 months to confirm |
| 45–59 or 30–44 | yes | `warning`: CKD G3a / G3b |
| < 30 | yes | `critical`: CKD G4 / G5 |

The GFR thresholds live once as test data in [`shared/kdigo-stages.json`](../shared/kdigo-stages.json). The Java and the TypeScript test suites both run against that file, so the two implementations cannot drift apart.

The service only uses eGFR. Albuminuria (the KDIGO A-categories), the cause of CKD and medication checks are out of scope for now (see [Roadmap](#roadmap)).

## System context

```mermaid
flowchart LR
    Clinician((Clinician))
    subgraph EHR["EHR (e.g. SMART sandbox)"]
        UI["EHR user interface"]
        Auth["Authorization server<br/>(OAuth 2.0 / SMART)"]
        FHIR["FHIR R4 server"]
    end
    App["CKD app<br/>React + TypeScript<br/>static files"]
    CDS["CDS service<br/>Spring Boot + HAPI FHIR"]

    Clinician --> UI
    UI -- "1 patient-view hook<br/>(context + prefetch)" --> CDS
    CDS -- "2 cards" --> UI
    UI -- "3 SMART launch<br/>(from a card link or the app menu)" --> App
    App -- "4 authorize" --> Auth
    App -- "5 FHIR reads<br/>(bearer token)" --> FHIR
```

## SMART App Launch (app)

The app is a static single-page application and a *public* SMART client: it has no secret and uses the authorization code flow with PKCE, handled by [fhirclient.js](https://github.com/smart-on-fhir/client-js).

```mermaid
sequenceDiagram
    participant EHR
    participant Launch as app: launch.html
    participant Auth as Authorization server
    participant Main as app: index.html
    participant FHIR as FHIR server
    EHR->>Launch: open with iss + launch
    Launch->>FHIR: GET .well-known/smart-configuration
    Launch->>Auth: authorize (code flow + PKCE)
    Auth-->>Main: redirect with code
    Main->>Auth: exchange code for token (patient in token response)
    Main->>FHIR: GET Patient/{id}
    Main->>FHIR: GET Observation?patient={id}&code=eGFR codes
    Main->>Main: assess eGFR, render trend and stage
```

Requested scopes, least privilege: `launch openid fhirUser patient/Patient.rs patient/Observation.rs`. The app also supports a standalone launch (`launch/patient`), which is how the public demo starts it from the SMART launcher.

## CDS Hooks (service)

```mermaid
sequenceDiagram
    participant EHR
    participant CDS as CDS service
    EHR->>CDS: GET /cds-services (discovery)
    CDS-->>EHR: service ckd-egfr, hook patient-view, prefetch template
    Note over EHR: clinician opens a chart
    EHR->>CDS: POST /cds-services/ckd-egfr<br/>context.patientId + prefetch.egfr (Bundle)
    CDS->>CDS: extract eGFR readings, assess
    CDS-->>EHR: { cards: [...] } (empty if eGFR is normal)
```

- **Prefetch only.** The service declares a prefetch query for the eGFR Observations, and the EHR sends the result with the request. If the prefetch is missing, the service answers `412 Precondition Failed`, as CDS Hooks allows. It does not query the EHR's FHIR server itself: following the `fhirServer` URL from an unauthenticated request would let any caller make the service send requests to any address (SSRF).
- **Cards** have a `source` and, for reduced eGFR, a `smart` link that launches the app for the same patient.
- **CORS** is open on `/cds-services/**`, because browser-based EHRs such as the CDS Hooks sandbox call the service from the browser.

## Modules

```text
cds-service/src/main/java/de/ibourk/ckd/
├── CkdServiceApplication.java
├── CkdProperties.java                 ckd.app-launch-url (the app link in cards)
├── domain/        no FHIR or web types
│   ├── CkdStage.java                  GFR category G1–G5
│   ├── EgfrReading.java               value + date
│   └── KidneyFunctionAssessment.java  latest reading, stage, chronicity
├── fhir/
│   └── EgfrObservations.java          FHIR R4 Bundle → eGFR readings (HAPI FHIR)
└── hooks/         CDS Hooks API
    ├── CdsHooksController.java        discovery + patient-view endpoints
    ├── CkdCards.java                  assessment → card
    └── CdsHooksApi.java               request and response records

app/src/
├── launch.ts      SMART authorize
├── main.tsx       SMART ready → App
├── fhir.ts        FHIR reads, Observation → eGFR readings
├── ckd.ts         same domain rules as the service
└── components/    patient header, stage badge, trend chart
```

Dependencies point inwards: `hooks` and `fhir` use `domain`; `domain` uses neither. The domain rules can be tested without FHIR or HTTP.

## Decisions

| Decision | Why |
|---|---|
| FHIR R4, not R5 | SMART and CDS Hooks sandboxes, US Core and the German ISiK profiles are R4 |
| Two deployables, no shared runtime code | The app is static files, so it can be hosted anywhere (GitHub Pages); the service scales on its own. The rules are shared as test data instead of code |
| No database, no session state | Both parts read the EHR's data on demand; nothing to secure at rest |
| Spring Boot 4 + HAPI FHIR | The Java stack used in German and international health IT; HAPI parses and models FHIR properly |
| React + TypeScript + Vite, fhirclient.js | The reference SMART client library; React is what most job ads ask for |
| No alerts for normal values | Interruptive alerts for normal results cause alert fatigue |

## Not built yet

- **Verifying the EHR's JWT.** CDS Hooks requires EHRs to sign their requests with a JWT, and production services must verify it against the EHR's JWKS. Until then the service must not be exposed to real data.
- Deployment of the service (the app goes to GitHub Pages).

## Roadmap

1. JWT verification of CDS clients (allowlist of issuers and their JWKS URLs).
2. `order-sign` hook: warn when a drug that needs dose adjustment is ordered for a patient with eGFR < 30.
3. Albuminuria (UACR) for the full KDIGO heat map (G × A).
