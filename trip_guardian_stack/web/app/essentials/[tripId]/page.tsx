"use client";

import { useEffect, useState } from "react";
import { getEssentials } from "../../../lib/api";
import { LegEssentials } from "../../../lib/types";

interface Props {
  params: { tripId: string };
}

export default function EssentialsPage({ params }: Props) {
  const [data, setData] = useState<LegEssentials[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (params.tripId === "demo") {
      setLoading(false);
      return;
    }
    const run = async () => {
      setLoading(true);
      try {
        const rows = await getEssentials(params.tripId);
        setData(rows);
      } catch (e) {
        setError(e instanceof Error ? e.message : "Failed to load essentials");
      } finally {
        setLoading(false);
      }
    };
    void run();
  }, [params.tripId]);

  if (params.tripId === "demo") {
    return (
      <div className="card">
        <h1>Essentials Along Route</h1>
        <p className="muted">Create a trip first to fetch hospitals, repair shops, restaurants, and hotels.</p>
      </div>
    );
  }

  if (loading) return <div className="card">Loading essentials...</div>;
  if (error) return <div className="card alert warn">{error}</div>;

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <div className="card">
        <h1>Essentials Along Route</h1>
        <p className="muted">Configurable detour distance from each route leg.</p>
      </div>
      {data.map((leg) => (
        <div className="card" key={leg.leg_index}>
          <h2>
            Leg {leg.leg_index + 1}: {leg.from_city} -> {leg.to_city}
          </h2>
          <div className="grid">
            {leg.items.map((item, idx) => (
              <div key={`${item.name}-${idx}`} className="card" style={{ padding: 10 }}>
                <strong>{item.name}</strong>
                <div className="muted">{item.category} | {item.distance_from_route_km} km detour</div>
                <div className="muted">{item.city}</div>
                {item.phone && <div className="muted">Phone: {item.phone}</div>}
                {Array.isArray(item.metadata?.recommended_dishes) && (
                  <div className="muted">Dishes: {(item.metadata.recommended_dishes as string[]).join(", ")}</div>
                )}
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}
