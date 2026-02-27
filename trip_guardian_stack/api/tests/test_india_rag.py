import datetime as dt
import json

from app.schemas.itinerary import Coord, DayPlan, DayStop, EssentialItem, LegEssentials, Poi
from app.schemas.trip import Constraints, Preferences, TripCreateRequest
from app.services.rag.grounding_service import IndiaGroundingService
from app.services.rag.india_rag import IndiaKnowledgeIndex
from app.services.rag.utils import stop_key


def _write_corpus(path):
    rows = [
        {
            "id": "mysuru-food-1",
            "city": "Mysuru",
            "region": "Karnataka",
            "tags": ["food", "culture"],
            "fact": "Mysuru food clusters are strong around heritage circuits.",
            "source": "test",
        },
        {
            "id": "leh-safety-1",
            "city": "Leh",
            "region": "Ladakh",
            "tags": ["safety"],
            "fact": "Leh routes need altitude acclimatization buffers.",
            "source": "test",
        },
    ]
    with path.open("w", encoding="utf-8") as handle:
        for row in rows:
            handle.write(json.dumps(row) + "\n")


def test_india_knowledge_index_boosts_route_city(tmp_path):
    corpus = tmp_path / "india.jsonl"
    _write_corpus(corpus)
    index = IndiaKnowledgeIndex(corpus)

    hits = index.search(
        query="food heritage",
        top_k=2,
        route_cities=["Mysuru", "Bengaluru"],
        interests=["food"],
    )

    assert hits
    assert hits[0].city == "Mysuru"


def test_grounding_service_produces_stop_facts(tmp_path):
    corpus = tmp_path / "india.jsonl"
    _write_corpus(corpus)
    index = IndiaKnowledgeIndex(corpus)
    grounding = IndiaGroundingService(index=index, enabled=True, route_top_k=3, stop_top_k=2, max_stop_facts=2)

    request = TripCreateRequest(
        user_email="user@example.com",
        user_name="User",
        origin="Bengaluru",
        destination="Mysuru",
        start_date=dt.date(2026, 2, 20),
        end_date=dt.date(2026, 2, 21),
        travel_mode="car",
        preferences=Preferences(interests=["food", "culture"]),
        constraints=Constraints(max_walking_km_per_day=8, day_start_time="08:00", day_end_time="20:00"),
    )
    day_plans = [
        DayPlan(
            day_index=1,
            date=dt.date(2026, 2, 20),
            city="Mysuru",
            summary="City day",
            stops=[
                DayStop(
                    order=1,
                    name="Mysuru Food Spot",
                    city="Mysuru",
                    category="food",
                    start_time="09:00",
                    end_time="10:30",
                    note="",
                    provider_id="p1",
                )
            ],
            travel_legs=[],
        )
    ]
    pois_by_city = {
        "Mysuru": [
            Poi(
                provider_id="p1",
                name="Mysuru Food Spot",
                category="food",
                city="Mysuru",
                coord=Coord(lat=12.3, lng=76.6),
                score=4.1,
                metadata={},
            )
        ]
    }
    essentials = [
        LegEssentials(
            leg_index=0,
            from_city="Bengaluru",
            to_city="Mysuru",
            items=[
                EssentialItem(
                    category="hospital",
                    name="City Hospital",
                    city="Mysuru",
                    distance_from_route_km=2.0,
                    coord=Coord(lat=12.31, lng=76.61),
                    phone="+91-80-12345678",
                    metadata={},
                )
            ],
        )
    ]

    pack = grounding.build_grounding(request, day_plans, pois_by_city, essentials)

    key = stop_key(1, "Mysuru Food Spot")
    assert pack.route_facts
    assert key in pack.stop_facts
    assert pack.stop_facts[key][0].fact_id.startswith("S")
