import {
  CartesianGrid,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { formatEgfr, type EgfrReading } from "../ckd";

/** KDIGO thresholds drawn on the chart: reduced (60), G4 (30) and G5 (15). */
const THRESHOLDS = [60, 30, 15];

const formatDate = (time: number) => new Date(time).toISOString().slice(0, 10);

/** eGFR over time, oldest first; the table below the chart gives the same values as text. */
export function EgfrChart({ readings }: { readings: EgfrReading[] }) {
  const data = readings.map((reading) => ({ time: Date.parse(reading.date), value: reading.value }));
  return (
    <section className="trend">
      <h2>eGFR trend (mL/min/1.73 m²)</h2>
      <div className="chart" aria-hidden="true">
        <ResponsiveContainer width="100%" height={280}>
          <LineChart data={data} margin={{ top: 8, right: 24, bottom: 8, left: 0 }}>
            <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
            <XAxis dataKey="time" type="number" scale="time" domain={["dataMin", "dataMax"]} tickFormatter={formatDate} />
            <YAxis domain={[0, (max: number) => Math.max(120, Math.ceil(max / 10) * 10)]} />
            {THRESHOLDS.map((y) => (
              <ReferenceLine key={y} y={y} stroke="#94a3b8" strokeDasharray="4 4" label={{ value: String(y), position: "right" }} />
            ))}
            <Tooltip labelFormatter={(time) => formatDate(Number(time))} formatter={(value) => [formatEgfr(Number(value)), "eGFR"]} />
            <Line type="monotone" dataKey="value" stroke="#0f6cbd" strokeWidth={2} dot={{ r: 3 }} isAnimationActive={false} />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <details>
        <summary>All results ({readings.length})</summary>
        <table>
          <thead>
            <tr>
              <th scope="col">Date</th>
              <th scope="col">eGFR</th>
            </tr>
          </thead>
          <tbody>
            {[...readings].reverse().map((reading, index) => (
              <tr key={`${reading.date}-${index}`}>
                <td>{reading.date}</td>
                <td>{formatEgfr(reading.value)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </section>
  );
}
