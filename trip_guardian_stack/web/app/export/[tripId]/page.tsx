import { exportUrl } from "../../../lib/api";

interface Props {
  params: { tripId: string };
}

export default function ExportPage({ params }: Props) {
  if (params.tripId === "demo") {
    return (
      <div className="card">
        <h1>Export</h1>
        <p className="muted">Create a live trip first to export PDF and JSON offline packs.</p>
      </div>
    );
  }

  const jsonHref = exportUrl(params.tripId, "json");
  const pdfHref = exportUrl(params.tripId, "pdf");

  return (
    <div className="card">
      <h1>Offline Pack Export</h1>
      <p className="muted">Download your itinerary as JSON or PDF.</p>
      <div className="row" style={{ marginTop: 12 }}>
        <a href={jsonHref} target="_blank" rel="noreferrer">
          <button>Download JSON</button>
        </a>
        <a href={pdfHref} target="_blank" rel="noreferrer">
          <button className="secondary">Download PDF</button>
        </a>
      </div>
    </div>
  );
}
