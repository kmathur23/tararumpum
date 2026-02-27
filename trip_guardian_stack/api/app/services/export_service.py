from __future__ import annotations

import io
import json

from reportlab.lib.pagesizes import A4
from reportlab.lib.units import cm
from reportlab.pdfgen import canvas

from app.models.trip import Trip
from app.schemas.itinerary import ItineraryPlan


class ExportService:
    def build_json_export(self, trip: Trip, plan: ItineraryPlan) -> bytes:
        payload = {
            "trip": {
                "trip_id": trip.id,
                "origin": trip.origin,
                "destination": trip.destination,
                "start_date": trip.start_date.isoformat(),
                "end_date": trip.end_date.isoformat(),
                "travel_mode": trip.travel_mode,
                "preferences": trip.preferences,
                "constraints": trip.constraints,
                "intermediate_cities": trip.intermediate_cities,
            },
            "itinerary": plan.model_dump(mode="json"),
        }
        return json.dumps(payload, ensure_ascii=True, indent=2).encode("utf-8")

    def build_pdf_export(self, trip: Trip, plan: ItineraryPlan) -> bytes:
        buffer = io.BytesIO()
        pdf = canvas.Canvas(buffer, pagesize=A4)
        width, height = A4

        y = height - 2 * cm
        pdf.setFont("Helvetica-Bold", 14)
        pdf.drawString(2 * cm, y, f"Trip Guardian Itinerary: {trip.origin} -> {trip.destination}")

        y -= 0.8 * cm
        pdf.setFont("Helvetica", 10)
        pdf.drawString(
            2 * cm,
            y,
            f"Dates: {trip.start_date.isoformat()} to {trip.end_date.isoformat()} | Mode: {trip.travel_mode}",
        )

        y -= 1 * cm
        for day in plan.day_plans:
            if y < 3 * cm:
                pdf.showPage()
                y = height - 2 * cm

            pdf.setFont("Helvetica-Bold", 11)
            pdf.drawString(2 * cm, y, f"Day {day.day_index} - {day.city} ({day.date.isoformat()})")
            y -= 0.6 * cm

            pdf.setFont("Helvetica", 9)
            pdf.drawString(2 * cm, y, day.summary[:120])
            y -= 0.5 * cm

            for stop in day.stops[:7]:
                line = f"{stop.start_time}-{stop.end_time} | {stop.name} ({stop.category})"
                pdf.drawString(2.3 * cm, y, line[:110])
                y -= 0.45 * cm
                if y < 2.5 * cm:
                    pdf.showPage()
                    y = height - 2 * cm

            y -= 0.2 * cm

        pdf.showPage()
        pdf.save()
        return buffer.getvalue()
