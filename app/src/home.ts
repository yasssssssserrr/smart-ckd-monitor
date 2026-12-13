// The public front page: synthetic patients, answered by the live CDS service.
import "./styles.css";

const SERVICE = "https://pv3rrcznjjvg442f5p36ldlniu0ikydu.lambda-url.eu-north-1.on.aws/cds-services/ckd-egfr";
const DAY = 86_400_000;

type Results = [daysAgo: number, value: number][];

// The same synthetic results as docker/seed/seed.mjs.
const PATIENTS: { label: string; egfr: Results; uacr: Results }[] = [
  { label: "Falling eGFR with albuminuria", egfr: [[540, 58], [360, 52], [180, 47], [30, 41]], uacr: [[360, 70], [30, 150]] },
  { label: "Advanced disease", egfr: [[720, 38], [400, 31], [200, 26], [20, 22]], uacr: [[400, 420], [20, 610]] },
  { label: "Albumin never measured", egfr: [[400, 63], [250, 56], [60, 51]], uacr: [] },
  { label: "First reduced result", egfr: [[600, 88], [300, 84], [14, 54]], uacr: [] },
];

function bundle(results: Results, loinc: string, unit: string, prefix: string) {
  return {
    resourceType: "Bundle",
    type: "searchset",
    entry: results.map(([daysAgo, value], index) => ({
      resource: {
        resourceType: "Observation",
        id: `${prefix}-${index + 1}`,
        status: "final",
        code: { coding: [{ system: "http://loinc.org", code: loinc }] },
        effectiveDateTime: new Date(Date.now() - daysAgo * DAY).toISOString().slice(0, 10),
        valueQuantity: { value, system: "http://unitsofmeasure.org", code: unit },
      },
    })),
  };
}

function element(tag: string, text: string, className = ""): HTMLElement {
  const node = document.createElement(tag);
  node.textContent = text;
  node.className = className;
  return node;
}

interface Card {
  summary: string;
  detail: string;
  indicator: string;
}

function show(card: Card | undefined) {
  const target = document.getElementById("card")!;
  if (!card) {
    target.replaceChildren(element("p", "No card: the service found no kidney disease marker."));
    return;
  }
  const [text, trace = ""] = card.detail.split("**How this was decided**");
  const list = document.createElement("ul");
  list.append(...trace.split("\n- ").slice(1).map((step) => element("li", step)));
  target.replaceChildren(
    element("h3", card.summary, `card-${card.indicator}`),
    element("p", text.trim()),
    element("h4", "How this was decided"),
    list,
  );
}

async function ask(patient: (typeof PATIENTS)[number]) {
  const target = document.getElementById("card")!;
  target.replaceChildren(element("p", "Asking the service…"));
  try {
    const response = await fetch(SERVICE, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        hook: "patient-view",
        hookInstance: crypto.randomUUID(),
        context: { userId: "Practitioner/demo", patientId: "demo" },
        prefetch: {
          egfr: bundle(patient.egfr, "98979-8", "mL/min/{1.73_m2}", "egfr"),
          uacr: bundle(patient.uacr, "9318-7", "mg/g", "uacr"),
        },
      }),
    });
    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }
    show(((await response.json()) as { cards: Card[] }).cards[0]);
  } catch (error) {
    target.replaceChildren(element("p", `The service did not answer: ${error instanceof Error ? error.message : error}`));
  }
}

document.getElementById("patients")!.append(
  ...PATIENTS.map((patient) => {
    const button = element("button", patient.label);
    button.addEventListener("click", () => void ask(patient));
    return button;
  }),
);

const launch = encodeURIComponent(new URL("launch.html", window.location.href).href);
(document.getElementById("launch") as HTMLAnchorElement).href =
  `https://launch.smarthealthit.org/?launch_type=provider-ehr&fhir_version=r4&launch_url=${launch}`;
