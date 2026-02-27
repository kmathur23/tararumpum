"use client";

import { useState } from "react";
import { monitorTrip, replanTrip } from "../../../lib/api";
import { GuardianEvent, ReplanResponse } from "../../../lib/types";

interface Props {
  params: { tripId: string };
}

export default function GuardianPage({ params }: Props) {
  const [delay, setDelay] = useState(45);
  const [reason, setReason] = useState("Traffic delay");
  const [weatherRisk, setWeatherRisk] = useState("medium");
  const [closedPoiIds, setClosedPoiIds] = useState("");
  const [loading, setLoading] = useState(false);
  const [monitorLoading, setMonitorLoading] = useState(false);
  const [error, setError] = useState("");
  const [result, setResult] = useState<ReplanResponse | null>(null);
  const [monitor, setMonitor] = useState<GuardianEvent | null>(null);

  const runMonitor = async () => {
    setMonitorLoading(true);
    setError("");
    try {
      const data = await monitorTrip(params.tripId);
      setMonitor(data);
      if (data.should_replan) {
        setDelay(Math.max(delay, data.observed_eta_drift_minutes || 20));
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to monitor trip");
    } finally {
      setMonitorLoading(false);
    }
  };

  const runReplan = async () => {
    setLoading(true);
    setError("");
    try {
      const closed = closedPoiIds
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean);
      const data = await replanTrip(params.tripId, delay, reason, {
        eta_drift_minutes: delay,
        weather_risk_level: weatherRisk,
        closed_poi_ids: closed,
      });
      setResult(data);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to replan");
    } finally {
      setLoading(false);
    }
  };

  if (params.tripId === "demo") {
    return (
      <div className="card">
        <h1>Trip Guardian</h1>
        <p className="muted">Create a live trip first to run delay-based replanning.</p>
      </div>
    );
  }

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div className="card">
        <h1>Trip Guardian</h1>
        <p className="muted">Simulate being late and generate a new itinerary version with explanation + confidence.</p>
        <div className="grid" style={{ marginTop: 10 }}>
          <div>
            <label>Delay (minutes)</label>
            <input type="number" value={delay} onChange={(e) => setDelay(Number(e.target.value || 0))} />
          </div>
          <div>
            <label>Reason</label>
            <input value={reason} onChange={(e) => setReason(e.target.value)} />
          </div>
          <div>
            <label>Weather Risk</label>
            <select value={weatherRisk} onChange={(e) => setWeatherRisk(e.target.value)}>
              <option value="low">Low</option>
              <option value="medium">Medium</option>
              <option value="high">High</option>
              <option value="severe">Severe</option>
            </select>
          </div>
          <div>
            <label>Closed POI IDs (comma-separated)</label>
            <input value={closedPoiIds} onChange={(e) => setClosedPoiIds(e.target.value)} />
          </div>
        </div>
        <div className="row" style={{ marginTop: 10 }}>
          <button className="secondary" onClick={runMonitor} disabled={monitorLoading}>
            {monitorLoading ? "Checking..." : "Check Live Status"}
          </button>
          <button onClick={runReplan} disabled={loading}>{loading ? "Replanning..." : "Replan Trip"}</button>
        </div>
        {error && <p className="alert warn" style={{ marginTop: 10 }}>{error}</p>}
      </div>

      {monitor && (
        <div className="card">
          <h2>Monitoring Event</h2>
          <p className="muted">{monitor.explanation}</p>
          <p>
            Drift: {monitor.observed_eta_drift_minutes} min | Weather: {monitor.weather_risk_level ?? "n/a"} | Closures:{" "}
            {monitor.closed_poi_count}
          </p>
          <p className={monitor.should_replan ? "alert warn" : "alert ok"}>
            {monitor.should_replan ? "Replan recommended" : "Current plan still feasible"}
          </p>
        </div>
      )}

      {result && (
        <div className="card">
          <h2>
            Version {result.old_version} -> {result.new_version}
          </h2>
          <p className="muted">Confidence: {(result.confidence * 100).toFixed(0)}%</p>
          <p>{result.explanation}</p>
          <div className="alert ok" style={{ marginBottom: 10 }}>
            <div>
              <strong>Plan diff:</strong> shifted {result.diff.shifted_stop_count} stops, dropped {result.diff.dropped_stop_count}
            </div>
            {result.diff.dropped_stops.length > 0 && (
              <div className="muted">Dropped: {result.diff.dropped_stops.join("; ")}</div>
            )}
          </div>
          {result.monitor_event && (
            <div className="alert ok" style={{ marginBottom: 10 }}>
              <strong>Monitor event:</strong> {result.monitor_event.explanation}
            </div>
          )}
          {result.why_changed.length > 0 && (
            <div style={{ marginBottom: 10 }}>
              <strong>Why changed</strong>
              <ul>
                {result.why_changed.map((item, idx) => (
                  <li key={`why-${idx}`}>{item}</li>
                ))}
              </ul>
            </div>
          )}
          {result.plan.day_plans.slice(0, 3).map((day) => (
            <div className="timelineItem" key={day.day_index}>
              <strong>Day {day.day_index} ({day.city})</strong>
              <div className="muted">{day.stops.length} stops after replan.</div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
