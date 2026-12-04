import {
  ALBUMINURIA,
  albuminuriaOf,
  formatValue,
  riskOf,
  STAGES,
  type Albuminuria,
  type Assessment,
  type Reading,
  type Stage,
} from "../ckd";

const GFR_RANGES: Record<Stage, string> = {
  G1: "90 or more",
  G2: "60–89",
  G3a: "45–59",
  G3b: "30–44",
  G4: "15–29",
  G5: "below 15",
};

const UACR_RANGES: Record<Albuminuria, string> = { A1: "below 30", A2: "30–300", A3: "above 300" };

/**
 * The KDIGO 2024 heat map, with this patient's cell outlined. Without a UACR the patient's row is marked instead,
 * since the column is unknown.
 */
export function RiskMatrix({ assessment, uacr }: { assessment: Assessment; uacr: Reading[] }) {
  const { stage, albuminuria } = assessment;
  const newestFirst = [...uacr].sort((a, b) => b.date.localeCompare(a.date));
  return (
    <section className="risk">
      <h2>KDIGO risk</h2>
      <p className="unit">
        Risk of CKD progression by GFR category (rows, mL/min/1.73 m²) and albuminuria category (columns, UACR mg/g).
        {albuminuria
          ? ` Outlined: this patient, ${stage} ${albuminuria}.`
          : ` Albuminuria not measured: the ${stage} row is marked until a UACR places the patient in a column.`}
      </p>
      <table className="heat-map">
        <thead>
          <tr>
            <td />
            {ALBUMINURIA.map((a) => (
              <th key={a} scope="col">
                {a}
                <span className="range">{UACR_RANGES[a]}</span>
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {STAGES.map((g) => (
            <tr key={g} className={!albuminuria && g === stage ? "current-row" : undefined}>
              <th scope="row">
                {g}
                <span className="range">{GFR_RANGES[g]}</span>
              </th>
              {ALBUMINURIA.map((a) => {
                const risk = riskOf(g, a);
                const current = g === stage && a === albuminuria;
                return (
                  <td key={a} className={`cell risk-${risk.replace(" ", "-")}${current ? " current" : ""}`}>
                    {risk}
                    {current && <span className="visually-hidden"> (this patient)</span>}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
      {newestFirst.length > 0 && (
        <details>
          <summary>UACR results ({newestFirst.length})</summary>
          <table>
            <thead>
              <tr>
                <th scope="col">Date</th>
                <th scope="col" className="number">UACR (mg/g)</th>
                <th scope="col">Category</th>
              </tr>
            </thead>
            <tbody>
              {newestFirst.map((reading, index) => (
                <tr key={`${reading.date}-${index}`}>
                  <td>{reading.date}</td>
                  <td className="number">{formatValue(reading.value)}</td>
                  <td>{albuminuriaOf(reading.value)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      )}
    </section>
  );
}
