"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { getTrip } from "../../../lib/api";
import { TripReadResponse } from "../../../lib/types";

interface Props {
  params: { tripId: string };
}

export default function ItineraryPage({ params }: Props) {
  const { tripId } = params;
  const [trip, setTrip] = useState<TripReadResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    if (tripId === "demo") {
      setLoading(false);
      return;
    }
    const run = async () => {
      setLoading(true);
      try {
        const data = await getTrip(tripId);
        setTrip(data);
      } catch (e) {
        setError(e instanceof Error ? e.message : "Failed to load itinerary");
      } finally {
        setLoading(false);
      }
    };
    void run();
  }, [tripId]);

  if (tripId === "demo") {
    return (
      <div className="card">
        <h1>View Itinerary</h1>
        <p className="muted">Create a trip first to open a live itinerary.</p>
      </div>
    );
  }

  if (loading) {
    return <div className="card">Loading itinerary...</div>;
  }

  if (error || !trip) {
    return <div className="card alert warn">{error || "Trip not found"}</div>;
  }

  const plan = trip.plan;

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div className="card">
        <h1>
          {trip.origin} -> {trip.destination}
        </h1>
        <p className="muted">
          Requested days: {plan.days_requested} | Recommended days: {plan.days_recommended} | Version {plan.version_number}
        </p>
        <p>{plan.narration}</p>
        <div className="row" style={{ marginTop: 8, flexWrap: "wrap" }}>
          <Link href={`/essentials/${trip.trip_id}`}><button className="secondary">Essentials Along Route</button></Link>
          <Link href={`/guardian/${trip.trip_id}`}><button className="secondary">Trip Guardian</button></Link>
          <Link href={`/feedback/${trip.trip_id}`}><button className="secondary">Feedback / Tokens</button></Link>
          <Link href={`/export/${trip.trip_id}`}><button className="secondary">Export</button></Link>
        </div>
      </div>

      <div className="card">
        <h2>Explain Panel</h2>
        <p className="muted">Rationale for selected route, stops, and essentials.</p>
        {(plan.decision_log || []).slice(0, 20).map((item) => (
          <div key={item.decision_id} className="timelineItem">
            <div>
              <strong>{item.target_name}</strong> <span className="pill">{item.target_type}</span>
            </div>
            <div className="muted">{item.reason}</div>
            {item.matched_preferences.length > 0 && (
              <div className="muted">Matched: {item.matched_preferences.join(", ")}</div>
            )}
            {item.rejected_options.length > 0 && (
              <div className="muted">
                Rejected: {item.rejected_options.map((r) => `${r.option_name} (${r.reason})`).join("; ")}
              </div>
            )}
          </div>
        ))}
      </div>

      {plan.day_plans.map((day) => (
        <div className="card" key={day.day_index}>
          <h2>
            Day {day.day_index} - {day.city} <span className="pill">{day.date}</span>
          </h2>
          <p className="muted">{day.summary}</p>

          {day.travel_legs.map((leg, idx) => (
            <div key={`${day.day_index}-leg-${idx}`} className="alert ok" style={{ marginBottom: 10 }}>
              {leg.from_city} -> {leg.to_city} via {leg.mode} ({leg.distance_km} km, {leg.duration_min} min)
            </div>
          ))}

          {day.stops.map((stop) => (
            <div className="timelineItem" key={`${day.day_index}-${stop.order}-${stop.name}`}>
              <div className="timelineTime">
                {stop.start_time} - {stop.end_time}
              </div>
              <div>
                <strong>{stop.name}</strong> <span className="pill">{stop.category}</span>
              </div>
              {stop.note && <div className="muted">{stop.note}</div>}
            </div>
          ))}
        </div>
      ))}
    </div>
  );
}
