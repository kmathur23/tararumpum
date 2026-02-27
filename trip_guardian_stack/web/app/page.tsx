import Link from "next/link";

export default function HomePage() {
  return (
    <div className="card">
      <h1>Trip Guardian Itinerary Builder</h1>
      <p className="muted">
        Deterministic route planning with provider-backed POIs, along-route essentials, guardian replans,
        token rewards, and offline exports.
      </p>
      <div className="row" style={{ marginTop: 14 }}>
        <Link href="/create-trip">
          <button>Create Trip</button>
        </Link>
      </div>
    </div>
  );
}
