# Architecture

SMART CKD Monitor helps a clinician notice reduced kidney function. It has two independent parts that an EHR integrates through two HL7 standards:

| Part | Standard | What it does |
|---|---|---|
| **CKD app** (`app/`) | SMART App Launch 2.x | Launched from the EHR in the context of a patient; shows the CKD stage, the KDIGO heat map and the eGFR trend |
| **CDS service** (`cds-service/`) | CDS Hooks 2.0 | `patient-view`: a card with suggested orders when a CKD marker is present. `order-select`: a card when a selected metformin or NSAID order does not suit the latest eGFR |

Neither part stores data. Both read FHIR R4 data owned by the EHR.

## Clinical logic

Both parts apply the same rules, from KDIGO 2024 (*Clinical Practice Guideline for the Evaluation and Management of CKD*):

- **GFR category** from the latest eGFR in mL/min/1.73 m²: G1 ≥ 90, G2 60–89, G3a 45–59, G3b 30–44, G4 15–29, G5 < 15.
- **Albuminuria category** from the latest UACR in mg/g: A1 < 30, A2 30–300, A3 > 300.
- **Chronicity**: CKD requires a marker of kidney damage for more than 3 months: eGFR below 60, or UACR of 30 mg/g or more. For each marker the code counts back from the latest reading through the consecutive abnormal readings; if the oldest of them is at least 90 days before the latest, the marker is chronic.
- **Risk** from the KDIGO heat map (GFR category × albuminuria category): low, moderate, high or very high. Without a UACR the risk is read from the A1 column, the lowest the eGFR alone supports, and the card proposes a UACR to complete the staging.
- **Which observations count**: final, amended or corrected Observations with an effective date to the day and
  - eGFR: LOINC [98979-8](https://loinc.org/98979-8) (CKD-EPI 2021), [62238-1](https://loinc.org/62238-1) (CKD-EPI) or [33914-3](https://loinc.org/33914-3) (MDRD, discouraged by LOINC but still common in test data), UCUM `mL/min/{1.73_m2}`. Labs often report "> 60" or "> 90": a lower bound of at least 60 proves eGFR is not reduced, so it counts as that value.
  - UACR: LOINC [9318-7](https://loinc.org/9318-7) or [14959-1](https://loinc.org/14959-1), UCUM `mg/g`, no comparator.

  Anything else is ignored rather than guessed.

| Results | Card (`patient-view`) | Suggestions |
|---|---|---|
| no marker | none (no alert fatigue for normal values) | – |
| a marker, not yet 90 days | `info`: repeat within 3 months to confirm | serum creatinine if eGFR is reduced; UACR if albuminuric or never measured |
| chronic, moderate risk | `info`: CKD G… A…: moderate risk | UACR if never measured |
| chronic, high risk | `warning` | UACR if never measured |
| chronic, very high risk | `critical` | UACR if never measured; nephrology referral for G4/G5 or A3 |

Suggestions are draft FHIR `ServiceRequest`s (`status: draft`, `intent: proposal`) that the clinician accepts in the EHR. The thresholds and the heat map live once as test data in [`shared/kdigo-stages.json`](../shared/kdigo-stages.json). The Java and the TypeScript test suites both run against that file, so the two implementations cannot drift apart.

**Renal dosing** (`order-select`), from the latest eGFR:

| Drug | eGFR | Card |
|---|---|---|
| metformin | < 30 | `critical`: contraindicated (FDA label; KDIGO 2022 Diabetes in CKD), suggestion to remove the draft order |
| metformin | 30–44 | `warning`: at most 1000 mg/day, check kidney function every 3–6 months; do not start |
| systemic NSAIDs (ibuprofen, naproxen, diclofenac, …) | < 30 | `critical`: avoid, suggestion to remove the draft order |
| systemic NSAIDs | 30–59 | `warning`: avoid prolonged use |

A drug is recognised by its RxNorm ingredient or ATC code (metformin and its combinations A10BA02/A10BD, NSAIDs M01AA/AB/AC/AE/AG/AH, not M01AX, which holds glucosamine), and otherwise by ingredient name in the order text. A code the service knows wins over the text. Topical (M02, SNOMED route 6064005) and ophthalmic (54485002) products are skipped. Low-dose aspirin is not flagged. The cause of CKD is out of scope (see [Roadmap](#roadmap)).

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
    Main->>FHIR: GET Observation?patient={id}&code=UACR codes
    Main->>Main: assess, render stage, heat map and trend
```

Requested scopes, least privilege: `launch openid fhirUser patient/Patient.rs patient/Observation.rs`. The app also supports a standalone launch (`launch/patient`), which is how the public demo starts it from the SMART launcher.

## CDS Hooks (service)

```mermaid
sequenceDiagram
    participant EHR
    participant CDS as CDS service
    EHR->>CDS: GET /cds-services (discovery)
    CDS-->>EHR: ckd-egfr (patient-view), ckd-medication-check (order-select), prefetch templates
    Note over EHR: clinician opens a chart
    EHR->>CDS: POST /cds-services/ckd-egfr<br/>context.patientId + prefetch.egfr, prefetch.uacr (Bundles)
    CDS->>CDS: extract readings, assess, look up the heat map
    CDS-->>EHR: { cards: [...] } with suggested ServiceRequests (empty without a marker)
    Note over EHR: clinician selects a draft order
    EHR->>CDS: POST /cds-services/ckd-medication-check<br/>context.selections + draftOrders, prefetch.egfr
    CDS-->>EHR: { cards: [...] } with a delete suggestion for a contraindicated order
```

- **Prefetch only.** The service declares prefetch queries for the eGFR and UACR Observations, and the EHR sends the results with the request. If the prefetch is missing, the service answers `412 Precondition Failed`, as CDS Hooks allows. It does not query the EHR's FHIR server itself: following the `fhirServer` URL from an unauthenticated request would let any caller make the service send requests to any address (SSRF).
- **Cards** have a `source`, a `smart` link that launches the app for the same patient, and, where there is something to order or remove, `suggestions` with `selectionBehavior`.
- **Authentication** is optional (`ckd.cds.verify-jwt`). When on, `CdsAuthInterceptor` checks the bearer JWT of every POST with `CdsJwtVerifier` (Nimbus JOSE + JWT): the issuer must be in the configured allowlist, the signature must verify against that issuer's configured JWKS (cached and rate-limited by Nimbus), `aud` must be the public base URL plus the path called, and `exp`, `iat`, `jti` are required. A `jku` header is only accepted if it equals the configured JWKS URL and is never fetched, since anyone can put a URL in a token (SSRF). Shortcut: the `jti` memory is per instance.
- **Units and history.** UACR in mg/mmol is converted at 10 mg/g per mg/mmol (KDIGO prints 3/30 mg/mmol next to 30/300 mg/g; the exact 8.84 would misplace values near the boundaries). The service cannot page, so a Bundle `next` link is reported on the card as a cut-short history.
- **CORS** is open on `/cds-services/**`, because browser-based EHRs such as the CDS Hooks sandbox call the service from the browser.

## Modules

```text
cds-service/src/main/java/de/ibourk/ckd/
├── CkdServiceApplication.java
├── CkdProperties.java                 ckd.app-launch-url, ckd.cds.* (JWT verification)
├── security/
│   ├── CdsJwtVerifier.java            EHR JWT: issuer, JWKS signature, aud, exp, iat, jti
│   ├── CdsAuthInterceptor.java        401 for a POST without a valid token
│   └── CdsSecurityConfig.java         registers it when verify-jwt is on
├── domain/        no FHIR or web types
│   ├── CkdStage.java                  GFR category G1–G5
│   ├── AlbuminuriaStage.java          albuminuria category A1–A3
│   ├── CkdRisk.java                   KDIGO heat map
│   ├── Reading.java                   value + date, and the Observation it came from
│   ├── KidneyFunctionAssessment.java  latest results, categories, chronicity, risk, referral
│   ├── AssessmentExplanation.java     assessment → one line per rule applied
│   ├── Medication.java                name, RxNorm/ATC codes, systemic or not
│   └── RenalDosing.java               metformin and NSAID rules by eGFR
├── fhir/
│   ├── LabTest.java                   LOINC codes, units and prefetch query per test
│   ├── LabObservations.java           FHIR R4 Bundle → readings (HAPI FHIR)
│   └── DraftOrders.java               order-select draft orders → selected medications
└── hooks/         CDS Hooks API
    ├── CdsHooksController.java        discovery, patient-view and order-select endpoints
    ├── CkdCards.java                  assessment → card with suggested ServiceRequests
    └── CdsHooksApi.java               request and response records

app/src/
├── launch.ts      SMART authorize
├── main.tsx       SMART ready → App
├── fhir.ts        FHIR reads, Observation → readings (eGFR, UACR)
├── ckd.ts         same domain rules as the service
└── components/    patient header, stage badge, KDIGO heat map, trend chart

docker-compose.yml, docker/seed/   local HAPI FHIR with synthetic patients, the service and the app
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

- **Hardening for real data.** JWT verification is built but off by default; a shared `jti` store for several instances, a security review and a test against a real EHR are missing.
- Deployment of the service (the app goes to GitHub Pages).

## Roadmap

1. Map RxNorm clinical-drug codes (SCD/SBD) to their ingredients, and cover more renally cleared drugs.
2. A shared `jti` store for scaled-out deployments, and the cause of CKD.
