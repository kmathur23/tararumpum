import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import requests

import utils.db as db
from utils.auth import register_user, verify_login
import utils.open_data as od
import utils.itinerary_engine as eng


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
        self.assertEqual(out["summary"]["planner_model"], "gemma3:270m")


if __name__ == "__main__":
    unittest.main(verbosity=2)
