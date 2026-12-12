# SMART CKD Monitor

[![CI](https://github.com/yasssssssserrr/smart-ckd-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/yasssssssserrr/smart-ckd-monitor/actions/workflows/ci.yml)

Helps clinicians notice chronic kidney disease and act on it. An EHR integrates it through two HL7 standards:

| Part | Standard | What it does |
|---|---|---|
| [`cds-service/`](cds-service) | CDS Hooks 2.0 | `patient-view`: stages CKD from eGFR and albuminuria and returns a card with one-click orders (repeat creatinine, UACR, nephrology referral). `order-select`: flags metformin and NSAID orders that the latest eGFR rules out or limits, and offers to remove them |
| [`app/`](app) | SMART App Launch 2 | Launched from the EHR for a patient. Shows the CKD stage, the KDIGO heat map and the eGFR trend |

Both apply the KDIGO 2024 rules: GFR category G1–G5 from the latest eGFR, albuminuria category A1–A3 from the latest urine albumin-to-creatinine ratio (UACR), the risk of progression from the KDIGO heat map, and CKD only when a marker has lasted at least 90 days. Results without a CKD marker get no card. The [architecture document](docs/ARCHITECTURE.md) explains the rules, the launch and hook flows, and the design decisions.

**Stack:** Java 17, Spring Boot 4, HAPI FHIR (R4) · React 19, TypeScript, Vite, fhirclient.js, Recharts

![The app for a sandbox patient: CKD G4 A2, the KDIGO heat map with the patient's cell outlined, and the eGFR trend shaded by GFR category](docs/screenshots/app.png)

The card in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org), with a suggestion that drafts a nephrology referral:

![The CDS Hooks sandbox showing a critical card "CKD G4 A2: very high risk" with a "Refer to nephrology" button](docs/screenshots/cds-hooks-sandbox.png)

## Live demo (synthetic data only)

- **CDS service:** <https://ckd-cds.yellowdune-f36c19a1.swedencentral.azurecontainerapps.io/cds-services>. Add this discovery URL in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org). After an idle period the first call waits for the container to start.
- **CDS service on AWS Lambda:** <https://pv3rrcznjjvg442f5p36ldlniu0ikydu.lambda-url.eu-north-1.on.aws/cds-services>. The same image with the Lambda Web Adapter; the first call after an idle period takes about 10 seconds. How it was built: [docs/DEPLOY-AWS.md](docs/DEPLOY-AWS.md).
- **App:** [launch it from the SMART launcher](https://launch.smarthealthit.org/?launch_type=provider-ehr&fhir_version=r4&launch_url=https%3A%2F%2Fyasssssssserrr.github.io%2Fsmart-ckd-monitor%2Flaunch.html).

## Run it with Docker

```bash
docker compose up --build
```

This starts the app on <http://localhost:5173>, the CDS service on <http://localhost:8081/cds-services>, and a local [HAPI FHIR](https://hapifhir.io) R4 server on <http://localhost:8080/fhir>, seeded with six synthetic patients ([`docker/seed/seed.mjs`](docker/seed/seed.mjs)). The FHIR server is open (no login), so the app launches against it directly:

<http://localhost:5173/launch.html?iss=http://localhost:8080/fhir&patientId=ckd-g4-a3>

| Patient id | Results |
|---|---|
| `ckd-g3b-a2` | chronic G3b A2: very high risk |
| `ckd-g4-a3` | chronic G4 A3: very high risk, nephrology referral |
| `ckd-g3a-no-uacr` | chronic G3a, albuminuria never measured: the card proposes a UACR |
| `ckd-new-reduced` | first reduced eGFR: repeat to confirm |
| `ckd-g2-a2` | albuminuria with normal eGFR: G2 A2 |
| `ckd-normal` | no CKD marker: no card |

## Run it from source

You need Java 17+ and Node.js 22.12+.

```bash
# CDS service on http://localhost:8081/cds-services
cd cds-service && ./mvnw spring-boot:run

# SMART app on http://localhost:5173
cd app && npm install && npm run dev
```

**Launch the app:** open the [SMART launcher](https://launch.smarthealthit.org/?launch_type=provider-ehr&fhir_version=r4&launch_url=http%3A%2F%2Flocalhost%3A5173%2Flaunch.html), choose a patient and press *Launch*. Patient `7099b4c5-6f47-4293-9690-f2afb23b9dd6` has chronic CKD G4 A2 in the sandbox data.

**Call the CDS service:** in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org), add the discovery endpoint `http://localhost:8081/cds-services` and open a patient. Or send a request yourself:

```bash
curl http://localhost:8081/cds-services                      # discovery
curl -X POST http://localhost:8081/cds-services/ckd-egfr \
     -H "Content-Type: application/json" -d @request.json    # patient-view with prefetch.egfr and prefetch.uacr
```

### Configuration

| Variable | Part | Default | Meaning |
|---|---|---|---|
| `CKD_APP_LAUNCH_URL` | service | `http://localhost:5173/launch.html` | Launch URL in the card links |
| `CKD_CDS_VERIFY_JWT` | service | `false` | Require the JWT an EHR signs its requests with (see below) |
| `CKD_CDS_PUBLIC_BASE_URL` | service | — | With verification on: the address the EHR calls, such as `https://cds.example.org`. The token's `aud` must be this plus the service path |
| `CKD_CDS_TRUSTED_ISSUERS_0_ISSUER`, `CKD_CDS_TRUSTED_ISSUERS_0_JWKS_URI` | service | — | With verification on: an EHR's `iss` and where it publishes its keys (https). Add `_1_`, `_2_` for more |
| `VITE_CLIENT_ID` | app | `smart-ckd-monitor` | SMART client ID registered with the EHR |

With `CKD_CDS_VERIFY_JWT=true`, every POST to `/cds-services/*` needs a bearer JWT from a configured EHR (CDS Hooks 2.0): signed with RS256/384/512 or ES256/384 against the keys in that EHR's configured JWKS (cached, never taken from the token's `jku`), `aud` equal to the URL of the endpoint called, unexpired, with `iat` and a `jti` that was not used before. Anything else gets `401` with the reason; discovery and CORS preflight stay open. The service refuses to start with verification on and no issuer or base URL.

## How a result is explained

The CDS card and the app list how each result was reached: the Observations used (id, LOINC code, value as reported), the category bounds, how many days each marker has lasted against the 90 CKD needs, the heat map cell, and the referral rule if it applies. Lower bounds such as "> 60", MDRD codes and mg/mmol conversions are flagged. The lines are fixed rules, not generated text, and `shared/kdigo-stages.json` holds the same expected lines for the service and the app.

## Deploy a demo

The service runs on Azure Container Apps (scaled to zero when idle, one replica at most) and the app on GitHub Pages. It is a demo for synthetic data: the endpoint is public and JWT verification stays off.

1. Once: in the repository settings, set *Pages → Source* to *GitHub Actions*.
2. Run the *Publish demo* workflow (Actions tab), then make the package `smart-ckd-monitor-cds` public in its package settings.
3. In Azure, create a budget with an email alert. Then, with the [Azure CLI](https://learn.microsoft.com/cli/azure/install-azure-cli):

```powershell
az login
.deployazure.ps1
```

4. Add the printed discovery URL in the [CDS Hooks sandbox](https://sandbox.cds-hooks.org). The first call after an idle period is slow while the container starts.

To remove it all: `az group delete --name ckd-demo`.

The same service also runs on AWS Lambda; the steps are in [docs/DEPLOY-AWS.md](docs/DEPLOY-AWS.md).

## Tests

```bash
cd cds-service && ./mvnw verify   # domain rules, FHIR parsing, renal dosing, cards, HTTP endpoints
cd app && npm test                # domain rules, FHIR parsing
```

The KDIGO boundaries and the heat map are test data in [`shared/kdigo-stages.json`](shared/kdigo-stages.json), and both test suites run against it, so the Java and TypeScript rules cannot drift apart. CI runs both suites, builds the app, and runs the Docker Compose setup end to end: it seeds HAPI FHIR and checks the card the containerised service returns for a seeded patient.

## Limits

- **Not for real patient data yet.** JWT verification exists but is off by default, the `jti` replay check is in memory (one instance), and nothing has been through a security review or a real EHR.
- eGFR counts with LOINC 98979-8, 62238-1 or 33914-3 in UCUM `mL/min/{1.73_m2}`; UACR with LOINC 9318-7 or 14959-1 in `mg/g` or `mg/mmol`. mg/mmol is converted at 10 mg/g per mg/mmol, not the exact 8.84, so that KDIGO's 3 and 30 mg/mmol boundaries stay the 30 and 300 mg/g ones; the card then shows the converted mg/g. Other units (`mL/min`) are skipped rather than guessed.
- The medication check recognises RxNorm ingredient and ATC codes (metformin, ibuprofen, naproxen, diclofenac, ketorolac, celecoxib) and falls back to the order text. Real orders often carry RxNorm clinical-drug codes (SCD/SBD), which are not mapped yet, so those are matched by their text. Topical and ophthalmic NSAIDs are skipped by route or wording.
- The service sees only the newest 50 results of each test in the prefetch; the app reads all of them. If the EHR reports more (a `next` link), the card says the history was cut short instead of calling a marker unconfirmed.
- Clinical decision support for demonstration. It does not replace clinical judgement.

## License

[MIT](LICENSE) © Yasser Ibourk
