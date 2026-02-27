"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { ApiError, createTrip } from "../../lib/api";
import { IntermediateCity, TripCreateRequest } from "../../lib/types";

const defaultStart = new Date();
const defaultEnd = new Date();
defaultEnd.setDate(defaultEnd.getDate() + 4);

function toDateInput(d: Date) {
  return d.toISOString().split("T")[0];
}

type ConstraintHelp = {
  reasons: string[];
  suggested_relaxations: string[];
};

export default function CreateTripPage() {
  const router = useRouter();
  const [userName, setUserName] = useState("Traveler");
  const [userEmail, setUserEmail] = useState("traveler@example.com");
  const [origin, setOrigin] = useState("Bengaluru");
  const [destination, setDestination] = useState("Mysore");
  const [startDate, setStartDate] = useState(toDateInput(defaultStart));
  const [endDate, setEndDate] = useState(toDateInput(defaultEnd));
  const [travelMode, setTravelMode] = useState<TripCreateRequest["travel_mode"]>("car");
  const [interestsText, setInterestsText] = useState("culture,food,pilgrimage");
  const [pace, setPace] = useState("balanced");
  const [walkingTolerance, setWalkingTolerance] = useState(6);
  const [heatSensitivity, setHeatSensitivity] = useState(5);
  const [crowdTolerance, setCrowdTolerance] = useState(6);
  const [restPreference, setRestPreference] = useState(5);
  const [maxWalk, setMaxWalk] = useState(8);
  const [startTime, setStartTime] = useState("08:00");
  const [endTime, setEndTime] = useState("20:00");
  const [accessibilityRequired, setAccessibilityRequired] = useState(false);
  const [avoidTolls, setAvoidTolls] = useState(false);
  const [avoidHighways, setAvoidHighways] = useState(false);
  const [intermediate, setIntermediate] = useState<IntermediateCity[]>([]);
  const [newCity, setNewCity] = useState("Ramanagara");
  const [newStay, setNewStay] = useState(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [constraintHelp, setConstraintHelp] = useState<ConstraintHelp | null>(null);

  const interests = useMemo(
    () =>
      interestsText
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
    [interestsText]
  );

  const addIntermediate = () => {
    if (!newCity.trim()) return;
    setIntermediate((prev) => [...prev, { name: newCity.trim(), stay_days: newStay }]);
    setNewCity("");
    setNewStay(0);
  };

  const removeIntermediate = (idx: number) => {
    setIntermediate((prev) => prev.filter((_, i) => i !== idx));
  };

  const submit = async () => {
    setError("");
    setConstraintHelp(null);
    setLoading(true);
    try {
      const payload: TripCreateRequest = {
        user_name: userName,
        user_email: userEmail,
        origin,
        destination,
        start_date: startDate,
        end_date: endDate,
        travel_mode: travelMode,
        preferences: {
          interests,
          pace,
          energy_profile: {
            walking_tolerance: walkingTolerance,
            heat_sensitivity: heatSensitivity,
            crowd_tolerance: crowdTolerance,
            rest_preference: restPreference,
          },
        },
        constraints: {
          max_walking_km_per_day: maxWalk,
          day_start_time: startTime,
          day_end_time: endTime,
          accessibility_required: accessibilityRequired,
          avoid_tolls: avoidTolls,
          avoid_highways: avoidHighways,
        },
        intermediate_cities: intermediate,
      };
      const result = await createTrip(payload);
      localStorage.setItem("tg_user_id", result.user_id);
      router.push(`/itinerary/${result.trip_id}`);
    } catch (err) {
      if (err instanceof ApiError && err.status === 422) {
        const payload = (err.detail as { detail?: ConstraintHelp }).detail;
        setError("Trip constraints are infeasible for the selected route.");
        setConstraintHelp(
          payload || {
            reasons: [],
            suggested_relaxations: [],
          }
        );
      } else {
        setError(err instanceof Error ? err.message : "Failed to create trip");
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="card">
      <h1>Create Trip</h1>
      <p className="muted">Include route, dates, preferences, and feasibility constraints.</p>

      <div className="grid" style={{ marginTop: 12 }}>
        <div>
          <label>Name</label>
          <input value={userName} onChange={(e) => setUserName(e.target.value)} />
        </div>
        <div>
          <label>Email</label>
          <input value={userEmail} onChange={(e) => setUserEmail(e.target.value)} />
        </div>
        <div>
          <label>Origin</label>
          <input value={origin} onChange={(e) => setOrigin(e.target.value)} />
        </div>
        <div>
          <label>Destination</label>
          <input value={destination} onChange={(e) => setDestination(e.target.value)} />
        </div>
        <div>
          <label>Start Date</label>
          <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
        </div>
        <div>
          <label>End Date</label>
          <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} />
        </div>
        <div>
          <label>Travel Mode</label>
          <select value={travelMode} onChange={(e) => setTravelMode(e.target.value as TripCreateRequest["travel_mode"])}>
            <option value="car">Car</option>
            <option value="train">Train</option>
            <option value="flight">Flight</option>
            <option value="mixed">Mixed</option>
          </select>
        </div>
        <div>
          <label>Pace</label>
          <select value={pace} onChange={(e) => setPace(e.target.value)}>
            <option value="relaxed">Relaxed</option>
            <option value="balanced">Balanced</option>
            <option value="packed">Packed</option>
          </select>
        </div>
        <div>
          <label>Interests (comma-separated)</label>
          <input value={interestsText} onChange={(e) => setInterestsText(e.target.value)} />
        </div>
        <div>
          <label>Walking tolerance (1-10)</label>
          <input
            type="number"
            min={1}
            max={10}
            value={walkingTolerance}
            onChange={(e) => setWalkingTolerance(Number(e.target.value || 1))}
          />
        </div>
        <div>
          <label>Heat sensitivity (1-10)</label>
          <input
            type="number"
            min={1}
            max={10}
            value={heatSensitivity}
            onChange={(e) => setHeatSensitivity(Number(e.target.value || 1))}
          />
        </div>
        <div>
          <label>Crowd tolerance (1-10)</label>
          <input
            type="number"
            min={1}
            max={10}
            value={crowdTolerance}
            onChange={(e) => setCrowdTolerance(Number(e.target.value || 1))}
          />
        </div>
        <div>
          <label>Rest preference (1-10)</label>
          <input
            type="number"
            min={1}
            max={10}
            value={restPreference}
            onChange={(e) => setRestPreference(Number(e.target.value || 1))}
          />
        </div>
        <div>
          <label>Max Walking (km/day)</label>
          <input type="number" value={maxWalk} onChange={(e) => setMaxWalk(Number(e.target.value || 0))} />
        </div>
        <div>
          <label>Day Start</label>
          <input type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
        </div>
        <div>
          <label>Day End</label>
          <input type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
        </div>
      </div>

      <div className="grid" style={{ marginTop: 10 }}>
        <div className="row" style={{ alignItems: "center", gap: 8 }}>
          <input
            id="accessibility_required"
            type="checkbox"
            checked={accessibilityRequired}
            onChange={(e) => setAccessibilityRequired(e.target.checked)}
            style={{ width: 16, height: 16 }}
          />
          <label htmlFor="accessibility_required" style={{ marginBottom: 0 }}>
            Accessibility required
          </label>
        </div>
        <div className="row" style={{ alignItems: "center", gap: 8 }}>
          <input
            id="avoid_tolls"
            type="checkbox"
            checked={avoidTolls}
            onChange={(e) => setAvoidTolls(e.target.checked)}
            style={{ width: 16, height: 16 }}
          />
          <label htmlFor="avoid_tolls" style={{ marginBottom: 0 }}>
            Avoid toll roads
          </label>
        </div>
        <div className="row" style={{ alignItems: "center", gap: 8 }}>
          <input
            id="avoid_highways"
            type="checkbox"
            checked={avoidHighways}
            onChange={(e) => setAvoidHighways(e.target.checked)}
            style={{ width: 16, height: 16 }}
          />
          <label htmlFor="avoid_highways" style={{ marginBottom: 0 }}>
            Avoid highways
          </label>
        </div>
      </div>

      <div className="card" style={{ marginTop: 14 }}>
        <h2>Intermediate Cities</h2>
        <div className="row">
          <input placeholder="City" value={newCity} onChange={(e) => setNewCity(e.target.value)} />
          <input
            type="number"
            style={{ maxWidth: 120 }}
            placeholder="Stay days"
            value={newStay}
            onChange={(e) => setNewStay(Number(e.target.value || 0))}
          />
          <button type="button" onClick={addIntermediate} style={{ maxWidth: 130 }}>
            Add City
          </button>
        </div>
        <div style={{ marginTop: 10 }}>
          {intermediate.map((city, idx) => (
            <div key={`${city.name}-${idx}`} className="row" style={{ justifyContent: "space-between", marginBottom: 8 }}>
              <span>
                {city.name} <span className="pill">{city.stay_days} days</span>
              </span>
              <button className="secondary" style={{ maxWidth: 90 }} onClick={() => removeIntermediate(idx)}>
                Remove
              </button>
            </div>
          ))}
          {intermediate.length === 0 && <p className="muted">No intermediate city added.</p>}
        </div>
      </div>

      {error && (
        <p className="alert warn" style={{ marginTop: 12 }}>
          {error}
        </p>
      )}
      {constraintHelp && (
        <div className="alert warn" style={{ marginTop: 10 }}>
          <strong>Why infeasible</strong>
          <ul style={{ marginTop: 8, marginBottom: 8 }}>
            {constraintHelp.reasons.map((item, idx) => (
              <li key={`reason-${idx}`}>{item}</li>
            ))}
          </ul>
          <strong>Suggested relaxations</strong>
          <ul style={{ marginTop: 8, marginBottom: 0 }}>
            {constraintHelp.suggested_relaxations.map((item, idx) => (
              <li key={`relax-${idx}`}>{item}</li>
            ))}
          </ul>
        </div>
      )}

      <div className="row" style={{ marginTop: 14 }}>
        <button onClick={submit} disabled={loading}>
          {loading ? "Planning..." : "Generate Itinerary"}
        </button>
      </div>
    </div>
  );
}
