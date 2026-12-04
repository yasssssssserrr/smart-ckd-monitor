# SMART CKD Monitor

[![CI](https://github.com/yasssssssserrr/smart-ckd-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/yasssssssserrr/smart-ckd-monitor/actions/workflows/ci.yml)

Helps clinicians notice reduced kidney function. An EHR integrates it through two HL7 standards:

| Part | Standard | What it does |
|---|---|---|
| [`cds-service/`](cds-service) | CDS Hooks 2.0 | Called when a patient chart is opened (`patient-view`). Returns a card when eGFR is reduced, with a link that launches the app |
| [`app/`](app) | SMART App Launch 2 | Launched from the EHR for a patient. Shows the CKD stage and the eGFR trend |

Both apply the KDIGO 2024 rules: GFR category G1–G5 from the latest eGFR, and CKD only when eGFR has stayed below 60 for at least 90 days. Normal eGFR gets no card. The [architecture document](docs/ARCHITECTURE.md) explains the rules, the launch and hook flows, and the design decisions.

**Stack:** Java 17, Spring Boot 4, HAPI FHIR (R4) · React 19, TypeScript, Vite, fhirclient.js, Recharts

## Run it

You need Java 17+ and Node.js 22.12+.

```bash
# CDS service on http://localhost:8081/cds-services
cd cds-service && ./mvnw spring-boot:run

# SMART app on http://localhost:5173
cd app && npm install && npm run dev
```

**Launch the app:** open the [SMART launcher](https://launch.smarthealthit.org/?launch_type=provider-ehr&fhir_version=r4&launch_url=http%3A%2F%2Flocalhost%3A5173%2Flaunch.html), choose a patient and press *Launch*. Patient `7099b4c5-6f47-4293-9690-f2afb23b9dd6` has chronic CKD G4 in the sandbox data.

**Call the CDS service:** in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org), add the discovery endpoint `http://localhost:8081/cds-services` and open a patient. Or send a request yourself:

```bash
curl http://localhost:8081/cds-services                      # discovery
curl -X POST http://localhost:8081/cds-services/ckd-egfr \
     -H "Content-Type: application/json" -d @request.json    # patient-view with prefetch.egfr
```

### Configuration

| Variable | Part | Default | Meaning |
|---|---|---|---|
| `CKD_APP_LAUNCH_URL` | service | `http://localhost:5173/launch.html` | Launch URL in the card links |
| `VITE_CLIENT_ID` | app | `smart-ckd-monitor` | SMART client ID registered with the EHR |

## Tests

```bash
cd cds-service && ./mvnw verify   # domain rules, FHIR parsing, cards, HTTP endpoints
cd app && npm test                # domain rules, FHIR parsing
```

The eGFR stage boundaries are test data in [`shared/kdigo-stages.json`](shared/kdigo-stages.json), and both test suites run against it, so the Java and TypeScript rules cannot drift apart. CI runs both suites and builds the app on every push.

## Limits

- **Not for real patient data yet.** The service does not verify the JWT that EHRs sign CDS Hooks requests with (see the [roadmap](docs/ARCHITECTURE.md#roadmap)).
- Only eGFR results with LOINC 98979-8, 62238-1 or 33914-3 and the UCUM unit `mL/min/{1.73_m2}` count. Some sandbox patients have values in `mL/min`, which are not normalised to body surface, so they are skipped rather than guessed.
- The service looks at the newest 50 eGFR results from the prefetch; the app reads all of them.
- Clinical decision support for demonstration. It does not replace clinical judgement.

## License

[MIT](LICENSE) © Yasser Ibourk
