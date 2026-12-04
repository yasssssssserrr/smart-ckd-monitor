// Loads synthetic CKD patients into the local FHIR server. Idempotent: every resource has a fixed id and is PUT.
// Dates count back from today, so the results stay recent.

const BASE = process.env.FHIR_BASE ?? "http://localhost:8080/fhir";
const DAY = 86_400_000;
const WAIT_SECONDS = 300;

const daysAgo = (days) => new Date(Date.now() - days * DAY).toISOString().slice(0, 10);

// [days ago, value]; eGFR in mL/min/1.73 m², UACR in mg/g. All synthetic.
const PATIENTS = [
  {
    id: "ckd-g3b-a2", given: "Ada", family: "Synthetic-Keller", gender: "female", birthDate: "1951-03-14",
    note: "chronic G3b A2: very high risk",
    egfr: [[540, 58], [360, 52], [180, 47], [30, 41]], uacr: [[360, 70], [30, 150]],
  },
  {
    id: "ckd-g4-a3", given: "Bruno", family: "Synthetic-Hahn", gender: "male", birthDate: "1946-10-19",
    note: "chronic G4 A3: very high risk, nephrology referral",
    egfr: [[720, 38], [400, 31], [200, 26], [20, 22]], uacr: [[400, 420], [20, 610]],
  },
  {
    id: "ckd-g3a-no-uacr", given: "Clara", family: "Synthetic-Weber", gender: "female", birthDate: "1958-07-02",
    note: "chronic G3a, albuminuria never measured: the card proposes a UACR",
    egfr: [[400, 63], [250, 56], [60, 51]], uacr: [],
  },
  {
    id: "ckd-new-reduced", given: "David", family: "Synthetic-Braun", gender: "male", birthDate: "1964-12-24",
    note: "first reduced eGFR: repeat to confirm",
    egfr: [[600, 88], [300, 84], [14, 54]], uacr: [],
  },
  {
    id: "ckd-g2-a2", given: "Eva", family: "Synthetic-Lang", gender: "female", birthDate: "1972-05-30",
    note: "albuminuria only, eGFR not reduced: G2 A2, moderate risk",
    egfr: [[300, 82], [40, 78]], uacr: [[200, 45], [40, 120]],
  },
  {
    id: "ckd-normal", given: "Felix", family: "Synthetic-Roth", gender: "male", birthDate: "1980-01-09",
    note: "no CKD marker: no card",
    egfr: [[500, 98], [60, 95]], uacr: [[60, 8]],
  },
];

const TESTS = {
  egfr: {
    coding: { system: "http://loinc.org", code: "98979-8", display: "Glomerular filtration rate/1.73 sq M.predicted [Volume Rate/Area] in Serum, Plasma or Blood by Creatinine-based formula (CKD-EPI 2021)" },
    unit: "mL/min/1.73m2", ucum: "mL/min/{1.73_m2}",
  },
  uacr: {
    coding: { system: "http://loinc.org", code: "9318-7", display: "Albumin/Creatinine [Mass Ratio] in Urine" },
    unit: "mg/g", ucum: "mg/g",
  },
};

function put(resource) {
  return { resource, request: { method: "PUT", url: `${resource.resourceType}/${resource.id}` } };
}

function observation(patient, test, index, [days, value]) {
  const { coding, unit, ucum } = TESTS[test];
  return put({
    resourceType: "Observation",
    id: `${patient.id}-${test}-${index}`,
    status: "final",
    category: [{ coding: [{ system: "http://terminology.hl7.org/CodeSystem/observation-category", code: "laboratory" }] }],
    code: { coding: [coding], text: coding.display },
    subject: { reference: `Patient/${patient.id}` },
    effectiveDateTime: daysAgo(days),
    valueQuantity: { value, unit, system: "http://unitsofmeasure.org", code: ucum },
  });
}

function transaction() {
  const entry = PATIENTS.flatMap((patient) => [
    put({
      resourceType: "Patient",
      id: patient.id,
      name: [{ use: "official", given: [patient.given], family: patient.family }],
      gender: patient.gender,
      birthDate: patient.birthDate,
    }),
    ...patient.egfr.map((reading, index) => observation(patient, "egfr", index, reading)),
    ...patient.uacr.map((reading, index) => observation(patient, "uacr", index, reading)),
  ]);
  return { resourceType: "Bundle", type: "transaction", entry };
}

async function waitForServer() {
  for (let second = 0; second < WAIT_SECONDS; second += 5) {
    try {
      if ((await fetch(`${BASE}/metadata`)).ok) {
        return;
      }
    } catch {
      // not up yet
    }
    await new Promise((resolve) => setTimeout(resolve, 5000));
  }
  throw new Error(`${BASE} did not answer within ${WAIT_SECONDS} s`);
}

await waitForServer();
const response = await fetch(BASE, {
  method: "POST",
  headers: { "Content-Type": "application/fhir+json" },
  body: JSON.stringify(transaction()),
});
if (!response.ok) {
  throw new Error(`Seeding failed: ${response.status} ${await response.text()}`);
}
for (const patient of PATIENTS) {
  console.log(`Patient/${patient.id}: ${patient.note}`);
}
