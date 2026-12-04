import { CartesianGrid, Line, LineChart, ReferenceArea, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { formatEgfr, stageOf, type EgfrReading, type Stage } from "../ckd";

/** KDIGO GFR categories as bands behind the line, so each reading shows its stage. */
const BANDS: ReadonlyArray<{ stage: Stage; from: number; to: number | null }> = [
  { stage: "G1", from: 90, to: null },
  { stage: "G2", from: 60, to: 90 },
  { stage: "G3a", from: 45, to: 60 },
  { stage: "G3b", from: 30, to: 45 },
  { stage: "G4", from: 15, to: 30 },
  { stage: "G5", from: 0, to: 15 },
];

const formatDate = (time: number) => new Date(time).toISOString().slice(0, 10);

/** eGFR over time, oldest first; the table below the chart gives the same values as text. */
export function EgfrChart({ readings }: { readings: EgfrReading[] }) {
  const data = readings.map((reading) => ({ time: Date.parse(reading.date), value: reading.value }));
  const top = Math.max(120, Math.ceil(Math.max(...readings.map((r) => r.value)) / 10) * 10);
  return (
    <section className="trend">
      <h2>eGFR trend</h2>
      <p className="unit">mL/min/1.73 m², shaded by KDIGO GFR category</p>
      <div className="chart">
        <ResponsiveContainer width="100%" height={300}>
          {/* Recharts makes the chart focusable: arrow keys step through the readings and show each in the tooltip */}
          <LineChart
            data={data}
            margin={{ top: 8, right: 40, bottom: 8, left: 0 }}
            title="eGFR trend chart. Arrow keys step through the readings; the results table below lists them all."
          >
            {BANDS.map(({ stage, from, to }) => (
              <ReferenceArea
                key={stage}
                y1={from}
                y2={to ?? top}
                className={`band band-${stage.toLowerCase()}`}
                fillOpacity={1}
                ifOverflow="hidden"
                label={{ value: stage, position: "right", className: "band-label" }}
              />
            ))}
            <CartesianGrid vertical={false} strokeDasharray="2 4" />
            <XAxis dataKey="time" type="number" scale="time" domain={["dataMin", "dataMax"]} tickFormatter={formatDate} />
            <YAxis domain={[0, top]} ticks={[0, 15, 30, 45, 60, 90, top]} width={40} />
            <Tooltip labelFormatter={(time) => formatDate(Number(time))} formatter={(value) => [formatEgfr(Number(value)), "eGFR"]} />
            <Line type="linear" dataKey="value" strokeWidth={2} dot={{ r: 2.5 }} isAnimationActive={false} />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <details>
        <summary>All results ({readings.length})</summary>
        <table>
          <thead>
            <tr>
              <th scope="col">Date</th>
              <th scope="col" className="number">eGFR</th>
              <th scope="col">Stage</th>
            </tr>
          </thead>
          <tbody>
            {[...readings].reverse().map((reading, index) => (
              <tr key={`${reading.date}-${index}`}>
                <td>{reading.date}</td>
                <td className="number">{formatEgfr(reading.value)}</td>
                <td>{stageOf(reading.value)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </section>
  );
}
