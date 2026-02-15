import importlib
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

import requests

import utils.db as db
from utils.auth import register_user, verify_login
import utils.open_data as od
import utils.itinerary_engine as eng
import travel_app.services.inspiration as insp
import travel_app.services.gemma_planner as gp
from travel_app import config as app_config


class DummyResponse:
    def __init__(self, payload):
        self._payload = payload

    def raise_for_status(self):
        return None

    def json(self):
        return self._payload


class BaseDbTest(unittest.TestCase):
    def setUp(self):
        self.tmpdir = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmpdir.cleanup)
        db.DB_PATH = Path(self.tmpdir.name) / "test_users.db"
        db.get_conn()  # Ensure schema created.

    def create_user(self, email="t@example.com"):
        conn = db.get_conn()
        conn.execute(
            "INSERT INTO users(full_name, email, password_hash, salt, created_at) VALUES(?,?,?,?,?)",
            ("Test User", email, b"hash", b"salt", "2026-01-01T00:00:00"),
        )
        conn.commit()
        row = conn.execute("SELECT id FROM users WHERE email=?", (email,)).fetchone()
        return int(row["id"])


class AuthTests(BaseDbTest):
    def test_register_and_login(self):
        ok, _ = register_user("Kapil", "kapil@example.com", "strongpass1")
        self.assertTrue(ok)

        ok_login, _, user = verify_login("kapil@example.com", "strongpass1")
        self.assertTrue(ok_login)
        self.assertEqual(user["email"], "kapil@example.com")

    def test_short_password_rejected(self):
        ok, msg = register_user("Kapil", "kapil@example.com", "short")
        self.assertFalse(ok)
        self.assertIn("at least 8", msg.lower())

    def test_wrong_password(self):
        register_user("Kapil", "kapil@example.com", "strongpass1")
        ok, msg, user = verify_login("kapil@example.com", "badpass11")
        self.assertFalse(ok)
        self.assertIn("invalid password", msg.lower())
        self.assertIsNone(user)


class DbFeatureTests(BaseDbTest):
    def test_wallet_tokens(self):
        uid = self.create_user()
        self.assertEqual(db.get_wallet_tokens(uid), 0)
        self.assertEqual(db.add_tokens(uid, 5), 5)
        self.assertEqual(db.add_tokens(uid, -8), 0)

    def test_monthly_pro(self):
        uid = self.create_user()
        self.assertFalse(db.has_pro_for_month(uid, "2026-01"))
        db.activate_monthly_pro(uid, "2026-01")
        self.assertTrue(db.has_pro_for_month(uid, "2026-01"))
        self.assertFalse(db.has_pro_for_month(uid, "2026-02"))

    def test_feedback_and_listings_and_reviewers(self):
        uid = self.create_user()
        db.save_feedback(
            uid,
            "DEL-JAI-2026-01",
            "Sample Dhaba",
            "restaurant",
            4,
            {"safety": "Yes", "price": "Average", "recommend": "Yes"},
            6,
        )
        row = db.get_conn().execute("SELECT place_name, answers_json FROM feedback LIMIT 1").fetchone()
        self.assertEqual(row["place_name"], "Sample Dhaba")
        self.assertEqual(json.loads(row["answers_json"])["safety"], "Yes")

        db.save_business_listing("A", "Basic Shop", "repair_shop", "Jaipur", "123", True, "basic")
        db.save_business_listing("B", "Priority Shop", "repair_shop", "Jaipur", "456", True, "priority")
        listings = db.list_business_listings("jaipur", "repair_shop")
        self.assertEqual(listings[0]["business_name"], "Priority Shop")

        db.upsert_reviewer_profile(uid, "RoadPro", "bio", "roadpro@example.com", True)
        reviewers = db.list_public_reviewers()
        self.assertEqual(len(reviewers), 1)
        self.assertEqual(reviewers[0]["display_name"], "RoadPro")

    def test_search_history_last_three(self):
        uid = self.create_user()
        db.save_search_history(uid, "A", "B", "2026-01-01", 2)
        db.save_search_history(uid, "C", "D", "2026-01-02", 3)
        db.save_search_history(uid, "E", "F", "2026-01-03", 4)
        db.save_search_history(uid, "G", "H", "2026-01-04", 5)

        rows = db.list_recent_searches(uid, limit=3)
        self.assertEqual(len(rows), 3)
        self.assertEqual(rows[0]["source"], "G")
        self.assertEqual(rows[1]["source"], "E")
        self.assertEqual(rows[2]["source"], "C")


class OpenDataTests(unittest.TestCase):
    def setUp(self):
        od._core._OPEN_DATA_CACHE.clear()

    @patch("utils.open_data.requests.get")
    def test_geocode(self, mock_get):
        mock_get.return_value = DummyResponse([
            {"display_name": "Jaipur, Rajasthan, India", "lat": "26.9124", "lon": "75.7873"}
        ])
        out = od.geocode_place("Jaipur")
        self.assertAlmostEqual(out["lat"], 26.9124)

    @patch("utils.open_data.requests.get")
    def test_route(self, mock_get):
        mock_get.return_value = DummyResponse(
            {
                "routes": [
                    {
                        "distance": 285000,
                        "duration": 18000,
                        "geometry": {"coordinates": [[77.1, 28.6], [76.2, 27.4]]},
                    }
                ]
            }
        )
        out = od.route_between((28.6, 77.1), (27.4, 76.2))
        self.assertEqual(out["distance_km"], 285.0)
        self.assertEqual(out["polyline"][0], (28.6, 77.1))

    @patch("utils.open_data.requests.get")
    def test_route_with_waypoint_optimization(self, mock_get):
        mock_get.return_value = DummyResponse(
            {
                "trips": [
                    {
                        "distance": 620000,
                        "duration": 25200,
                        "geometry": {"coordinates": [[77.1, 28.6], [77.4, 27.1], [76.2, 26.0], [75.8, 26.9]]},
                    }
                ],
                "waypoints": [
                    {"waypoint_index": 0},
                    {"waypoint_index": 2},
                    {"waypoint_index": 1},
                    {"waypoint_index": 3},
                ],
            }
        )
        out = od.route_between(
            (28.6, 77.1),
            (26.9, 75.8),
            via_points=[(27.1, 77.4), (26.0, 76.2)],
            optimize_waypoints=True,
        )
        self.assertTrue(out["optimization_used"])
        self.assertEqual(out["waypoint_order"], [0, 2, 1, 3])

    @patch("utils.open_data.requests.post")
    def test_poi_queries(self, mock_post):
        mock_post.return_value = DummyResponse(
            {
                "elements": [
                    {"type": "node", "id": 1, "lat": 10.0, "lon": 20.0, "tags": {"name": "A"}},
                    {"type": "node", "id": 1, "lat": 10.0, "lon": 20.0, "tags": {"name": "A"}},
                ]
            }
        )
        out = od.query_pois_along_route([(10.0, 20.0), (11.0, 21.0)], '"amenity"="restaurant"', limit=10)
        self.assertEqual(len(out), 1)

    @patch("utils.open_data.requests.post")
    def test_poi_query_failover_to_next_endpoint(self, mock_post):
        calls = {"count": 0}

        def side_effect(*args, **kwargs):
            calls["count"] += 1
            if calls["count"] == 1:
                raise requests.HTTPError("504 Gateway Timeout")
            return DummyResponse({"elements": [{"type": "node", "id": 11, "lat": 10.0, "lon": 20.0, "tags": {"name": "B"}}]})

        mock_post.side_effect = side_effect
        out = od.query_city_pois(26.9, 75.8, selector='"tourism"="hotel"')
        self.assertEqual(len(out), 1)
        self.assertEqual(out[0]["id"], "node:11")

    @patch("utils.open_data.requests.post")
    def test_poi_query_returns_empty_when_all_endpoints_fail(self, mock_post):
        mock_post.side_effect = requests.HTTPError("504 Gateway Timeout")
        out = od.query_city_pois(26.9, 75.8, selector='"tourism"="hotel"')
        self.assertEqual(out, [])

    def test_local_only_requires_local_geocoder(self):
        with patch.object(od._core, "LOCAL_ONLY_MODE", True), patch.object(od._core, "NOMINATIM_URL", "https://nominatim.openstreetmap.org/search"):
            with self.assertRaises(RuntimeError):
                od.geocode_place("Jaipur")


class GemmaPlannerTests(unittest.TestCase):
    def setUp(self):
        gp._PLAN_CACHE.clear()
        gp._KV_CONTEXT_CACHE.clear()

    @patch.object(gp._OLLAMA_SESSION, "post")
    def test_generate_day_plan_reuses_kv_context(self, mock_post):
        mock_post.side_effect = [
            DummyResponse(
                {
                    "response": '{"day_plan":[{"day":1,"base_city":"Jaipur","morning":["M"],"afternoon":["A"],"evening":["E"],"notes":["N"]}]}',
                    "context": [11, 22, 33],
                }
            ),
            DummyResponse(
                {
                    "response": '{"day_plan":[{"day":1,"base_city":"Jaipur","morning":["M2"],"afternoon":["A2"],"evening":["E2"],"notes":["N2"]}]}',
                    "context": [11, 22, 33, 44],
                }
            ),
        ]

        payload = {"source": "Delhi", "interests": ["Food"]}
        with patch.object(gp, "ENABLE_KV_CONTEXT_CACHE", True), patch.object(gp, "ENABLE_LLM_RESPONSE_CACHE", False):
            first = gp.generate_day_plan_with_gemma(
                payload=payload,
                destination="Jaipur",
                days=1,
                pace="balanced",
                tourist_pois=[{"name": "Amber Fort"}],
                model_name="gemma3:1b",
                kv_cache_key="delhi-jaipur",
                temperature=0.2,
            )
            second = gp.generate_day_plan_with_gemma(
                payload=payload,
                destination="Jaipur",
                days=1,
                pace="balanced",
                tourist_pois=[{"name": "Amber Fort"}],
                model_name="gemma3:1b",
                kv_cache_key="delhi-jaipur",
                temperature=0.3,
            )

        self.assertEqual(first[0]["morning"][0], "M")
        self.assertEqual(second[0]["morning"][0], "M2")
        self.assertEqual(mock_post.call_count, 2)
        second_payload = mock_post.call_args_list[1].kwargs["json"]
        self.assertEqual(second_payload.get("context"), [11, 22, 33])

    @patch.object(gp._OLLAMA_SESSION, "post")
    def test_generate_day_plan_uses_response_cache(self, mock_post):
        mock_post.return_value = DummyResponse(
            {
                "response": '{"day_plan":[{"day":1,"base_city":"Jaipur","morning":["M"],"afternoon":["A"],"evening":["E"],"notes":["N"]}]}',
                "context": [1, 2, 3],
            }
        )
        payload = {"source": "Delhi", "interests": ["Food"]}
        with patch.object(gp, "ENABLE_LLM_RESPONSE_CACHE", True):
            first = gp.generate_day_plan_with_gemma(
                payload=payload,
                destination="Jaipur",
                days=1,
                pace="balanced",
                tourist_pois=[{"name": "Amber Fort"}],
                model_name="gemma3:1b",
            )
            second = gp.generate_day_plan_with_gemma(
                payload=payload,
                destination="Jaipur",
                days=1,
                pace="balanced",
                tourist_pois=[{"name": "Amber Fort"}],
                model_name="gemma3:1b",
            )

        self.assertEqual(first[0]["morning"][0], "M")
        self.assertEqual(second[0]["morning"][0], "M")
        self.assertEqual(mock_post.call_count, 1)

    @patch.object(gp._OLLAMA_SESSION, "post")
    def test_generate_day_plan_includes_runtime_knobs(self, mock_post):
        mock_post.return_value = DummyResponse(
            {
                "response": '{"day_plan":[{"day":1,"base_city":"Jaipur","morning":["M"],"afternoon":["A"],"evening":["E"],"notes":["N"]}]}',
            }
        )
        with (
            patch.object(gp, "OLLAMA_NUM_CTX", 2048),
            patch.object(gp, "OLLAMA_NUM_BATCH", 128),
            patch.object(gp, "OLLAMA_NUM_THREAD", 8),
            patch.object(gp, "OLLAMA_NUM_GPU", 1),
            patch.object(gp, "ENABLE_LLM_RESPONSE_CACHE", False),
        ):
            gp.generate_day_plan_with_gemma(
                payload={"source": "Delhi"},
                destination="Jaipur",
                days=1,
                pace="balanced",
                tourist_pois=[{"name": "Amber Fort"}],
                model_name="gemma3:1b",
            )

        options = mock_post.call_args.kwargs["json"]["options"]
        self.assertEqual(options["num_ctx"], 2048)
        self.assertEqual(options["num_batch"], 128)
        self.assertEqual(options["num_thread"], 8)
        self.assertEqual(options["num_gpu"], 1)


class ItineraryEngineTests(unittest.TestCase):
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary(self, mock_geocode, mock_route, mock_city_pois, mock_route_pois):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = [{"name": "Stop", "lat": 27.0, "lon": 76.0, "tags": {}}]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 3,
                "pace": "Balanced",
                "start_date": "2026-01-10",
            }
        )

        self.assertEqual(out["summary"]["route_overview"], "Delhi to Jaipur")
        self.assertEqual(out["summary"]["trip_month"], "2026-01")
        self.assertEqual(len(out["day_plan"]), 3)
        self.assertEqual(len(out["user_day_plan"]), 3)
        self.assertEqual(len(out["recommended_day_plan"]), out["summary"]["recommended_trip_days"])
        self.assertIn("travel_options", out)
        self.assertEqual(out["summary"]["transport_segments"], 1)
        self.assertGreaterEqual(len(out["travel_options"]["segments"][0]["options"]), 2)
        self.assertIn("request_elapsed_sec", out["summary"])
        self.assertIn("ai_planner_elapsed_sec", out["summary"])
        self.assertGreaterEqual(float(out["summary"]["request_elapsed_sec"]), 0.0)

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_survives_provider_failures(self, mock_geocode, mock_route, mock_city_pois, mock_route_pois):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.side_effect = RuntimeError("upstream 504")
        mock_route_pois.side_effect = RuntimeError("upstream 504")

        out = eng.generate_itinerary({"source": "Delhi", "destination": "Jaipur", "days": 2, "pace": "Balanced"})
        self.assertEqual(len(out["day_plan"]), 2)
        self.assertEqual(out["destination_recommendations"]["hotels"], [])
        self.assertGreaterEqual(len(out["service_warnings"]), 1)

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_avoids_unnamed_places(self, mock_geocode, mock_route, mock_city_pois, mock_route_pois):
        def geo(city):
            if city.lower() == "bengaluru":
                return {"name": "Bengaluru", "lat": 12.97, "lon": 77.59, "raw": {}}
            return {"name": "Mysuru", "lat": 12.29, "lon": 76.64, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 145.0, "duration_hr": 3.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Unnamed place", "lat": 12.29, "lon": 76.64, "tags": {}}]
        mock_route_pois.return_value = []

        out = eng.generate_itinerary({"source": "Bengaluru", "destination": "Mysuru", "days": 2, "pace": "Balanced"})
        collected = []
        for day in out["day_plan"]:
            collected.extend(day["morning"])
            collected.extend(day["afternoon"])
            collected.extend(day["evening"])

        self.assertTrue(all("unnamed place" not in item.lower() for item in collected))
        self.assertTrue(any("mysuru" in item.lower() for item in collected))

    @patch("travel_app.services.itinerary.generate_day_plan_with_gemma")
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_uses_gemma_when_enabled(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
        mock_gemma,
    ):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = []
        mock_gemma.return_value = [
            {
                "day": 1,
                "base_city": "Jaipur",
                "morning": ["Gemma morning activity"],
                "afternoon": ["Gemma afternoon activity"],
                "evening": ["Gemma evening activity"],
                "notes": ["Gemma note"],
            }
        ]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 1,
                "pace": "Balanced",
                "enable_local_llm": True,
            }
        )
        self.assertEqual(out["day_plan"][0]["morning"][0], "Gemma morning activity")
        self.assertEqual(out["summary"]["planner_model"], "llama3.2:1b")

    @patch("travel_app.services.itinerary.generate_day_plan_with_gemma")
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_can_use_12b_when_requested(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
        mock_gemma,
    ):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = []
        mock_gemma.return_value = [
            {"day": 1, "base_city": "Jaipur", "morning": ["M"], "afternoon": ["A"], "evening": ["E"], "notes": ["N"]}
        ]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 1,
                "pace": "Balanced",
                "enable_local_llm": True,
                "local_llm_model": "gemma3:12b",
            }
        )
        self.assertEqual(out["summary"]["planner_model"], "gemma3:12b")

    @patch("travel_app.services.itinerary.retrieve_india_context")
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_includes_rag_insights_when_enabled(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
        mock_rag,
    ):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = []
        mock_rag.return_value = [
            {"title": "Night driving safety", "content": "Avoid unknown stretches after 20:00", "source": "knowledge"},
            {"title": "Break cadence", "content": "Take short breaks every 2 hours", "source": "knowledge"},
        ]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 2,
                "pace": "Balanced",
                "enable_rag_enrichment": True,
            }
        )
        self.assertEqual(out["summary"]["rag_insights_count"], 2)
        self.assertEqual(len(out["local_knowledge"]), 2)
        self.assertTrue(any("India insight:" in note for note in out["day_plan"][0]["notes"]))

    @patch("travel_app.services.itinerary.generate_day_plan_with_gemma")
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_two_pass_quality_refine(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
        mock_gemma,
    ):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = []
        mock_gemma.side_effect = [
            [{"day": 1, "base_city": "Jaipur", "morning": ["Fast draft"], "afternoon": ["A"], "evening": ["E"], "notes": ["N"]}],
            [{"day": 1, "base_city": "Jaipur", "morning": ["Refined plan"], "afternoon": ["A2"], "evening": ["E2"], "notes": ["N2"]}],
        ]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 1,
                "pace": "Balanced",
                "enable_local_llm": True,
                "enable_quality_refine": True,
                "local_llm_model": "gemma3:12b",
            }
        )
        self.assertEqual(out["summary"]["planner_model"], "llama3.2:1b->gemma3:12b")
        self.assertEqual(out["day_plan"][0]["morning"][0], "Refined plan")
        self.assertEqual(mock_gemma.call_count, 2)

    @patch("travel_app.services.itinerary.generate_day_plan_with_gemma")
    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_falls_back_from_onnx_to_ollama(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
        mock_gemma,
    ):
        def geo(city):
            if city.lower() == "delhi":
                return {"name": "Delhi", "lat": 28.6, "lon": 77.2, "raw": {}}
            return {"name": "Jaipur", "lat": 26.9, "lon": 75.8, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 280.2, "duration_hr": 5.4, "polyline": [(1.0, 1.0), (2.0, 2.0)]}
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = []
        mock_gemma.side_effect = [
            RuntimeError("onnxruntime_genai is not installed."),
            [{"day": 1, "base_city": "Jaipur", "morning": ["Fallback success"], "afternoon": ["A"], "evening": ["E"], "notes": ["N"]}],
        ]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 1,
                "pace": "Balanced",
                "enable_local_llm": True,
                "local_llm_model": "gemma3:1b",
                "use_onnx_runtime": True,
            }
        )
        self.assertEqual(out["summary"]["planner_model"], "gemma3:1b")
        self.assertEqual(out["day_plan"][0]["morning"][0], "Fallback success")
        self.assertEqual(mock_gemma.call_count, 2)
        self.assertTrue(any("Retrying with Ollama backend" in msg for msg in out.get("service_warnings", [])))

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_response_cache_hit(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
    ):
        def geo(city):
            if city.lower() == "cachecitya":
                return {"name": "CacheCityA", "lat": 12.0, "lon": 77.0, "raw": {}}
            return {"name": "CacheCityB", "lat": 13.0, "lon": 78.0, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 220.0, "duration_hr": 4.8, "polyline": [(12.0, 77.0), (13.0, 78.0)]}
        mock_city_pois.return_value = [{"name": "City Point", "lat": 13.0, "lon": 78.0, "tags": {}}]
        mock_route_pois.return_value = [{"name": "Route Point", "lat": 12.5, "lon": 77.5, "tags": {}}]

        payload = {
            "source": "CacheCityA",
            "destination": "CacheCityB",
            "days": 2,
            "pace": "Balanced",
            "enable_response_cache": True,
        }

        first = eng.generate_itinerary(payload)
        second = eng.generate_itinerary(payload)

        self.assertFalse(first["summary"]["cache_hit"])
        self.assertTrue(second["summary"]["cache_hit"])
        self.assertEqual(mock_route.call_count, 1)

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_prefers_mid_route_services_and_food_dishes(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
    ):
        def geo(city):
            if city.lower() == "sourcecity":
                return {"name": "SourceCity", "lat": 12.0, "lon": 77.0, "raw": {}}
            return {"name": "DestCity", "lat": 13.0, "lon": 78.0, "raw": {}}

        mock_geocode.side_effect = geo
        mock_route.return_value = {"distance_km": 220.0, "duration_hr": 4.8, "polyline": [(12.0, 77.0), (12.5, 77.5), (13.0, 78.0)]}
        mock_city_pois.return_value = [{"name": "Main Spot", "lat": 13.0, "lon": 78.0, "tags": {}}]
        mock_route_pois.return_value = [
            {"name": "Near Source", "lat": 12.01, "lon": 77.01, "tags": {"cuisine": "south_indian"}},
            {"name": "Mid Route", "lat": 12.5, "lon": 77.5, "tags": {"cuisine": "south_indian"}},
            {"name": "Near Destination", "lat": 12.99, "lon": 77.99, "tags": {"cuisine": "south_indian"}},
        ]

        out = eng.generate_itinerary({"source": "SourceCity", "destination": "DestCity", "days": 2, "pace": "Balanced"})
        food_names = [row.get("name") for row in out["stops_between"]["food"]]
        self.assertIn("Mid Route", food_names)
        self.assertNotIn("Near Source", food_names)
        self.assertNotIn("Near Destination", food_names)

        food_tags = out["stops_between"]["food"][0].get("tags", {})
        self.assertIn("recommended_dishes", food_tags)
        self.assertGreaterEqual(len(food_tags["recommended_dishes"]), 1)

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_supports_via_cities_and_guidance(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
    ):
        city_map = {
            "delhi": {"name": "Delhi, India", "lat": 28.6, "lon": 77.2, "raw": {}},
            "agra": {"name": "Agra, India", "lat": 27.18, "lon": 78.0, "raw": {}},
            "bharatpur": {"name": "Bharatpur, India", "lat": 27.2, "lon": 77.49, "raw": {}},
            "jaipur": {"name": "Jaipur, India", "lat": 26.9, "lon": 75.8, "raw": {}},
        }

        def geo(city):
            return city_map.get(city.lower())

        mock_geocode.side_effect = geo
        mock_route.return_value = {
            "distance_km": 305.0,
            "duration_hr": 6.2,
            "polyline": [(28.6, 77.2), (27.2, 77.49), (27.18, 78.0), (26.9, 75.8)],
            "waypoint_order": [0, 2, 1, 3],
            "optimization_used": True,
        }
        mock_city_pois.return_value = [{"name": "Amber Fort", "lat": 26.9, "lon": 75.8, "tags": {}}]
        mock_route_pois.return_value = [{"name": "Route Stop", "lat": 27.2, "lon": 77.49, "tags": {}}]

        out = eng.generate_itinerary(
            {
                "source": "Delhi",
                "destination": "Jaipur",
                "days": 3,
                "pace": "Balanced",
                "via_cities": ["Agra", "Bharatpur"],
                "optimize_waypoints": True,
            }
        )

        self.assertEqual(out["summary"]["recommended_start_time"], "06:18")
        self.assertTrue(out["summary"]["optimized_via_order_applied"])
        self.assertGreaterEqual(len(out["summary"]["recommended_breaks"]), 2)
        self.assertEqual(out["summary"]["via_cities"], ["Bharatpur", "Agra"])
        self.assertEqual(len(out["map"]["via_points"]), 2)
        self.assertEqual(out["summary"]["transport_segments"], 3)

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_generate_itinerary_multicity_recommends_more_days_and_city_stays(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
    ):
        city_map = {
            "bengaluru": {"name": "Bengaluru, India", "lat": 12.97, "lon": 77.59, "raw": {}},
            "mysuru": {"name": "Mysuru, India", "lat": 12.29, "lon": 76.64, "raw": {}},
            "ooty": {"name": "Ooty, India", "lat": 11.41, "lon": 76.70, "raw": {}},
        }

        def geo(city):
            return city_map.get(city.lower())

        mock_geocode.side_effect = geo
        mock_route.return_value = {
            "distance_km": 420.0,
            "duration_hr": 9.2,
            "polyline": [(12.97, 77.59), (12.29, 76.64), (11.41, 76.70)],
            "waypoint_order": [0, 1, 2],
            "optimization_used": False,
        }
        mock_city_pois.return_value = [{"name": "City Attraction", "lat": 12.0, "lon": 77.0, "tags": {}}]
        mock_route_pois.return_value = [{"name": "Route Service", "lat": 12.5, "lon": 77.2, "tags": {}}]

        out = eng.generate_itinerary(
            {
                "source": "Bengaluru",
                "destination": "Ooty",
                "days": 3,
                "pace": "Relaxed",
                "via_cities": ["Mysuru"],
                "via_city_stays": [{"city": "Mysuru", "days": 2}],
                "optimize_waypoints": True,
            }
        )

        self.assertGreater(out["summary"]["recommended_trip_days"], 3)
        self.assertEqual(out["summary"]["day_fit_status"], "insufficient")
        self.assertEqual(out["summary"]["estimated_trip_days"], out["summary"]["recommended_trip_days"])
        self.assertEqual(len(out["user_day_plan"]), 3)
        self.assertEqual(len(out["recommended_day_plan"]), out["summary"]["recommended_trip_days"])
        self.assertEqual(len(out["city_recommendations"]), 2)
        self.assertEqual(out["city_recommendations"][0]["planned_stay_days"], 2)
        self.assertTrue(any(row["base_city"] == "Mysuru" for row in out["day_plan"]))
        self.assertTrue(any(row["base_city"] == "Ooty" for row in out["day_plan"]))

    @patch("utils.itinerary_engine.query_pois_along_route")
    @patch("utils.itinerary_engine.query_city_pois")
    @patch("utils.itinerary_engine.route_between")
    @patch("utils.itinerary_engine.geocode_place")
    def test_virtual_user_flow_contract_for_sidebar_planner(
        self,
        mock_geocode,
        mock_route,
        mock_city_pois,
        mock_route_pois,
    ):
        city_map = {
            "bengaluru": {"name": "Bengaluru, India", "lat": 12.97, "lon": 77.59, "raw": {}},
            "mysuru": {"name": "Mysuru, India", "lat": 12.29, "lon": 76.64, "raw": {}},
            "kochi": {"name": "Kochi, India", "lat": 9.93, "lon": 76.26, "raw": {}},
        }

        def geo(city):
            return city_map.get(city.lower())

        mock_geocode.side_effect = geo
        mock_route.return_value = {
            "distance_km": 570.0,
            "duration_hr": 10.4,
            "polyline": [(12.97, 77.59), (12.29, 76.64), (9.93, 76.26)],
            "waypoint_order": [0, 1, 2],
            "optimization_used": False,
        }
        mock_city_pois.return_value = [{"name": "Trip Highlight", "lat": 12.0, "lon": 77.0, "tags": {}}]
        mock_route_pois.return_value = [{"name": "Route Service", "lat": 11.2, "lon": 76.9, "tags": {}}]

        out = eng.generate_itinerary(
            {
                "source": "Bengaluru",
                "destination": "Kochi",
                "days": 5,
                "pace": "Balanced",
                "via_cities": ["Mysuru"],
                "via_city_stays": [{"city": "Mysuru", "days": 1}],
                "quick_mode": True,
                "enable_local_llm": True,
                "local_llm_model": "gemma3:12b",
            }
        )

        self.assertIn("travel_options", out)
        self.assertGreaterEqual(len(out["travel_options"]["segments"]), 2)
        for segment in out["travel_options"]["segments"]:
            self.assertIn("from_city", segment)
            self.assertIn("to_city", segment)
            self.assertGreaterEqual(len(segment.get("options", [])), 1)
            self.assertTrue(any(bool(option.get("is_optimal")) for option in segment.get("options", [])))
        self.assertEqual(out["city_recommendations"][0]["planned_stay_days"], 1)
        self.assertIn("->", out["summary"]["route_overview"])


class InspirationTests(unittest.TestCase):
    def setUp(self):
        insp._search_videos_from_web.cache_clear()
        insp._fetch_youtube_oembed.cache_clear()
        insp._search_videos_with_api.cache_clear()
        insp._fetch_wikipedia_summary.cache_clear()
        insp._search_wikipedia_title.cache_clear()
        insp._search_wikimedia_image.cache_clear()
        insp._local_media_files.cache_clear()

    @patch("travel_app.services.inspiration._search_videos_from_web")
    def test_video_cards_include_topic_hint_in_query(self, mock_search):
        mock_search.return_value = [
            {
                "title": "Chamundi Hills Guide",
                "channel": "Creator",
                "published_at": "",
                "thumbnail": "",
                "url": "https://www.youtube.com/watch?v=abc123def45",
                "source": "youtube_web",
            }
        ]
        with patch.dict(os.environ, {"YOUTUBE_API_KEY": ""}):
            rows, _ = insp.build_video_cards("Mysuru", ["Food"], limit=1, topic_hint="Chamundi Hills")

        self.assertEqual(len(rows), 1)
        called_query = mock_search.call_args.args[0]
        self.assertIn("Chamundi Hills", called_query)

    def test_video_cards_local_only_reads_local_media(self):
        with tempfile.TemporaryDirectory() as tmp:
            video_path = Path(tmp) / "mysuru_chamundi_hills_drive.mp4"
            video_path.write_bytes(b"00")
            with patch.object(insp, "LOCAL_ONLY_MODE", True), patch.object(insp, "LOCAL_MEDIA_DIR", tmp):
                insp._local_media_files.cache_clear()
                rows, note = insp.build_video_cards("Mysuru", ["Food"], limit=1, topic_hint="Chamundi Hills")

            self.assertEqual(len(rows), 1)
            self.assertEqual(rows[0]["source"], "local_file")
            self.assertEqual(Path(rows[0]["url"]).resolve(), video_path.resolve())
            self.assertIn("local", note.lower())

    @patch("travel_app.services.inspiration.requests.get")
    def test_video_cards_web_fallback_returns_embed_sources(self, mock_get):
        class FakeResponse:
            def __init__(self, payload=None, text=""):
                self._payload = payload or {}
                self.text = text

            def raise_for_status(self):
                return None

            def json(self):
                return self._payload

        def side_effect(url, params=None, headers=None, timeout=None):
            if "youtube.com/results" in url:
                html = '"videoId":"abc123def45" "videoId":"xyz987uvw65"'
                return FakeResponse(text=html)
            if "youtube.com/oembed" in url:
                return FakeResponse(payload={"title": "Mysuru Road Trip", "author_name": "Creator A"})
            raise AssertionError(f"Unexpected URL called: {url}")

        mock_get.side_effect = side_effect
        with patch.dict(os.environ, {"YOUTUBE_API_KEY": ""}):
            insp._search_videos_from_web.cache_clear()
            insp._fetch_youtube_oembed.cache_clear()
            rows, note = insp.build_video_cards("Mysuru", ["Food"], limit=2)

        self.assertEqual(len(rows), 2)
        self.assertEqual(rows[0]["source"], "youtube_web")
        self.assertIn("public search", note.lower())

    @patch("travel_app.services.inspiration._search_wikimedia_image")
    @patch("travel_app.services.inspiration._search_wikipedia_title")
    @patch("travel_app.services.inspiration._fetch_wikipedia_summary")
    def test_place_cards_fallback_to_destination_image(self, mock_summary, mock_search_title, mock_media):
        def summary_side_effect(query):
            if str(query).lower() == "mysuru":
                return {
                    "thumbnail": {"source": "https://img.example/mysuru.jpg"},
                    "extract": "Mysuru is a heritage city.",
                    "content_urls": {"desktop": {"page": "https://example.org/mysuru"}},
                }
            return {}

        mock_summary.side_effect = summary_side_effect
        mock_search_title.return_value = None
        mock_media.return_value = None

        cards = insp.build_place_cards("Mysuru", ["Some Unknown Spot"], month_key="2026-01", limit=1)
        self.assertEqual(len(cards), 1)
        self.assertEqual(cards[0]["image_url"], "https://img.example/mysuru.jpg")
        self.assertIn("Mysuru", cards[0]["description"])


class RoutingConfigTests(unittest.TestCase):
    def test_configured_pages_exist(self):
        page_paths = [
            app_config.LOGIN_PAGE,
            app_config.REGISTER_PAGE,
            app_config.ITINERARY_PAGE,
            app_config.BUSINESS_PAGE,
        ]
        for page_path in page_paths:
            self.assertTrue(Path(page_path).is_file(), f"Missing page: {page_path}")


class UiCommonTests(unittest.TestCase):
    @staticmethod
    def _load_common_with_fake_streamlit():
        fake_streamlit = SimpleNamespace()
        fake_streamlit.button = unittest.mock.Mock()
        fake_streamlit.rerun = unittest.mock.Mock()
        fake_streamlit.switch_page = unittest.mock.Mock()
        fake_streamlit.caption = unittest.mock.Mock()
        fake_streamlit.warning = unittest.mock.Mock()

        sys.modules.pop("travel_app.ui.common", None)
        with patch.dict(sys.modules, {"streamlit": fake_streamlit}):
            module = importlib.import_module("travel_app.ui.common")
        return module

    def test_logout_clears_auth_and_reruns(self):
        ui_common = self._load_common_with_fake_streamlit()
        ui_common.st.button.return_value = True

        with patch.object(ui_common, "set_auth_state") as mock_set_auth:
            ui_common.render_logout_button()

        mock_set_auth.assert_called_once_with(False, None)
        ui_common.st.rerun.assert_called_once()
        ui_common.st.switch_page.assert_not_called()

    def test_logout_noop_when_button_not_clicked(self):
        ui_common = self._load_common_with_fake_streamlit()
        ui_common.st.button.return_value = False

        with patch.object(ui_common, "set_auth_state") as mock_set_auth:
            ui_common.render_logout_button()

        mock_set_auth.assert_not_called()
        ui_common.st.rerun.assert_not_called()


if __name__ == "__main__":
    unittest.main(verbosity=2)
