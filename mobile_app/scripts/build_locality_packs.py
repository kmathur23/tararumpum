from __future__ import annotations

import json
from pathlib import Path
from datetime import datetime, timezone

ROOT = Path(__file__).resolve().parents[1] / 'android' / 'app' / 'src' / 'main' / 'assets' / 'locality_packs'
ROOT.mkdir(parents=True, exist_ok=True)
BUNDLE_ROOT = Path(__file__).resolve().parents[1] / 'offline_pack_bundles'
BUNDLE_ROOT.mkdir(parents=True, exist_ok=True)


def poi(id, name, lat, lon, category, area, **tags):
    row = {
        'id': id,
        'name': name,
        'lat': lat,
        'lon': lon,
        'category': category,
        'area': area,
    }
    if tags:
        row['tags'] = {k: str(v) for k, v in tags.items() if v not in (None, '')}
    return row


def tour(id, name, lat, lon, area, poi_type, **tags):
    return poi(id, name, lat, lon, 'tourist', area, type=poi_type, **tags)


def pack(key, center_lat, center_lon, radius_km, cities, states, tags, priority, defaults, points):
    return {
        'key': key,
        'asset': f'locality_packs/{key}.json',
        'center_lat': center_lat,
        'center_lon': center_lon,
        'radius_km': radius_km,
        'cities': cities,
        'states': states,
        'tags': tags,
        'priority': priority,
        'defaults': defaults,
        'points': points,
    }

PACKS = [
    {
        'key': 'bengaluru_locality', 'asset': 'locality_packs/bengaluru_locality.json', 'center_lat': 12.9716, 'center_lon': 77.5946,
        'radius_km': 18.0, 'cities': ['Bengaluru', 'Bangalore'], 'states': ['Karnataka'], 'tags': ['metro', 'food'], 'priority': 90,
        'defaults': {'city': 'Bengaluru', 'state': 'Karnataka', 'aliases': ['Bangalore']},
        'points': [
            poi('blr_pack_rest_01', "Brahmin's Coffee Bar", 12.9389, 77.5714, 'restaurant', 'Basavanagudi', cuisine='south_indian', recommended_dishes='Idli, Vada, Filter coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('blr_pack_rest_02', 'Veena Stores', 13.0034, 77.5712, 'restaurant', 'Malleshwaram', cuisine='south_indian', recommended_dishes='Idli, Vada, Kesari bath', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('blr_pack_rest_03', 'Toit', 12.9794, 77.6408, 'restaurant', 'Indiranagar', cuisine='multicuisine', recommended_dishes='Pizza, Burgers, House brews', menu_highlights='Appetizers, Mains, Dessert'),
            poi('blr_pack_rest_04', "Koshy's", 12.9743, 77.6097, 'restaurant', 'St. Mark\'s Road', cuisine='continental', recommended_dishes='Breakfast platter, Cutlets', menu_highlights='Breakfast combo, Mains, Dessert'),
            poi('blr_pack_rest_05', 'Dyu Art Cafe', 12.9399, 77.6177, 'restaurant', 'Koramangala', cuisine='cafe', recommended_dishes='Crepes, Coffee, Desserts', menu_highlights='Bakery, Coffee, Dessert'),
        ],
    },
    {
        'key': 'mumbai_locality', 'asset': 'locality_packs/mumbai_locality.json', 'center_lat': 19.0760, 'center_lon': 72.8777,
        'radius_km': 22.0, 'cities': ['Mumbai', 'Bombay'], 'states': ['Maharashtra'], 'tags': ['metro', 'food'], 'priority': 90,
        'defaults': {'city': 'Mumbai', 'state': 'Maharashtra', 'aliases': ['Bombay']},
        'points': [
            poi('mum_pack_rest_01', 'Cafe Mondegar', 18.9241, 72.8321, 'restaurant', 'Colaba', cuisine='cafe', recommended_dishes='Sandwiches, Beer, Breakfast', menu_highlights='Breakfast combo, Snacks, Dessert'),
            poi('mum_pack_rest_02', 'Kyani and Co', 18.9446, 72.8284, 'restaurant', 'Marine Lines', cuisine='parsi', recommended_dishes='Bun maska, Irani chai', menu_highlights='Breakfast combo, Bakery, Tea'),
            poi('mum_pack_rest_03', 'B Merwan & Co', 18.9657, 72.8246, 'restaurant', 'Grant Road', cuisine='bakery', recommended_dishes='Mawa cakes, Bun maska', menu_highlights='Bakery, Snacks, Tea'),
            poi('mum_pack_rest_04', 'Cafe Madras', 19.0272, 72.8551, 'restaurant', 'Matunga', cuisine='south_indian', recommended_dishes='Idli, Mysore sada dosa', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('mum_pack_rest_05', 'Ram Ashraya', 19.0263, 72.8538, 'restaurant', 'Matunga', cuisine='south_indian', recommended_dishes='Filter coffee, Dosa, Upma', menu_highlights='Breakfast combo, Tiffin, Coffee'),
        ],
    },
    {
        'key': 'pune_locality', 'asset': 'locality_packs/pune_locality.json', 'center_lat': 18.5204, 'center_lon': 73.8567,
        'radius_km': 18.0, 'cities': ['Pune'], 'states': ['Maharashtra'], 'tags': ['metro', 'food'], 'priority': 85,
        'defaults': {'city': 'Pune', 'state': 'Maharashtra'},
        'points': [
            poi('pun_pack_rest_01', 'Vohuman Cafe', 18.5309, 73.8761, 'restaurant', 'Sassoon Road', cuisine='cafe', recommended_dishes='Cheese omelette, Bun maska', menu_highlights='Breakfast combo, Bakery, Tea'),
            poi('pun_pack_rest_02', 'Bedekar Misal', 18.5158, 73.8480, 'restaurant', 'Narayan Peth', cuisine='maharashtrian', recommended_dishes='Misal pav', menu_highlights='Breakfast combo, Snacks, Tea'),
            poi('pun_pack_rest_03', 'Sujata Mastani', 18.5131, 73.8486, 'restaurant', 'Sadashiv Peth', cuisine='dessert', recommended_dishes='Mango mastani', menu_highlights='Dessert, Shakes, Snacks'),
            poi('pun_pack_rest_04', 'George Restaurant', 18.5295, 73.8768, 'restaurant', 'Camp', cuisine='multicuisine', recommended_dishes='Sizzler, Sandwich, Curry', menu_highlights='Appetizers, Mains, Dessert'),
            poi('pun_pack_rest_05', 'Katakirr Misal', 18.4942, 73.8072, 'restaurant', 'Karve Nagar', cuisine='maharashtrian', recommended_dishes='Misal pav', menu_highlights='Breakfast combo, Snacks, Tea'),
        ],
    },
    {
        'key': 'delhi_locality', 'asset': 'locality_packs/delhi_locality.json', 'center_lat': 28.6139, 'center_lon': 77.2090,
        'radius_km': 24.0, 'cities': ['Delhi', 'New Delhi'], 'states': ['Delhi'], 'tags': ['metro', 'food'], 'priority': 90,
        'defaults': {'city': 'Delhi', 'state': 'Delhi'},
        'points': [
            poi('del_pack_rest_01', 'Bukhara', 28.5925, 77.1700, 'restaurant', 'Chanakyapuri', cuisine='north_indian', recommended_dishes='Dal Bukhara, Kebabs', menu_highlights='Starters, Curries, Breads'),
            poi('del_pack_rest_02', 'Andhra Bhavan Canteen', 28.6170, 77.2322, 'restaurant', 'India Gate', cuisine='andhra', recommended_dishes='Andhra meals, Fry', menu_highlights='Meals, Curry, Rice'),
            poi('del_pack_rest_03', 'Big Chill Khan Market', 28.6006, 77.2270, 'restaurant', 'Khan Market', cuisine='continental', recommended_dishes='Pasta, Cheesecake', menu_highlights='Appetizers, Mains, Dessert'),
            poi('del_pack_rest_04', 'Al Jawahar', 28.6506, 77.2332, 'restaurant', 'Jama Masjid', cuisine='mughlai', recommended_dishes='Chicken jahangiri, Kebabs', menu_highlights='Starters, Curries, Breads'),
            poi('del_pack_rest_05', 'Rajinder Da Dhaba', 28.5870, 77.1880, 'restaurant', 'Safdarjung', cuisine='north_indian', recommended_dishes='Butter chicken, Kebab roll', menu_highlights='Starters, Curries, Breads'),
        ],
    },
    {
        'key': 'chennai_locality', 'asset': 'locality_packs/chennai_locality.json', 'center_lat': 13.0827, 'center_lon': 80.2707,
        'radius_km': 20.0, 'cities': ['Chennai', 'Madras'], 'states': ['Tamil Nadu'], 'tags': ['metro', 'food'], 'priority': 84,
        'defaults': {'city': 'Chennai', 'state': 'Tamil Nadu', 'aliases': ['Madras']},
        'points': [
            poi('chn_pack_rest_01', 'Sangeetha Veg Restaurant', 13.0604, 80.2496, 'restaurant', 'Nungambakkam', cuisine='south_indian', recommended_dishes='Mini tiffin, Meals', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('chn_pack_rest_02', 'Junior Kuppanna', 13.0483, 80.2427, 'restaurant', 'T Nagar', cuisine='kongu', recommended_dishes='Mutton biryani, Pallipalayam', menu_highlights='Meals, Curry, Rice'),
            poi('chn_pack_rest_03', 'Mathsya', 13.0603, 80.2510, 'restaurant', 'Egmore', cuisine='north_indian', recommended_dishes='Thali, Tandoori', menu_highlights='Starters, Curries, Breads'),
            poi('chn_pack_rest_04', 'Absolute Barbecues T Nagar', 13.0405, 80.2321, 'restaurant', 'T Nagar', cuisine='buffet', recommended_dishes='Grill buffet, Desserts', menu_highlights='Buffet, Mains, Dessert'),
            poi('chn_pack_rest_05', 'Nair Mess', 13.0259, 80.2554, 'restaurant', 'Teynampet', cuisine='south_indian', recommended_dishes='Meals, Fish fry', menu_highlights='Meals, Curry, Dessert'),
        ],
    },
    {
        'key': 'hyderabad_locality', 'asset': 'locality_packs/hyderabad_locality.json', 'center_lat': 17.3850, 'center_lon': 78.4867,
        'radius_km': 20.0, 'cities': ['Hyderabad'], 'states': ['Telangana'], 'tags': ['metro', 'food'], 'priority': 86,
        'defaults': {'city': 'Hyderabad', 'state': 'Telangana'},
        'points': [
            poi('hyd_pack_rest_01', 'Cafe Niloufer', 17.3995, 78.4628, 'restaurant', 'Lakdikapul', cuisine='cafe', recommended_dishes='Osmania biscuits, Chai', menu_highlights='Bakery, Tea, Snacks'),
            poi('hyd_pack_rest_02', 'Ram Ki Bandi', 17.3990, 78.4760, 'restaurant', 'Nampally', cuisine='south_indian', recommended_dishes='Butter dosa, Idli', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('hyd_pack_rest_03', 'Pista House', 17.3875, 78.4754, 'restaurant', 'Charminar', cuisine='hyderabadi', recommended_dishes='Haleem, Biryani', menu_highlights='Biryani, Curry, Dessert'),
            poi('hyd_pack_rest_04', 'Shadab Hotel', 17.3629, 78.4771, 'restaurant', 'Charminar', cuisine='hyderabadi', recommended_dishes='Biryani, Kebabs', menu_highlights='Biryani, Starters, Curry'),
            poi('hyd_pack_rest_05', 'Ram Ki Bandi Hitech City', 17.4477, 78.3816, 'restaurant', 'Hitech City', cuisine='south_indian', recommended_dishes='Dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
        ],
    },
    {
        'key': 'jaipur_locality', 'asset': 'locality_packs/jaipur_locality.json', 'center_lat': 26.9124, 'center_lon': 75.7873,
        'radius_km': 16.0, 'cities': ['Jaipur'], 'states': ['Rajasthan'], 'tags': ['metro', 'food'], 'priority': 80,
        'defaults': {'city': 'Jaipur', 'state': 'Rajasthan'},
        'points': [
            poi('jai_pack_rest_01', 'Tapri Central', 26.9047, 75.7885, 'restaurant', 'C Scheme', cuisine='cafe', recommended_dishes='Masala chai, Bun maska', menu_highlights='Breakfast combo, Snacks, Tea'),
            poi('jai_pack_rest_02', 'Niros', 26.9170, 75.8000, 'restaurant', 'MI Road', cuisine='north_indian', recommended_dishes='Lal maas, Sizzler', menu_highlights='Starters, Mains, Dessert'),
            poi('jai_pack_rest_03', 'Samrat Restaurant', 26.9180, 75.8184, 'restaurant', 'MI Road', cuisine='rajasthani', recommended_dishes='Rajasthani thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('jai_pack_rest_04', 'Lassiwala', 26.9127, 75.8087, 'restaurant', 'MI Road', cuisine='dessert', recommended_dishes='Sweet lassi', menu_highlights='Drinks, Snacks, Dessert'),
            poi('jai_pack_rest_05', 'Anokhi Cafe', 26.9229, 75.8035, 'restaurant', 'C Scheme', cuisine='cafe', recommended_dishes='Salads, Coffee', menu_highlights='Breakfast combo, Bakery, Coffee'),
        ],
    },
    {
        'key': 'mysuru_locality', 'asset': 'locality_packs/mysuru_locality.json', 'center_lat': 12.2958, 'center_lon': 76.6394,
        'radius_km': 14.0, 'cities': ['Mysuru', 'Mysore'], 'states': ['Karnataka'], 'tags': ['weekend-city', 'food'], 'priority': 82,
        'defaults': {'city': 'Mysuru', 'state': 'Karnataka', 'aliases': ['Mysore']},
        'points': [
            poi('mys_pack_rest_01', 'Tiger Trail', 12.3234, 76.6590, 'restaurant', 'Mysuru', cuisine='north_indian', recommended_dishes='Tandoori platter, Curry', menu_highlights='Starters, Curries, Breads'),
            poi('mys_pack_rest_02', 'Mahesh Prasad Veg', 12.2991, 76.6510, 'restaurant', 'Mysuru', cuisine='south_indian', recommended_dishes='Meals, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('mys_pack_rest_03', 'Cafe Aramane', 12.3050, 76.6550, 'restaurant', 'Mysuru Palace Road', cuisine='cafe', recommended_dishes='Coffee, Sandwiches', menu_highlights='Coffee, Snacks, Dessert'),
            poi('mys_pack_rest_04', 'Depth N Green', 12.3144, 76.6531, 'restaurant', 'Gokulam', cuisine='multicuisine', recommended_dishes='Brunch, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
        ],
    },
    {
        'key': 'kochi_locality', 'asset': 'locality_packs/kochi_locality.json', 'center_lat': 9.9312, 'center_lon': 76.2673,
        'radius_km': 18.0, 'cities': ['Kochi', 'Cochin'], 'states': ['Kerala'], 'tags': ['metro', 'food'], 'priority': 82,
        'defaults': {'city': 'Kochi', 'state': 'Kerala', 'aliases': ['Cochin']},
        'points': [
            poi('koc_pack_rest_01', 'Paragon Restaurant', 9.9814, 76.2788, 'restaurant', 'Marine Drive', cuisine='kerala', recommended_dishes='Fish mango curry, Biryani', menu_highlights='Meals, Curry, Dessert'),
            poi('koc_pack_rest_02', 'Fort House Restaurant', 9.9664, 76.2437, 'restaurant', 'Fort Kochi', cuisine='seafood', recommended_dishes='Grilled fish, Appam', menu_highlights='Seafood, Mains, Dessert'),
            poi('koc_pack_rest_03', 'Seagull', 9.9641, 76.2427, 'restaurant', 'Fort Kochi', cuisine='seafood', recommended_dishes='Fish curry, Prawns', menu_highlights='Seafood, Curry, Dessert'),
            poi('koc_pack_rest_04', 'Qissa Cafe', 9.9665, 76.2430, 'restaurant', 'Fort Kochi', cuisine='cafe', recommended_dishes='Coffee, Cakes', menu_highlights='Bakery, Coffee, Dessert'),
        ],
    },
    {
        'key': 'goa_locality', 'asset': 'locality_packs/goa_locality.json', 'center_lat': 15.4909, 'center_lon': 73.8278,
        'radius_km': 28.0, 'cities': ['Goa'], 'states': ['Goa'], 'tags': ['leisure', 'food'], 'priority': 76,
        'defaults': {'city': 'Goa', 'state': 'Goa'},
        'points': [
            poi('goa_pack_rest_01', 'Britto\'s', 15.5565, 73.7520, 'restaurant', 'Baga', cuisine='goan', recommended_dishes='Seafood platter, Cocktails', menu_highlights='Seafood, Mains, Dessert'),
            poi('goa_pack_rest_02', 'Artjuna', 15.5961, 73.7433, 'restaurant', 'Anjuna', cuisine='cafe', recommended_dishes='Bowls, Coffee', menu_highlights='Breakfast combo, Bakery, Coffee'),
            poi('goa_pack_rest_03', 'Gunpowder', 15.5928, 73.7731, 'restaurant', 'Assagao', cuisine='south_indian', recommended_dishes='Kerala prawns, Curry', menu_highlights='Small plates, Curry, Dessert'),
            poi('goa_pack_rest_04', 'Baba Au Rhum', 15.5938, 73.7407, 'restaurant', 'Anjuna', cuisine='bakery', recommended_dishes='Croissants, Coffee', menu_highlights='Bakery, Breakfast, Coffee'),
            poi('goa_pack_rest_05', 'The Black Sheep Bistro', 15.4975, 73.8267, 'restaurant', 'Panjim', cuisine='multicuisine', recommended_dishes='Tapas, Seafood', menu_highlights='Small plates, Mains, Dessert'),
        ],
    },
    {
        'key': 'kolkata_locality', 'asset': 'locality_packs/kolkata_locality.json', 'center_lat': 22.5726, 'center_lon': 88.3639,
        'radius_km': 20.0, 'cities': ['Kolkata', 'Calcutta'], 'states': ['West Bengal'], 'tags': ['metro', 'food'], 'priority': 78,
        'defaults': {'city': 'Kolkata', 'state': 'West Bengal', 'aliases': ['Calcutta']},
        'points': [
            poi('kol_pack_rest_01', 'Peter Cat', 22.5526, 88.3527, 'restaurant', 'Park Street', cuisine='continental', recommended_dishes='Chelo kebab', menu_highlights='Starters, Mains, Dessert'),
            poi('kol_pack_rest_02', 'Flurys', 22.5522, 88.3519, 'restaurant', 'Park Street', cuisine='bakery', recommended_dishes='Pastries, English breakfast', menu_highlights='Bakery, Breakfast, Coffee'),
            poi('kol_pack_rest_03', 'Arsalan', 22.5414, 88.3644, 'restaurant', 'Park Circus', cuisine='mughlai', recommended_dishes='Mutton biryani', menu_highlights='Biryani, Curry, Dessert'),
            poi('kol_pack_rest_04', '6 Ballygunge Place', 22.5278, 88.3674, 'restaurant', 'Ballygunge', cuisine='bengali', recommended_dishes='Kosha mangsho, Paturi', menu_highlights='Curries, Rice, Dessert'),
            poi('kol_pack_rest_05', 'Mocambo', 22.5518, 88.3521, 'restaurant', 'Park Street', cuisine='continental', recommended_dishes='Devilled crab, Sizzler', menu_highlights='Starters, Mains, Dessert'),
        ],
    },
    {
        'key': 'ahmedabad_locality', 'asset': 'locality_packs/ahmedabad_locality.json', 'center_lat': 23.0225, 'center_lon': 72.5714,
        'radius_km': 18.0, 'cities': ['Ahmedabad', 'Amdavad'], 'states': ['Gujarat'], 'tags': ['metro', 'food'], 'priority': 74,
        'defaults': {'city': 'Ahmedabad', 'state': 'Gujarat', 'aliases': ['Amdavad']},
        'points': [
            poi('ahm_pack_rest_01', 'Agashiye', 23.0220, 72.5838, 'restaurant', 'Old City', cuisine='gujarati', recommended_dishes='Gujarati thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('ahm_pack_rest_02', 'Gordhan Thal', 23.0274, 72.5248, 'restaurant', 'Satellite', cuisine='gujarati', recommended_dishes='Gujarati thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('ahm_pack_rest_03', 'Swati Snacks', 23.0293, 72.5564, 'restaurant', 'Navrangpura', cuisine='gujarati', recommended_dishes='Panki, Handvo', menu_highlights='Snacks, Dessert, Tea'),
            poi('ahm_pack_rest_04', 'Rajwadu', 22.9606, 72.5207, 'restaurant', 'Jivraj Park', cuisine='gujarati', recommended_dishes='Village-style thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('ahm_pack_rest_05', 'Vishalla', 22.9565, 72.5805, 'restaurant', 'Vasna', cuisine='gujarati', recommended_dishes='Gujarati thali', menu_highlights='Thali, Dessert, Snacks'),
        ],
    },
    {
        'key': 'surat_locality', 'asset': 'locality_packs/surat_locality.json', 'center_lat': 21.1702, 'center_lon': 72.8311,
        'radius_km': 16.0, 'cities': ['Surat'], 'states': ['Gujarat'], 'tags': ['metro', 'food'], 'priority': 68,
        'defaults': {'city': 'Surat', 'state': 'Gujarat'},
        'points': [
            poi('sur_pack_rest_01', 'Sasumaa Gujarati Thali', 21.1843, 72.8187, 'restaurant', 'Athwa', cuisine='gujarati', recommended_dishes='Gujarati thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('sur_pack_rest_02', 'Kansar Gujarati Thali', 21.1700, 72.8149, 'restaurant', 'Adajan', cuisine='gujarati', recommended_dishes='Gujarati thali', menu_highlights='Thali, Dessert, Snacks'),
            poi('sur_pack_rest_03', 'Leonardo Italian Mediterranean Dining', 21.1678, 72.7937, 'restaurant', 'Vesu', cuisine='italian', recommended_dishes='Pasta, Pizza', menu_highlights='Appetizers, Mains, Dessert'),
            poi('sur_pack_rest_04', 'The Lime Tree', 21.1565, 72.7716, 'restaurant', 'Vesu', cuisine='multicuisine', recommended_dishes='Brunch, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
        ],
    },
    {
        'key': 'lucknow_locality', 'asset': 'locality_packs/lucknow_locality.json', 'center_lat': 26.8467, 'center_lon': 80.9462,
        'radius_km': 16.0, 'cities': ['Lucknow'], 'states': ['Uttar Pradesh'], 'tags': ['metro', 'food'], 'priority': 72,
        'defaults': {'city': 'Lucknow', 'state': 'Uttar Pradesh'},
        'points': [
            poi('lko_pack_rest_01', 'Tunday Kababi', 26.8697, 80.9137, 'restaurant', 'Chowk', cuisine='awadhi', recommended_dishes='Galouti kebab', menu_highlights='Starters, Curries, Breads'),
            poi('lko_pack_rest_02', 'Royal Cafe', 26.8507, 80.9454, 'restaurant', 'Hazratganj', cuisine='north_indian', recommended_dishes='Basket chaat', menu_highlights='Snacks, Chaat, Dessert'),
            poi('lko_pack_rest_03', 'Sharma Tea', 26.8388, 80.9341, 'restaurant', 'Lalbagh', cuisine='tea_house', recommended_dishes='Bun maska, Tea', menu_highlights='Breakfast combo, Tea, Snacks'),
            poi('lko_pack_rest_04', 'Wahid Biryani', 26.8616, 80.9141, 'restaurant', 'Aminabad', cuisine='awadhi', recommended_dishes='Biryani, Korma', menu_highlights='Biryani, Curry, Dessert'),
            poi('lko_pack_rest_05', 'Prakash Kulfi', 26.8485, 80.9448, 'restaurant', 'Hazratganj', cuisine='dessert', recommended_dishes='Kulfi falooda', menu_highlights='Dessert, Drinks, Snacks'),
        ],
    },
    {
        'key': 'chandigarh_locality', 'asset': 'locality_packs/chandigarh_locality.json', 'center_lat': 30.7333, 'center_lon': 76.7794,
        'radius_km': 14.0, 'cities': ['Chandigarh'], 'states': ['Chandigarh'], 'tags': ['metro', 'food'], 'priority': 70,
        'defaults': {'city': 'Chandigarh', 'state': 'Chandigarh'},
        'points': [
            poi('cdg_pack_rest_01', 'Pal Dhaba', 30.7335, 76.7814, 'restaurant', 'Sector 28', cuisine='north_indian', recommended_dishes='Butter chicken, Dal fry', menu_highlights='Starters, Curries, Breads'),
            poi('cdg_pack_rest_02', 'Indian Coffee House', 30.7416, 76.7796, 'restaurant', 'Sector 17', cuisine='cafe', recommended_dishes='Cutlets, Coffee', menu_highlights='Breakfast combo, Snacks, Coffee'),
            poi('cdg_pack_rest_03', 'Swagath Restaurant', 30.7329, 76.7799, 'restaurant', 'Sector 26', cuisine='coastal', recommended_dishes='Seafood, Appam', menu_highlights='Starters, Curries, Dessert'),
            poi('cdg_pack_rest_04', 'Backpackers Cafe', 30.7322, 76.7775, 'restaurant', 'Sector 9', cuisine='cafe', recommended_dishes='Breakfast platter, Coffee', menu_highlights='Breakfast combo, Bakery, Coffee'),
        ],
    },
    {
        'key': 'indore_locality', 'asset': 'locality_packs/indore_locality.json', 'center_lat': 22.7196, 'center_lon': 75.8577,
        'radius_km': 14.0, 'cities': ['Indore'], 'states': ['Madhya Pradesh'], 'tags': ['metro', 'food'], 'priority': 70,
        'defaults': {'city': 'Indore', 'state': 'Madhya Pradesh'},
        'points': [
            poi('ind_pack_rest_01', 'Joshi Dahi Bada House', 22.7215, 75.8647, 'restaurant', 'Sarafa', cuisine='street_food', recommended_dishes='Dahi bada', menu_highlights='Snacks, Street food, Dessert'),
            poi('ind_pack_rest_02', 'Apna Sweets', 22.7217, 75.8782, 'restaurant', 'Vijay Nagar', cuisine='snacks', recommended_dishes='Poha, Jalebi, Sweets', menu_highlights='Breakfast combo, Snacks, Dessert'),
            poi('ind_pack_rest_03', 'Shreemaya Celebration', 22.7445, 75.8897, 'restaurant', 'Vijay Nagar', cuisine='multicuisine', recommended_dishes='Brunch, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
            poi('ind_pack_rest_04', 'Johny Hot Dog', 22.7219, 75.8650, 'restaurant', 'Chappan', cuisine='street_food', recommended_dishes='Hot dog, Shikanji', menu_highlights='Snacks, Street food, Drinks'),
            poi('ind_pack_rest_05', 'Chappan Dukan', 22.7290, 75.8880, 'restaurant', 'New Palasia', cuisine='street_food', recommended_dishes='Poha, Sandwiches', menu_highlights='Snacks, Street food, Dessert'),
        ],
    },
    {
        'key': 'bhopal_locality', 'asset': 'locality_packs/bhopal_locality.json', 'center_lat': 23.2599, 'center_lon': 77.4126,
        'radius_km': 14.0, 'cities': ['Bhopal'], 'states': ['Madhya Pradesh'], 'tags': ['metro', 'food'], 'priority': 66,
        'defaults': {'city': 'Bhopal', 'state': 'Madhya Pradesh'},
        'points': [
            poi('bho_pack_rest_01', 'Manohar Dairy', 23.2356, 77.4078, 'restaurant', 'Hamidia Road', cuisine='snacks', recommended_dishes='Poha, Kulfi, Sweets', menu_highlights='Breakfast combo, Snacks, Dessert'),
            poi('bho_pack_rest_02', 'Bapu Ki Kutia', 23.2418, 77.4057, 'restaurant', 'TT Nagar', cuisine='north_indian', recommended_dishes='Dal, Roti, Curry', menu_highlights='Meals, Curry, Dessert'),
            poi('bho_pack_rest_03', 'Hakeem\'s', 23.2510, 77.3981, 'restaurant', 'MP Nagar', cuisine='north_indian', recommended_dishes='Kebab, Butter chicken', menu_highlights='Starters, Curries, Breads'),
            poi('bho_pack_rest_04', 'Sagar Gaire', 23.2321, 77.4347, 'restaurant', '10 Number Market', cuisine='fast_food', recommended_dishes='Sandwiches, Pizza', menu_highlights='Snacks, Fast food, Drinks'),
        ],
    },
    {
        'key': 'coimbatore_locality', 'asset': 'locality_packs/coimbatore_locality.json', 'center_lat': 11.0168, 'center_lon': 76.9558,
        'radius_km': 16.0, 'cities': ['Coimbatore'], 'states': ['Tamil Nadu'], 'tags': ['metro', 'food'], 'priority': 68,
        'defaults': {'city': 'Coimbatore', 'state': 'Tamil Nadu'},
        'points': [
            poi('cjb_pack_rest_01', 'Annapoorna Gowrishankar', 11.0142, 76.9648, 'restaurant', 'RS Puram', cuisine='south_indian', recommended_dishes='Meals, Dosa, Filter coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('cjb_pack_rest_02', 'Haribhavanam', 11.0207, 76.9554, 'restaurant', 'Peelamedu', cuisine='kongu', recommended_dishes='Biryani, Pallipalayam', menu_highlights='Meals, Curry, Rice'),
            poi('cjb_pack_rest_03', 'Junior Kuppanna', 11.0059, 76.9661, 'restaurant', 'Gandhipuram', cuisine='kongu', recommended_dishes='Mutton fry, Biryani', menu_highlights='Meals, Curry, Rice'),
            poi('cjb_pack_rest_04', 'Bird on Tree', 11.0194, 76.9782, 'restaurant', 'Race Course', cuisine='multicuisine', recommended_dishes='Brunch, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
            poi('cjb_pack_rest_05', 'Sree Anandhas', 11.0165, 76.9671, 'restaurant', 'Gandhipuram', cuisine='snacks', recommended_dishes='Sweets, Chaat', menu_highlights='Snacks, Dessert, Tea'),
        ],
    },
    {
        'key': 'bhubaneswar_locality', 'asset': 'locality_packs/bhubaneswar_locality.json', 'center_lat': 20.2961, 'center_lon': 85.8245,
        'radius_km': 14.0, 'cities': ['Bhubaneswar'], 'states': ['Odisha'], 'tags': ['metro', 'food'], 'priority': 64,
        'defaults': {'city': 'Bhubaneswar', 'state': 'Odisha'},
        'points': [
            poi('bbs_pack_rest_01', 'Dalma', 20.2928, 85.8261, 'restaurant', 'Jayadev Vihar', cuisine='odia', recommended_dishes='Odia thali, Fish curry', menu_highlights='Meals, Curry, Dessert'),
            poi('bbs_pack_rest_02', 'Truptee', 20.2700, 85.8350, 'restaurant', 'Saheed Nagar', cuisine='north_indian', recommended_dishes='Thali, Snacks', menu_highlights='Meals, Snacks, Dessert'),
            poi('bbs_pack_rest_03', 'Nakli Dhaba', 20.3094, 85.8188, 'restaurant', 'Patia', cuisine='north_indian', recommended_dishes='Kebabs, Curries', menu_highlights='Starters, Curries, Breads'),
            poi('bbs_pack_rest_04', 'Bocca Cafe', 20.2968, 85.8177, 'restaurant', 'Jayadev Vihar', cuisine='cafe', recommended_dishes='Pizza, Coffee', menu_highlights='Bakery, Mains, Coffee'),
        ],
    },
    {
        'key': 'vizag_locality', 'asset': 'locality_packs/vizag_locality.json', 'center_lat': 17.6868, 'center_lon': 83.2185,
        'radius_km': 18.0, 'cities': ['Visakhapatnam', 'Vizag'], 'states': ['Andhra Pradesh'], 'tags': ['metro', 'food'], 'priority': 64,
        'defaults': {'city': 'Visakhapatnam', 'state': 'Andhra Pradesh', 'aliases': ['Vizag']},
        'points': [
            poi('viz_pack_rest_01', 'Dharani', 17.7110, 83.3162, 'restaurant', 'RK Beach', cuisine='andhra', recommended_dishes='Andhra thali, Fish fry', menu_highlights='Meals, Curry, Dessert'),
            poi('viz_pack_rest_02', 'Vista', 17.7216, 83.3149, 'restaurant', 'RK Beach', cuisine='seafood', recommended_dishes='Seafood platter, Curries', menu_highlights='Seafood, Mains, Dessert'),
            poi('viz_pack_rest_03', 'Spicy Venue', 17.7281, 83.3083, 'restaurant', 'Siripuram', cuisine='north_indian', recommended_dishes='Paneer, Curries', menu_highlights='Starters, Curries, Breads'),
            poi('viz_pack_rest_04', 'Sairam Parlour', 17.7152, 83.3029, 'restaurant', 'Dwaraka Nagar', cuisine='andhra', recommended_dishes='Meals, Biryani', menu_highlights='Meals, Curry, Rice'),
        ],
    },
    {
        'key': 'nagpur_locality', 'asset': 'locality_packs/nagpur_locality.json', 'center_lat': 21.1458, 'center_lon': 79.0882,
        'radius_km': 14.0, 'cities': ['Nagpur'], 'states': ['Maharashtra'], 'tags': ['metro', 'food'], 'priority': 62,
        'defaults': {'city': 'Nagpur', 'state': 'Maharashtra'},
        'points': [
            poi('ngp_pack_rest_01', 'Haldiram\'s Thaat Baat', 21.1300, 79.0580, 'restaurant', 'Sitabuldi', cuisine='snacks', recommended_dishes='Chaat, Sweets, Thali', menu_highlights='Snacks, Dessert, Tea'),
            poi('ngp_pack_rest_02', 'Naivedyam', 21.1214, 79.0558, 'restaurant', 'Civil Lines', cuisine='south_indian', recommended_dishes='Dosa, Meals', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('ngp_pack_rest_03', 'Barbeque Sadar', 21.1623, 79.0825, 'restaurant', 'Sadar', cuisine='north_indian', recommended_dishes='Kebabs, Curry', menu_highlights='Starters, Curries, Breads'),
            poi('ngp_pack_rest_04', 'Fuel Headquarters', 21.1157, 79.0522, 'restaurant', 'Civil Lines', cuisine='cafe', recommended_dishes='Coffee, Burgers', menu_highlights='Breakfast combo, Mains, Coffee'),
        ],
    },
    {
        'key': 'bengaluru_mysuru_corridor', 'asset': 'locality_packs/bengaluru_mysuru_corridor.json', 'center_lat': 12.6500, 'center_lon': 77.0500,
        'radius_km': 55.0, 'cities': ['Bengaluru', 'Mysuru', 'Ramanagara', 'Mandya'], 'states': ['Karnataka'], 'tags': ['corridor', 'weekend'], 'priority': 88,
        'defaults': {'city': 'Ramanagara', 'state': 'Karnataka'},
        'points': [
            poi('corr_blr_mys_01', 'MTR Highway', 12.8017, 77.3863, 'restaurant', 'Bidadi', cuisine='south_indian', recommended_dishes='Idli, Dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('corr_blr_mys_02', 'Maddur Tiffany\'s', 12.5827, 77.0437, 'restaurant', 'Maddur', cuisine='south_indian', recommended_dishes='Maddur vada, Coffee', menu_highlights='Snacks, Coffee, Breakfast'),
            poi('corr_blr_mys_03', 'Ranganna Military Hotel', 12.4190, 76.6954, 'restaurant', 'Srirangapatna', cuisine='karnataka', recommended_dishes='Mutton meals', menu_highlights='Meals, Curry, Rice'),
            poi('corr_blr_mys_04', 'KRS Brindavan Gardens', 12.4244, 76.5724, 'tourist', 'KRS', type='picnic'),
        ],
    },
    {
        'key': 'mumbai_pune_corridor', 'asset': 'locality_packs/mumbai_pune_corridor.json', 'center_lat': 18.7900, 'center_lon': 73.3500,
        'radius_km': 45.0, 'cities': ['Mumbai', 'Pune', 'Lonavala'], 'states': ['Maharashtra'], 'tags': ['corridor', 'weekend'], 'priority': 84,
        'defaults': {'city': 'Lonavala', 'state': 'Maharashtra'},
        'points': [
            poi('corr_mum_pun_01', 'Maganlal Chikki', 18.7544, 73.4055, 'restaurant', 'Lonavala', cuisine='snacks', recommended_dishes='Chikki, Fudge', menu_highlights='Snacks, Dessert, Tea'),
            poi('corr_mum_pun_02', 'Sunny Da Dhaba', 18.7915, 73.3428, 'restaurant', 'Khopoli', cuisine='north_indian', recommended_dishes='Paratha, Dal, Chai', menu_highlights='Breakfast combo, Curries, Tea'),
            poi('corr_mum_pun_03', 'Kinara Village Dhaba', 18.7818, 73.3420, 'restaurant', 'Khalapur', cuisine='north_indian', recommended_dishes='Paratha, Curry', menu_highlights='Breakfast combo, Curries, Tea'),
            poi('corr_mum_pun_04', 'Duke\'s Nose Viewpoint', 18.7820, 73.3790, 'tourist', 'Khandala', type='viewpoint'),
        ],
    },
    {
        'key': 'delhi_jaipur_corridor', 'asset': 'locality_packs/delhi_jaipur_corridor.json', 'center_lat': 27.7300, 'center_lon': 76.9000,
        'radius_km': 65.0, 'cities': ['Delhi', 'Jaipur', 'Neemrana'], 'states': ['Delhi', 'Rajasthan', 'Haryana'], 'tags': ['corridor', 'weekend'], 'priority': 82,
        'defaults': {'city': 'Neemrana', 'state': 'Rajasthan'},
        'points': [
            poi('corr_del_jai_01', 'Old Rao Hotel', 28.2057, 76.7963, 'restaurant', 'Dharuhera', cuisine='north_indian', recommended_dishes='Paratha, Tea', menu_highlights='Breakfast combo, Curries, Tea'),
            poi('corr_del_jai_02', 'Haldiram Highway Treat', 27.8814, 76.2791, 'restaurant', 'Behror', cuisine='snacks', recommended_dishes='Thali, Snacks', menu_highlights='Breakfast combo, Meals, Dessert'),
            poi('corr_del_jai_03', 'Highway King', 27.3635, 75.9636, 'restaurant', 'Shahpura', cuisine='north_indian', recommended_dishes='Paratha, Dal, Tea', menu_highlights='Breakfast combo, Curries, Tea'),
            poi('corr_del_jai_04', 'Neemrana Fort Palace', 27.9887, 76.3878, 'tourist', 'Neemrana', type='heritage'),
        ],
    },
    {
        'key': 'chennai_pondicherry_corridor', 'asset': 'locality_packs/chennai_pondicherry_corridor.json', 'center_lat': 12.4000, 'center_lon': 80.1500,
        'radius_km': 65.0, 'cities': ['Chennai', 'Puducherry', 'Pondicherry', 'Mahabalipuram'], 'states': ['Tamil Nadu', 'Puducherry'], 'tags': ['corridor', 'weekend'], 'priority': 78,
        'defaults': {'city': 'Mahabalipuram', 'state': 'Tamil Nadu', 'aliases': ['Pondicherry', 'Puducherry']},
        'points': [
            poi('corr_chn_pdy_01', 'Moonrakers', 12.6206, 80.1936, 'restaurant', 'Mahabalipuram', cuisine='seafood', recommended_dishes='Grilled fish, Prawns', menu_highlights='Seafood, Curry, Dessert'),
            poi('corr_chn_pdy_02', 'A2B ECR', 12.7790, 80.2537, 'restaurant', 'ECR', cuisine='south_indian', recommended_dishes='Idli, Meals, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('corr_chn_pdy_03', 'Baker Street', 11.9360, 79.8342, 'restaurant', 'White Town', cuisine='bakery', recommended_dishes='Croissant, Coffee', menu_highlights='Bakery, Breakfast, Coffee'),
            poi('corr_chn_pdy_04', 'Surguru', 11.9364, 79.8307, 'restaurant', 'White Town', cuisine='south_indian', recommended_dishes='Meals, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
        ],
    },
    {
        'key': 'kochi_munnar_corridor', 'asset': 'locality_packs/kochi_munnar_corridor.json', 'center_lat': 10.0500, 'center_lon': 76.9000,
        'radius_km': 70.0, 'cities': ['Kochi', 'Munnar', 'Adimali'], 'states': ['Kerala'], 'tags': ['corridor', 'weekend'], 'priority': 78,
        'defaults': {'city': 'Adimali', 'state': 'Kerala'},
        'points': [
            poi('corr_koc_mun_01', 'Saravana Bhavan Aluva', 10.1076, 76.3516, 'restaurant', 'Aluva', cuisine='south_indian', recommended_dishes='Mini tiffin, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('corr_koc_mun_02', 'Hotel Aryas Adimali', 10.0140, 76.9818, 'restaurant', 'Adimali', cuisine='kerala', recommended_dishes='Meals, Curry', menu_highlights='Meals, Curry, Dessert'),
            poi('corr_koc_mun_03', 'Rapsy Restaurant', 10.0885, 77.0605, 'restaurant', 'Munnar', cuisine='kerala', recommended_dishes='Biryani, Curry', menu_highlights='Meals, Curry, Dessert'),
            poi('corr_koc_mun_04', 'Cheeyappara Waterfalls', 10.0365, 76.9464, 'tourist', 'Neriamangalam', type='waterfall'),
        ],
    },
]

ADDITIONAL_PACKS = [
    {
        'key': 'gurugram_locality', 'asset': 'locality_packs/gurugram_locality.json', 'center_lat': 28.4595, 'center_lon': 77.0266,
        'radius_km': 18.0, 'cities': ['Gurugram', 'Gurgaon'], 'states': ['Haryana'], 'tags': ['metro', 'food', 'ncr'], 'priority': 88,
        'defaults': {'city': 'Gurugram', 'state': 'Haryana', 'aliases': ['Gurgaon']},
        'points': [
            poi('ggn_pack_rest_01', 'Comorin', 28.4683, 77.0713, 'restaurant', 'DLF Phase 5', cuisine='fine_dining', recommended_dishes='Small plates, Desserts', menu_highlights='Small plates, Mains, Dessert'),
            poi('ggn_pack_rest_02', 'SodaBottleOpenerWala', 28.4688, 77.0814, 'restaurant', 'Cyber Hub', cuisine='parsi', recommended_dishes='Berry pulao, Bun maska', menu_highlights='Breakfast combo, Mains, Dessert'),
            poi('ggn_pack_rest_03', 'Burma Burma', 28.4680, 77.0810, 'restaurant', 'Cyber Hub', cuisine='burmese', recommended_dishes='Khao suey, Tea leaf salad', menu_highlights='Small plates, Mains, Dessert'),
            poi('ggn_pack_rest_04', 'Di Ghent Cafe', 28.4350, 77.0702, 'restaurant', 'Cross Point', cuisine='cafe', recommended_dishes='Breakfast platter, Coffee', menu_highlights='Breakfast combo, Bakery, Coffee'),
            poi('ggn_pack_rest_05', 'The Big Tree Cafe', 28.4277, 77.0644, 'restaurant', 'Golf Course Road', cuisine='cafe', recommended_dishes='Pizza, Coffee', menu_highlights='Breakfast combo, Mains, Coffee'),
        ],
    },
    {
        'key': 'noida_locality', 'asset': 'locality_packs/noida_locality.json', 'center_lat': 28.5355, 'center_lon': 77.3910,
        'radius_km': 18.0, 'cities': ['Noida'], 'states': ['Uttar Pradesh'], 'tags': ['metro', 'food', 'ncr'], 'priority': 86,
        'defaults': {'city': 'Noida', 'state': 'Uttar Pradesh'},
        'points': [
            poi('noi_pack_rest_01', 'Theos', 28.5703, 77.3272, 'restaurant', 'Sector 41', cuisine='bakery', recommended_dishes='Pastries, Cheesecake, Coffee', menu_highlights='Bakery, Dessert, Coffee'),
            poi('noi_pack_rest_02', 'Desi Vibes', 28.5707, 77.3264, 'restaurant', 'Sector 18', cuisine='north_indian', recommended_dishes='Dal, Tandoori platter', menu_highlights='Starters, Curries, Breads'),
            poi('noi_pack_rest_03', 'Made in India', 28.5675, 77.3240, 'restaurant', 'Sector 18', cuisine='north_indian', recommended_dishes='Curries, Kebabs', menu_highlights='Starters, Curries, Breads'),
            poi('noi_pack_rest_04', 'Burma Burma Noida', 28.5672, 77.3252, 'restaurant', 'Sector 18', cuisine='burmese', recommended_dishes='Khao suey, Samosa soup', menu_highlights='Small plates, Mains, Dessert'),
            poi('noi_pack_rest_05', 'Lakshmi Coffee House', 28.5931, 77.3152, 'restaurant', 'Sector 29', cuisine='south_indian', recommended_dishes='Dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
        ],
    },
    {
        'key': 'mangaluru_locality', 'asset': 'locality_packs/mangaluru_locality.json', 'center_lat': 12.9141, 'center_lon': 74.8560,
        'radius_km': 18.0, 'cities': ['Mangaluru', 'Mangalore'], 'states': ['Karnataka'], 'tags': ['karnataka', 'coast', 'food'], 'priority': 84,
        'defaults': {'city': 'Mangaluru', 'state': 'Karnataka', 'aliases': ['Mangalore']},
        'points': [
            poi('mng_pack_rest_01', 'Hotel Janatha Deluxe', 12.8690, 74.8434, 'restaurant', 'Balmatta', cuisine='coastal', recommended_dishes='Chicken ghee roast, Neer dosa', menu_highlights='Breakfast combo, Curry, Seafood'),
            poi('mng_pack_rest_02', 'Narayan Restaurant', 12.9136, 74.8555, 'restaurant', 'Bunder', cuisine='south_indian', recommended_dishes='Goli baje, Buns, Coffee', menu_highlights='Breakfast combo, Snacks, Coffee'),
            poi('mng_pack_rest_03', 'Machali', 12.8865, 74.8412, 'restaurant', 'Kankanady', cuisine='coastal', recommended_dishes='Fish meals, Prawn fry', menu_highlights='Meals, Seafood, Curry'),
            poi('mng_pack_rest_04', 'Diesel Cafe', 12.8871, 74.8421, 'restaurant', 'Kankanady', cuisine='cafe', recommended_dishes='Coffee, Sandwiches', menu_highlights='Bakery, Coffee, Dessert'),
        ],
    },
    {
        'key': 'udupi_locality', 'asset': 'locality_packs/udupi_locality.json', 'center_lat': 13.3409, 'center_lon': 74.7421,
        'radius_km': 18.0, 'cities': ['Udupi'], 'states': ['Karnataka'], 'tags': ['karnataka', 'coast', 'pilgrimage'], 'priority': 82,
        'defaults': {'city': 'Udupi', 'state': 'Karnataka'},
        'points': [
            poi('udp_pack_rest_01', 'Mitra Samaj', 13.3402, 74.7434, 'restaurant', 'Temple Road', cuisine='south_indian', recommended_dishes='Masala dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('udp_pack_rest_02', 'Woodlands Restaurant', 13.3394, 74.7458, 'restaurant', 'Udupi', cuisine='south_indian', recommended_dishes='Meals, Idli, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('udp_pack_rest_03', 'Diana Restaurant', 13.3433, 74.7450, 'restaurant', 'Udupi', cuisine='multicuisine', recommended_dishes='Biryani, Meals', menu_highlights='Meals, Curry, Rice'),
            poi('udp_pack_rest_04', 'Malpe Sea Front Cafe', 13.3491, 74.6931, 'restaurant', 'Malpe', cuisine='coastal', recommended_dishes='Fish fry, Neer dosa', menu_highlights='Seafood, Curry, Dessert'),
        ],
    },
    {
        'key': 'coorg_locality', 'asset': 'locality_packs/coorg_locality.json', 'center_lat': 12.4244, 'center_lon': 75.7382,
        'radius_km': 26.0, 'cities': ['Madikeri', 'Coorg', 'Kodagu'], 'states': ['Karnataka'], 'tags': ['karnataka', 'hills', 'weekend'], 'priority': 84,
        'defaults': {'city': 'Madikeri', 'state': 'Karnataka', 'aliases': ['Coorg', 'Kodagu']},
        'points': [
            poi('crg_pack_rest_01', 'Coorg Cuisine', 12.4235, 75.7388, 'restaurant', 'Madikeri', cuisine='coorgi', recommended_dishes='Pandi curry, Akki roti', menu_highlights='Meals, Curry, Dessert'),
            poi('crg_pack_rest_02', 'Beans n Brews', 12.4256, 75.7398, 'restaurant', 'Madikeri', cuisine='cafe', recommended_dishes='Coffee, Sandwiches', menu_highlights='Bakery, Coffee, Dessert'),
            poi('crg_pack_rest_03', 'Raintree Restaurant', 12.3389, 75.8056, 'restaurant', 'Kushalnagar', cuisine='south_indian', recommended_dishes='Meals, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('crg_pack_rest_04', 'Raja Seat', 12.4248, 75.7381, 'tourist', 'Madikeri', type='viewpoint'),
        ],
    },
    {
        'key': 'chikkamagaluru_locality', 'asset': 'locality_packs/chikkamagaluru_locality.json', 'center_lat': 13.3153, 'center_lon': 75.7754,
        'radius_km': 22.0, 'cities': ['Chikkamagaluru', 'Chikmagalur'], 'states': ['Karnataka'], 'tags': ['karnataka', 'hills', 'coffee'], 'priority': 82,
        'defaults': {'city': 'Chikkamagaluru', 'state': 'Karnataka', 'aliases': ['Chikmagalur']},
        'points': [
            poi('ckm_pack_rest_01', 'Town Canteen', 13.3162, 75.7728, 'restaurant', 'Chikkamagaluru', cuisine='south_indian', recommended_dishes='Masala dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('ckm_pack_rest_02', 'Siri Cafe', 13.3171, 75.7712, 'restaurant', 'Chikkamagaluru', cuisine='cafe', recommended_dishes='Coffee, Sandwiches', menu_highlights='Bakery, Coffee, Dessert'),
            poi('ckm_pack_rest_03', 'The Estate Cafe', 13.3330, 75.7404, 'restaurant', 'Aldur Road', cuisine='multicuisine', recommended_dishes='Brunch, Pasta', menu_highlights='Breakfast combo, Mains, Dessert'),
            poi('ckm_pack_rest_04', 'Mullayanagiri Viewpoint', 13.3908, 75.7218, 'tourist', 'Mullayanagiri', type='viewpoint'),
        ],
    },
    {
        'key': 'sakleshpur_locality', 'asset': 'locality_packs/sakleshpur_locality.json', 'center_lat': 12.9416, 'center_lon': 75.7846,
        'radius_km': 18.0, 'cities': ['Sakleshpur'], 'states': ['Karnataka'], 'tags': ['karnataka', 'hills', 'weekend'], 'priority': 78,
        'defaults': {'city': 'Sakleshpur', 'state': 'Karnataka'},
        'points': [
            poi('skp_pack_rest_01', 'Hotel Southern Star', 12.9414, 75.7848, 'restaurant', 'Sakleshpur', cuisine='south_indian', recommended_dishes='Meals, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('skp_pack_rest_02', 'Fresh Bean Cafe', 12.9389, 75.7852, 'restaurant', 'Sakleshpur', cuisine='cafe', recommended_dishes='Coffee, Toast', menu_highlights='Bakery, Coffee, Dessert'),
            poi('skp_pack_rest_03', 'Nyritvilla View Cafe', 12.9458, 75.7649, 'restaurant', 'Hanbal Road', cuisine='cafe', recommended_dishes='Coffee, Maggi', menu_highlights='Snacks, Coffee, Dessert'),
            poi('skp_pack_rest_04', 'Manjarabad Fort', 12.9920, 75.7478, 'tourist', 'Sakleshpur', type='heritage'),
        ],
    },
    {
        'key': 'bandipur_kabini_locality', 'asset': 'locality_packs/bandipur_kabini_locality.json', 'center_lat': 11.9200, 'center_lon': 76.6500,
        'radius_km': 36.0, 'cities': ['Bandipur', 'Kabini', 'Nanjangud'], 'states': ['Karnataka'], 'tags': ['karnataka', 'wildlife', 'weekend'], 'priority': 80,
        'defaults': {'city': 'Kabini', 'state': 'Karnataka', 'aliases': ['Bandipur']},
        'points': [
            poi('kbd_pack_rest_01', 'The Serai Kabini', 11.9435, 76.4322, 'hotel', 'Kabini', star_rating='5', nightly_fare_inr='18000', phone='+918618111900', checkin='14:00', checkout='11:00'),
            poi('kbd_pack_rest_02', 'Bandipur Safari Lodge', 11.6581, 76.6297, 'hotel', 'Bandipur', star_rating='4', nightly_fare_inr='9000', phone='+918618111901', checkin='13:00', checkout='11:00'),
            poi('kbd_pack_rest_03', 'Kabini River Cafe', 11.9483, 76.4308, 'restaurant', 'Kabini', cuisine='multicuisine', recommended_dishes='Buffet lunch, Grill', menu_highlights='Meals, Grill, Dessert'),
            poi('kbd_pack_rest_04', 'Bandipur National Park Gate', 11.6585, 76.6290, 'tourist', 'Bandipur', type='wildlife'),
        ],
    },
    {
        'key': 'hampi_locality', 'asset': 'locality_packs/hampi_locality.json', 'center_lat': 15.3350, 'center_lon': 76.4600,
        'radius_km': 26.0, 'cities': ['Hampi', 'Hosapete', 'Hospet'], 'states': ['Karnataka'], 'tags': ['karnataka', 'heritage', 'weekend'], 'priority': 82,
        'defaults': {'city': 'Hampi', 'state': 'Karnataka', 'aliases': ['Hospet', 'Hosapete']},
        'points': [
            poi('hmp_pack_rest_01', 'Mango Tree Restaurant', 15.3385, 76.4604, 'restaurant', 'Hampi Bazaar', cuisine='multicuisine', recommended_dishes='Breakfast platter, Thali', menu_highlights='Breakfast combo, Meals, Dessert'),
            poi('hmp_pack_rest_02', 'Gopi Guest House Rooftop', 15.3358, 76.4598, 'restaurant', 'Hampi Bazaar', cuisine='cafe', recommended_dishes='Coffee, Pancakes', menu_highlights='Breakfast combo, Bakery, Coffee'),
            poi('hmp_pack_rest_03', 'Hyderabadi Biryani House Hospet', 15.2681, 76.3870, 'restaurant', 'Hosapete', cuisine='biryani', recommended_dishes='Chicken biryani', menu_highlights='Meals, Curry, Rice'),
            poi('hmp_pack_rest_04', 'Virupaksha Temple', 15.3352, 76.4602, 'tourist', 'Hampi', type='pilgrimage'),
        ],
    },
    {
        'key': 'badami_locality', 'asset': 'locality_packs/badami_locality.json', 'center_lat': 15.9149, 'center_lon': 75.6768,
        'radius_km': 24.0, 'cities': ['Badami', 'Aihole', 'Pattadakal'], 'states': ['Karnataka'], 'tags': ['karnataka', 'heritage'], 'priority': 78,
        'defaults': {'city': 'Badami', 'state': 'Karnataka'},
        'points': [
            poi('bdm_pack_rest_01', 'Hotel Mayura Chalukya', 15.9168, 75.6784, 'hotel', 'Badami', star_rating='3', nightly_fare_inr='3500', phone='+918618111902', checkin='12:00', checkout='11:00'),
            poi('bdm_pack_rest_02', 'Banashri Restaurant', 15.9147, 75.6762, 'restaurant', 'Badami', cuisine='north_karnataka', recommended_dishes='Jolada rotti, Ennegai', menu_highlights='Meals, Curry, Dessert'),
            poi('bdm_pack_rest_03', 'Aihole Heritage View', 15.9488, 75.8152, 'tourist', 'Aihole', type='heritage'),
            poi('bdm_pack_rest_04', 'Pattadakal Group of Monuments', 15.9497, 75.8145, 'tourist', 'Pattadakal', type='heritage'),
        ],
    },
    {
        'key': 'hassan_heritage_locality', 'asset': 'locality_packs/hassan_heritage_locality.json', 'center_lat': 13.0068, 'center_lon': 76.0965,
        'radius_km': 28.0, 'cities': ['Hassan', 'Belur', 'Halebidu'], 'states': ['Karnataka'], 'tags': ['karnataka', 'heritage'], 'priority': 80,
        'defaults': {'city': 'Hassan', 'state': 'Karnataka'},
        'points': [
            poi('hsn_pack_rest_01', 'Hoysala Village Resort', 13.0211, 76.1024, 'hotel', 'Hassan', star_rating='4', nightly_fare_inr='7800', phone='+918618111903', checkin='14:00', checkout='11:00'),
            poi('hsn_pack_rest_02', 'Hotel Suvarna Gate', 13.0078, 76.0990, 'restaurant', 'Hassan', cuisine='south_indian', recommended_dishes='Meals, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('hsn_pack_rest_03', 'Chennakesava Temple', 13.1638, 75.8650, 'tourist', 'Belur', type='heritage'),
            poi('hsn_pack_rest_04', 'Hoysaleswara Temple', 13.2147, 75.9917, 'tourist', 'Halebidu', type='heritage'),
        ],
    },
    {
        'key': 'gokarna_locality', 'asset': 'locality_packs/gokarna_locality.json', 'center_lat': 14.5479, 'center_lon': 74.3188,
        'radius_km': 20.0, 'cities': ['Gokarna'], 'states': ['Karnataka'], 'tags': ['karnataka', 'coast', 'beach'], 'priority': 80,
        'defaults': {'city': 'Gokarna', 'state': 'Karnataka'},
        'points': [
            poi('gok_pack_rest_01', 'Prema Restaurant', 14.5502, 74.3175, 'restaurant', 'Gokarna Main Beach', cuisine='coastal', recommended_dishes='Fish curry, Meals', menu_highlights='Meals, Seafood, Curry'),
            poi('gok_pack_rest_02', 'Namaste Cafe', 14.5313, 74.3162, 'restaurant', 'Om Beach', cuisine='cafe', recommended_dishes='Breakfast, Smoothies', menu_highlights='Breakfast combo, Coffee, Dessert'),
            poi('gok_pack_rest_03', 'Shree Shakti Cold Drinks', 14.5474, 74.3195, 'restaurant', 'Temple Road', cuisine='south_indian', recommended_dishes='Lassi, Snacks', menu_highlights='Snacks, Dessert, Drinks'),
            poi('gok_pack_rest_04', 'Om Beach Viewpoint', 14.5342, 74.3144, 'tourist', 'Gokarna', type='viewpoint'),
        ],
    },
    {
        'key': 'state_karnataka_corridor', 'asset': 'locality_packs/state_karnataka_corridor.json', 'center_lat': 13.1500, 'center_lon': 76.2000,
        'radius_km': 140.0, 'cities': ['Bengaluru', 'Mysuru', 'Hassan', 'Chikkamagaluru', 'Mangaluru'], 'states': ['Karnataka'], 'tags': ['karnataka', 'corridor', 'road-trip'], 'priority': 72,
        'defaults': {'city': 'Karnataka Corridor', 'state': 'Karnataka'},
        'points': [
            poi('ktk_corr_01', 'Kamat Lokaruchi', 12.8006, 77.3867, 'restaurant', 'Ramanagara', cuisine='south_indian', recommended_dishes='Breakfast buffet, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('ktk_corr_02', 'Empire Shivalli', 12.9145, 75.7873, 'restaurant', 'Sakleshpur Highway', cuisine='south_indian', recommended_dishes='Meals, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('ktk_corr_03', 'Hotel Apoorva Deluxe', 13.3411, 74.7429, 'restaurant', 'Udupi Highway', cuisine='south_indian', recommended_dishes='Meals, Snacks', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('ktk_corr_04', 'Sri Krishna Bhavan', 15.2811, 75.1062, 'restaurant', 'Hubballi Bypass', cuisine='north_karnataka', recommended_dishes='Jolada rotti meals', menu_highlights='Meals, Curry, Dessert'),
        ],
    },
]

KARNATAKA_EXPANDED_PACKS = [
    pack(
        key='nandi_hills_locality',
        center_lat=13.3702,
        center_lon=77.6835,
        radius_km=26.0,
        cities=['Nandi Hills', 'Chikkaballapur', 'Devanahalli'],
        states=['Karnataka'],
        tags=['karnataka', 'weekend', 'hills', 'outing'],
        priority=84,
        defaults={'city': 'Nandi Hills', 'state': 'Karnataka', 'aliases': ['Chikkaballapur']},
        points=[
            poi('ndi_rest_01', 'Nandi Upachar', 13.2598, 77.7162, 'restaurant', 'Devanahalli', cuisine='south_indian', recommended_dishes='Idli, Dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('ndi_hotel_01', 'Discovery Village Nandi Foothills', 13.3820, 77.6995, 'hotel', 'Nandi Foothills', star_rating='4', nightly_fare_inr='6800', checkin='13:00', checkout='11:00', facilities='Pool, Wi-Fi, Breakfast'),
            tour('ndi_tour_01', 'Nandi Hills Sunrise View', 13.3861, 77.6838, 'Nandi Hills', 'viewpoint', opening_hours='06:00-18:00', best_time='sunrise'),
            tour('ndi_tour_02', 'Bhoga Nandeeshwara Temple', 13.3991, 77.7043, 'Nandi', 'pilgrimage', opening_hours='07:00-20:00'),
            tour('ndi_tour_03', 'Skandagiri Base', 13.4241, 77.7076, 'Kalavara', 'trek', best_time='early_morning'),
            tour('ndi_tour_04', 'Chikkaballapur Town Market', 13.4342, 77.7315, 'Chikkaballapur', 'shopping', opening_hours='10:00-21:00'),
            poi('ndi_hosp_01', 'District Hospital Chikkaballapur', 13.4382, 77.7311, 'hospital', 'Chikkaballapur'),
            poi('ndi_fuel_01', 'IndianOil Devanahalli Highway', 13.2461, 77.7135, 'fuel', 'Devanahalli'),
            poi('ndi_repair_01', 'Bosch Car Service Devanahalli', 13.2446, 77.7078, 'repair', 'Devanahalli'),
        ],
    ),
    pack(
        key='mandya_srirangapatna_locality',
        center_lat=12.4142,
        center_lon=76.6892,
        radius_km=24.0,
        cities=['Srirangapatna', 'Mandya', 'Maddur'],
        states=['Karnataka'],
        tags=['karnataka', 'heritage', 'corridor', 'food'],
        priority=82,
        defaults={'city': 'Srirangapatna', 'state': 'Karnataka'},
        points=[
            poi('msp_rest_01', 'Ranganna Military Hotel', 12.4190, 76.6954, 'restaurant', 'Srirangapatna', cuisine='karnataka', recommended_dishes='Mutton meals, Ragi mudde', menu_highlights='Meals, Curry, Rice'),
            poi('msp_rest_02', "Maddur Tiffany's", 12.5827, 77.0437, 'restaurant', 'Maddur', cuisine='south_indian', recommended_dishes='Maddur vada, Coffee', menu_highlights='Breakfast combo, Snacks, Coffee'),
            poi('msp_hotel_01', 'Royal Orchid Brindavan Gardens', 12.4237, 76.5718, 'hotel', 'KRS', star_rating='4', nightly_fare_inr='7200', checkin='14:00', checkout='11:00', facilities='Pool, Wi-Fi, Breakfast'),
            tour('msp_tour_01', 'Ranganathittu Bird Sanctuary', 12.4259, 76.6587, 'Srirangapatna', 'wildlife', opening_hours='09:00-18:00'),
            tour('msp_tour_02', 'Daria Daulat Bagh', 12.4216, 76.6906, 'Srirangapatna', 'museum', opening_hours='08:30-17:30'),
            tour('msp_tour_03', 'Srirangapatna Fort', 12.4219, 76.6900, 'Srirangapatna', 'heritage', opening_hours='09:00-17:30'),
            tour('msp_tour_04', 'Mandya Market Circle', 12.5222, 76.8950, 'Mandya', 'shopping', opening_hours='10:00-21:00'),
            poi('msp_hosp_01', 'Cauvery Hospital Srirangapatna', 12.4201, 76.6909, 'hospital', 'Srirangapatna'),
            poi('msp_fuel_01', 'Bharat Petroleum KRS Road', 12.4302, 76.6508, 'fuel', 'Srirangapatna'),
        ],
    ),
    pack(
        key='shivamogga_jog_locality',
        center_lat=13.9299,
        center_lon=75.5681,
        radius_km=42.0,
        cities=['Shivamogga', 'Jog Falls', 'Sagara'],
        states=['Karnataka'],
        tags=['karnataka', 'waterfall', 'malnad', 'weekend'],
        priority=82,
        defaults={'city': 'Shivamogga', 'state': 'Karnataka'},
        points=[
            poi('smg_rest_01', 'Hotel Jewel Rock', 13.9323, 75.5688, 'restaurant', 'Shivamogga', cuisine='south_indian', recommended_dishes='Meals, Dosa, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('smg_hotel_01', 'Royal Orchid Central', 13.9247, 75.5660, 'hotel', 'Shivamogga', star_rating='4', nightly_fare_inr='5900', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
            tour('smg_tour_01', 'Shivappa Nayaka Palace Museum', 13.9308, 75.5682, 'Shivamogga', 'museum', opening_hours='10:00-17:30'),
            tour('smg_tour_02', 'Sakrebyle Elephant Camp', 13.8559, 75.6334, 'Sakrebyle', 'wildlife', opening_hours='08:30-17:00'),
            tour('smg_tour_03', 'Jog Falls Viewpoint', 14.2295, 74.8116, 'Jog Falls', 'waterfall', opening_hours='08:00-18:00'),
            tour('smg_tour_04', 'City Centre Mall Shivamogga', 13.9353, 75.5645, 'Shivamogga', 'shopping', opening_hours='10:00-22:00'),
            poi('smg_hosp_01', 'McGann Hospital', 13.9364, 75.5656, 'hospital', 'Shivamogga'),
            poi('smg_fuel_01', 'IndianOil BH Road', 13.9470, 75.5627, 'fuel', 'Shivamogga'),
            poi('smg_repair_01', 'Maruti Service Shivamogga', 13.9295, 75.5878, 'repair', 'Shivamogga'),
        ],
    ),
    pack(
        key='hubballi_dharwad_locality',
        center_lat=15.3647,
        center_lon=75.1240,
        radius_km=26.0,
        cities=['Hubballi', 'Dharwad'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'city', 'food'],
        priority=84,
        defaults={'city': 'Hubballi', 'state': 'Karnataka', 'aliases': ['Hubli']},
        points=[
            poi('hbl_rest_01', 'Basaveshwar Khanavali', 15.3618, 75.1249, 'restaurant', 'Hubballi', cuisine='north_karnataka', recommended_dishes='Jolada rotti meal, Ennegai', menu_highlights='Meals, Curry, Dessert'),
            poi('hbl_rest_02', 'Dharwad Vinayaka Bhel', 15.4581, 75.0078, 'restaurant', 'Dharwad', cuisine='snacks', recommended_dishes='Bhel, Dabeli, Juice', menu_highlights='Snacks, Dessert, Tea'),
            poi('hbl_hotel_01', 'The Denissons Hotel', 15.3502, 75.1348, 'hotel', 'Hubballi', star_rating='4', nightly_fare_inr='5600', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
            tour('hbl_tour_01', 'Unkal Lake', 15.3674, 75.1095, 'Hubballi', 'picnic', opening_hours='06:00-20:00'),
            tour('hbl_tour_02', 'Indira Gandhi Glass House', 15.3649, 75.1224, 'Hubballi', 'garden', opening_hours='09:00-20:00'),
            tour('hbl_tour_03', 'Urban Oasis Mall', 15.3494, 75.1184, 'Hubballi', 'shopping', opening_hours='10:00-22:00'),
            poi('hbl_hosp_01', 'KIMS Hubballi', 15.3642, 75.1242, 'hospital', 'Hubballi'),
            poi('hbl_fuel_01', 'Shell Gokul Road', 15.3693, 75.1398, 'fuel', 'Hubballi'),
            poi('hbl_repair_01', 'Bosch Car Service Hubballi', 15.3725, 75.1434, 'repair', 'Hubballi'),
        ],
    ),
    pack(
        key='belagavi_locality',
        center_lat=15.8497,
        center_lon=74.4977,
        radius_km=24.0,
        cities=['Belagavi', 'Belgaum'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'city', 'heritage'],
        priority=80,
        defaults={'city': 'Belagavi', 'state': 'Karnataka', 'aliases': ['Belgaum']},
        points=[
            poi('blg_rest_01', 'Niyaaz Restaurant', 15.8602, 74.4986, 'restaurant', 'Belagavi', cuisine='north_indian', recommended_dishes='Kebabs, Biryani', menu_highlights='Starters, Curry, Rice'),
            poi('blg_rest_02', 'Hotel Ramdev', 15.8548, 74.5012, 'restaurant', 'Belagavi', cuisine='south_indian', recommended_dishes='Meals, Dosa', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('blg_hotel_01', 'Fairfield by Marriott Belagavi', 15.8913, 74.5214, 'hotel', 'Belagavi', star_rating='5', nightly_fare_inr='6900', checkin='14:00', checkout='12:00', facilities='Pool, Wi-Fi, Breakfast'),
            tour('blg_tour_01', 'Belagavi Fort', 15.8540, 74.5194, 'Belagavi', 'fort', opening_hours='09:00-18:00'),
            tour('blg_tour_02', 'Kamal Basti', 15.8547, 74.5190, 'Belagavi', 'heritage', opening_hours='09:00-18:00'),
            tour('blg_tour_03', 'Khade Bazaar', 15.8531, 74.5019, 'Belagavi', 'shopping', opening_hours='10:00-21:00'),
            poi('blg_hosp_01', 'KLE Dr Prabhakar Kore Hospital', 15.8291, 74.5030, 'hospital', 'Belagavi'),
            poi('blg_fuel_01', 'IndianOil Nehru Nagar', 15.8737, 74.5175, 'fuel', 'Belagavi'),
            poi('blg_repair_01', 'TVS Service Belagavi', 15.8842, 74.5142, 'repair', 'Belagavi'),
        ],
    ),
    pack(
        key='vijayapura_locality',
        center_lat=16.8302,
        center_lon=75.7100,
        radius_km=26.0,
        cities=['Vijayapura', 'Bijapur'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'heritage', 'city'],
        priority=80,
        defaults={'city': 'Vijayapura', 'state': 'Karnataka', 'aliases': ['Bijapur']},
        points=[
            poi('vjp_rest_01', 'Madhuban Restaurant', 16.8305, 75.7088, 'restaurant', 'Vijayapura', cuisine='north_karnataka', recommended_dishes='Jolada rotti, Curry', menu_highlights='Meals, Curry, Dessert'),
            poi('vjp_hotel_01', 'Kyriad Vijayapura', 16.8535, 75.7142, 'hotel', 'Vijayapura', star_rating='4', nightly_fare_inr='5200', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
            tour('vjp_tour_01', 'Gol Gumbaz', 16.8302, 75.7353, 'Vijayapura', 'heritage', opening_hours='10:00-17:00'),
            tour('vjp_tour_02', 'Ibrahim Rauza', 16.8239, 75.7252, 'Vijayapura', 'heritage', opening_hours='09:00-17:30'),
            tour('vjp_tour_03', 'Archaeological Museum Vijayapura', 16.8290, 75.7343, 'Vijayapura', 'museum', opening_hours='10:00-17:00'),
            tour('vjp_tour_04', 'MG Road Market', 16.8276, 75.7183, 'Vijayapura', 'shopping', opening_hours='10:00-21:00'),
            poi('vjp_hosp_01', 'BLDEA Shri B M Patil Medical College Hospital', 16.8656, 75.6902, 'hospital', 'Vijayapura'),
            poi('vjp_fuel_01', 'HP Petrol Pump Vijayapura', 16.8374, 75.7128, 'fuel', 'Vijayapura'),
            poi('vjp_repair_01', 'Maruti Service Vijayapura', 16.8431, 75.7045, 'repair', 'Vijayapura'),
        ],
    ),
    pack(
        key='kalaburagi_locality',
        center_lat=17.3297,
        center_lon=76.8343,
        radius_km=24.0,
        cities=['Kalaburagi', 'Gulbarga'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'heritage', 'city'],
        priority=78,
        defaults={'city': 'Kalaburagi', 'state': 'Karnataka', 'aliases': ['Gulbarga']},
        points=[
            poi('klb_rest_01', 'Apoorva Family Restaurant', 17.3309, 76.8357, 'restaurant', 'Kalaburagi', cuisine='north_indian', recommended_dishes='Meals, Curries', menu_highlights='Meals, Curry, Dessert'),
            poi('klb_hotel_01', 'Hotel Heritage Inn', 17.3291, 76.8249, 'hotel', 'Kalaburagi', star_rating='3', nightly_fare_inr='3200', checkin='12:00', checkout='11:00', facilities='Wi-Fi, Parking'),
            tour('klb_tour_01', 'Kalaburagi Fort', 17.3290, 76.8358, 'Kalaburagi', 'fort', opening_hours='09:00-18:00'),
            tour('klb_tour_02', 'Khwaja Bande Nawaz Dargah', 17.3283, 76.8336, 'Kalaburagi', 'pilgrimage', opening_hours='06:00-21:00'),
            tour('klb_tour_03', 'Government Museum Kalaburagi', 17.3348, 76.8367, 'Kalaburagi', 'museum', opening_hours='10:00-17:00'),
            tour('klb_tour_04', 'Super Market Kalaburagi', 17.3316, 76.8332, 'Kalaburagi', 'shopping', opening_hours='10:00-21:00'),
            poi('klb_hosp_01', 'United Hospital Kalaburagi', 17.3432, 76.8326, 'hospital', 'Kalaburagi'),
            poi('klb_fuel_01', 'IndianOil Sedam Road', 17.3384, 76.8521, 'fuel', 'Kalaburagi'),
            poi('klb_repair_01', 'Bosch Car Service Kalaburagi', 17.3491, 76.8465, 'repair', 'Kalaburagi'),
        ],
    ),
    pack(
        key='bidar_locality',
        center_lat=17.9133,
        center_lon=77.5301,
        radius_km=22.0,
        cities=['Bidar'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'heritage', 'city'],
        priority=76,
        defaults={'city': 'Bidar', 'state': 'Karnataka'},
        points=[
            poi('bid_rest_01', 'Hotel Shiva International', 17.9151, 77.5271, 'restaurant', 'Bidar', cuisine='north_indian', recommended_dishes='Meals, Kebabs', menu_highlights='Meals, Curry, Dessert'),
            poi('bid_hotel_01', 'Hotel Sapna International', 17.9136, 77.5304, 'hotel', 'Bidar', star_rating='3', nightly_fare_inr='3000', checkin='12:00', checkout='11:00', facilities='Wi-Fi, Parking'),
            tour('bid_tour_01', 'Bidar Fort', 17.9116, 77.5312, 'Bidar', 'fort', opening_hours='09:00-17:30'),
            tour('bid_tour_02', 'Bahmani Tombs', 17.9338, 77.5072, 'Bidar', 'heritage', opening_hours='09:00-17:30'),
            tour('bid_tour_03', 'Gurudwara Nanak Jhira Sahib', 17.9172, 77.5175, 'Bidar', 'pilgrimage', opening_hours='05:00-21:00'),
            tour('bid_tour_04', 'Bidar Main Market', 17.9144, 77.5292, 'Bidar', 'shopping', opening_hours='10:00-21:00'),
            poi('bid_hosp_01', 'BRIMS Teaching Hospital', 17.9312, 77.5178, 'hospital', 'Bidar'),
            poi('bid_fuel_01', 'HP Petrol Pump Bidar', 17.9218, 77.5271, 'fuel', 'Bidar'),
            poi('bid_repair_01', 'Hero Service Bidar', 17.9194, 77.5376, 'repair', 'Bidar'),
        ],
    ),
    pack(
        key='davangere_chitradurga_locality',
        center_lat=14.4661,
        center_lon=75.9216,
        radius_km=36.0,
        cities=['Davangere', 'Chitradurga'],
        states=['Karnataka'],
        tags=['karnataka', 'central', 'road-trip', 'food'],
        priority=80,
        defaults={'city': 'Davangere', 'state': 'Karnataka'},
        points=[
            poi('dvc_rest_01', 'Sri Guru Kottureshwara Benne Dose', 14.4667, 75.9201, 'restaurant', 'Davangere', cuisine='south_indian', recommended_dishes='Benne dosa, Coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
            poi('dvc_hotel_01', 'Southern Star Davangere', 14.4683, 75.9155, 'hotel', 'Davangere', star_rating='4', nightly_fare_inr='4800', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
            tour('dvc_tour_01', 'Chitradurga Fort', 14.2267, 76.3987, 'Chitradurga', 'fort', opening_hours='09:00-17:30'),
            tour('dvc_tour_02', 'Archaeological Museum Chitradurga', 14.2306, 76.3979, 'Chitradurga', 'museum', opening_hours='10:00-17:00'),
            tour('dvc_tour_03', 'Davangere Market', 14.4662, 75.9237, 'Davangere', 'shopping', opening_hours='10:00-21:00'),
            tour('dvc_tour_04', 'Kunduvada Kere', 14.4794, 75.9286, 'Davangere', 'picnic', opening_hours='06:00-19:00'),
            poi('dvc_hosp_01', 'Bapuji Hospital', 14.4648, 75.9214, 'hospital', 'Davangere'),
            poi('dvc_fuel_01', 'IndianOil NH48 Davangere', 14.4748, 75.9081, 'fuel', 'Davangere'),
            poi('dvc_repair_01', 'Maruti Service Davangere', 14.4742, 75.9054, 'repair', 'Davangere'),
        ],
    ),
    pack(
        key='tumakuru_locality',
        center_lat=13.3409,
        center_lon=77.1010,
        radius_km=24.0,
        cities=['Tumakuru', 'Tumkur'],
        states=['Karnataka'],
        tags=['karnataka', 'central', 'weekend', 'temple'],
        priority=78,
        defaults={'city': 'Tumakuru', 'state': 'Karnataka', 'aliases': ['Tumkur']},
        points=[
            poi('tmk_rest_01', 'Shree Sagar Tumakuru', 13.3396, 77.1042, 'restaurant', 'Tumakuru', cuisine='south_indian', recommended_dishes='Breakfast combo, Meals', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('tmk_hotel_01', 'Bluemoon Grand', 13.3386, 77.1037, 'hotel', 'Tumakuru', star_rating='3', nightly_fare_inr='3400', checkin='13:00', checkout='11:00', facilities='Wi-Fi, Parking'),
            tour('tmk_tour_01', 'Devarayanadurga', 13.3739, 77.1182, 'Tumakuru', 'heritage', opening_hours='07:00-18:00'),
            tour('tmk_tour_02', 'Siddaganga Mutt', 13.3611, 77.0957, 'Tumakuru', 'pilgrimage', opening_hours='06:00-20:00'),
            tour('tmk_tour_03', 'Tumakuru Main Market', 13.3402, 77.1032, 'Tumakuru', 'shopping', opening_hours='10:00-21:00'),
            tour('tmk_tour_04', 'Namada Chilume', 13.4110, 77.1038, 'Tumakuru', 'picnic', opening_hours='08:00-17:30'),
            poi('tmk_hosp_01', 'Siddaganga Hospital', 13.3614, 77.0951, 'hospital', 'Tumakuru'),
            poi('tmk_fuel_01', 'Shell Tumakuru Bypass', 13.3538, 77.1234, 'fuel', 'Tumakuru'),
            poi('tmk_repair_01', 'TVS Service Tumakuru', 13.3374, 77.1195, 'repair', 'Tumakuru'),
        ],
    ),
    pack(
        key='ballari_locality',
        center_lat=15.1394,
        center_lon=76.9214,
        radius_km=22.0,
        cities=['Ballari', 'Bellary'],
        states=['Karnataka'],
        tags=['karnataka', 'north', 'heritage', 'city'],
        priority=74,
        defaults={'city': 'Ballari', 'state': 'Karnataka', 'aliases': ['Bellary']},
        points=[
            poi('blr2_rest_01', 'Savera Restaurant', 15.1443, 76.9241, 'restaurant', 'Ballari', cuisine='multicuisine', recommended_dishes='Meals, Biryani', menu_highlights='Meals, Curry, Rice'),
            poi('blr2_hotel_01', 'Hotel Royal Fort', 15.1454, 76.9215, 'hotel', 'Ballari', star_rating='3', nightly_fare_inr='3600', checkin='12:00', checkout='11:00', facilities='Wi-Fi, Parking'),
            tour('blr2_tour_01', 'Ballari Fort', 15.1484, 76.9154, 'Ballari', 'fort', opening_hours='08:00-18:00'),
            tour('blr2_tour_02', 'Kuntegudda Park', 15.1374, 76.9080, 'Ballari', 'picnic', opening_hours='06:00-19:00'),
            tour('blr2_tour_03', 'Ballari City Bazaar', 15.1440, 76.9235, 'Ballari', 'shopping', opening_hours='10:00-21:00'),
            tour('blr2_tour_04', 'Ballari Heritage Centre', 15.1468, 76.9198, 'Ballari', 'museum', opening_hours='10:00-17:00'),
            poi('blr2_hosp_01', 'VIMS Ballari', 15.1581, 76.9270, 'hospital', 'Ballari'),
            poi('blr2_fuel_01', 'IndianOil Parvathi Nagar', 15.1418, 76.9353, 'fuel', 'Ballari'),
            poi('blr2_repair_01', 'Maruti Service Ballari', 15.1316, 76.9410, 'repair', 'Ballari'),
        ],
    ),
    pack(
        key='karwar_dandeli_locality',
        center_lat=14.8180,
        center_lon=74.1220,
        radius_km=42.0,
        cities=['Karwar', 'Dandeli'],
        states=['Karnataka'],
        tags=['karnataka', 'coast', 'wildlife', 'weekend'],
        priority=80,
        defaults={'city': 'Karwar', 'state': 'Karnataka'},
        points=[
            poi('krw_rest_01', 'Amrut Restaurant', 14.8125, 74.1293, 'restaurant', 'Karwar', cuisine='coastal', recommended_dishes='Fish thali, Prawns', menu_highlights='Seafood, Meals, Curry'),
            poi('krw_hotel_01', 'Sterling Karwar', 14.8206, 74.1247, 'hotel', 'Karwar', star_rating='4', nightly_fare_inr='6100', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
            tour('krw_tour_01', 'Rabindranath Tagore Beach', 14.8116, 74.1208, 'Karwar', 'beach', opening_hours='06:00-20:00'),
            tour('krw_tour_02', 'Kali River Adventure Point', 15.2674, 74.6170, 'Dandeli', 'adventure', opening_hours='08:00-18:00'),
            tour('krw_tour_03', 'Syntheri Rocks', 15.3651, 74.5708, 'Dandeli', 'wildlife', opening_hours='08:00-17:00'),
            tour('krw_tour_04', 'Karwar Fish Market', 14.8137, 74.1243, 'Karwar', 'shopping', opening_hours='08:00-20:00'),
            poi('krw_hosp_01', 'District Hospital Karwar', 14.8108, 74.1250, 'hospital', 'Karwar'),
            poi('krw_fuel_01', 'HP Petrol Pump Karwar', 14.8238, 74.1345, 'fuel', 'Karwar'),
            poi('krw_repair_01', 'Bosch Service Karwar', 14.8261, 74.1411, 'repair', 'Karwar'),
        ],
    ),
    pack(
        key='sirsi_yana_locality',
        center_lat=14.6194,
        center_lon=74.8354,
        radius_km=34.0,
        cities=['Sirsi', 'Yana'],
        states=['Karnataka'],
        tags=['karnataka', 'malnad', 'weekend', 'nature'],
        priority=76,
        defaults={'city': 'Sirsi', 'state': 'Karnataka'},
        points=[
            poi('srs_rest_01', 'Madhuvana Garden Restaurant', 14.6197, 74.8401, 'restaurant', 'Sirsi', cuisine='north_karnataka', recommended_dishes='Jolada rotti meals', menu_highlights='Meals, Curry, Dessert'),
            poi('srs_hotel_01', 'Samrat Residency Sirsi', 14.6210, 74.8423, 'hotel', 'Sirsi', star_rating='3', nightly_fare_inr='2800', checkin='12:00', checkout='11:00', facilities='Wi-Fi, Parking'),
            tour('srs_tour_01', 'Marikamba Temple', 14.6214, 74.8452, 'Sirsi', 'pilgrimage', opening_hours='06:00-21:00'),
            tour('srs_tour_02', 'Yana Rocks', 14.5412, 74.6047, 'Yana', 'nature', opening_hours='07:00-18:00'),
            tour('srs_tour_03', 'Unchalli Falls', 14.6367, 74.8004, 'Sirsi', 'waterfall', opening_hours='08:00-17:30'),
            tour('srs_tour_04', 'Sirsi Town Market', 14.6203, 74.8441, 'Sirsi', 'shopping', opening_hours='10:00-21:00'),
            poi('srs_hosp_01', 'TSS Hospital Sirsi', 14.6208, 74.8425, 'hospital', 'Sirsi'),
            poi('srs_fuel_01', 'IndianOil Sirsi', 14.6266, 74.8507, 'fuel', 'Sirsi'),
            poi('srs_repair_01', 'Hero Service Sirsi', 14.6252, 74.8516, 'repair', 'Sirsi'),
        ],
    ),
    pack(
        key='north_karnataka_corridor',
        center_lat=15.3800,
        center_lon=75.6400,
        radius_km=135.0,
        cities=['Tumakuru', 'Chitradurga', 'Davangere', 'Hubballi', 'Belagavi', 'Vijayapura'],
        states=['Karnataka'],
        tags=['karnataka', 'corridor', 'north', 'road-trip'],
        priority=78,
        defaults={'city': 'North Karnataka Corridor', 'state': 'Karnataka'},
        points=[
            poi('nkc_rest_01', 'A2B Tumakuru Highway', 13.3042, 77.1110, 'restaurant', 'Tumakuru Highway', cuisine='south_indian', recommended_dishes='Breakfast combo, Coffee', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('nkc_rest_02', 'Sri Krishna Bhavan', 15.2811, 75.1062, 'restaurant', 'Hubballi Bypass', cuisine='north_karnataka', recommended_dishes='Jolada rotti meals', menu_highlights='Meals, Curry, Dessert'),
            poi('nkc_rest_03', 'Kamat Upachar Belagavi Highway', 15.5162, 74.9875, 'restaurant', 'Haveri Highway', cuisine='south_indian', recommended_dishes='Idli, Meals', menu_highlights='Breakfast combo, Meals, Coffee'),
            poi('nkc_hosp_01', 'SS Narayana Heart Centre Davangere', 14.4705, 75.9152, 'hospital', 'Davangere'),
            poi('nkc_fuel_01', 'IndianOil Chitradurga NH48', 14.2286, 76.4002, 'fuel', 'Chitradurga Highway'),
            poi('nkc_repair_01', 'TVS Service Hubballi Bypass', 15.3698, 75.1416, 'repair', 'Hubballi Bypass'),
            tour('nkc_tour_01', 'Chitradurga Fort Exit Stop', 14.2267, 76.3987, 'Chitradurga', 'heritage'),
            poi('nkc_hotel_01', 'Fortune Park Hubballi', 15.3627, 75.1168, 'hotel', 'Hubballi', star_rating='4', nightly_fare_inr='5600', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
        ],
    ),
    pack(
        key='coastal_karnataka_corridor',
        center_lat=14.0400,
        center_lon=74.3900,
        radius_km=120.0,
        cities=['Mangaluru', 'Udupi', 'Kundapura', 'Gokarna', 'Karwar'],
        states=['Karnataka'],
        tags=['karnataka', 'corridor', 'coast', 'road-trip'],
        priority=78,
        defaults={'city': 'Coastal Karnataka Corridor', 'state': 'Karnataka'},
        points=[
            poi('ckc_rest_01', 'Pai Tiffins', 12.9148, 74.8567, 'restaurant', 'Mangaluru', cuisine='south_indian', recommended_dishes='Buns, Goli baje', menu_highlights='Breakfast combo, Snacks, Coffee'),
            poi('ckc_rest_02', 'Diana Restaurant', 13.3433, 74.7450, 'restaurant', 'Udupi', cuisine='multicuisine', recommended_dishes='Meals, Biryani', menu_highlights='Meals, Curry, Rice'),
            poi('ckc_rest_03', 'Namaste Cafe', 14.5313, 74.3162, 'restaurant', 'Gokarna', cuisine='cafe', recommended_dishes='Breakfast, Smoothies', menu_highlights='Breakfast combo, Coffee, Dessert'),
            poi('ckc_hosp_01', 'KMC Hospital Mangaluru', 12.8841, 74.8428, 'hospital', 'Mangaluru'),
            poi('ckc_fuel_01', 'Shell NH66 Kundapura', 13.6204, 74.6952, 'fuel', 'Kundapura'),
            poi('ckc_repair_01', 'Bosch Service Udupi Highway', 13.3062, 74.7604, 'repair', 'Udupi Highway'),
            tour('ckc_tour_01', 'Kodi Beach Stop', 13.5064, 74.6908, 'Kundapura', 'beach'),
            poi('ckc_hotel_01', 'Sagar Kinara Beach Resort', 14.5475, 74.3172, 'hotel', 'Gokarna', star_rating='3', nightly_fare_inr='4200', checkin='13:00', checkout='11:00', facilities='Wi-Fi, Breakfast'),
        ],
    ),
]

PACK_SUPPLEMENTS = {
    'bengaluru_locality': [
        poi('blr_pack_rest_06', 'Smoke House Deli', 12.9715, 77.5958, 'restaurant', 'Lavelle Road', cuisine='continental', recommended_dishes='Pasta, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
        poi('blr_pack_rest_07', 'Rameshwaram Cafe', 12.9712, 77.6405, 'restaurant', 'Indiranagar', cuisine='south_indian', recommended_dishes='Ghee podi idli, Dosa', menu_highlights='Breakfast combo, Tiffin, Coffee'),
        poi('blr_pack_rest_08', 'Mavalli Tiffin Rooms Jayanagar', 12.9298, 77.5830, 'restaurant', 'Jayanagar', cuisine='south_indian', recommended_dishes='Meals, Rava idli', menu_highlights='Breakfast combo, Meals, Coffee'),
        poi('blr_pack_rest_09', 'Third Wave Coffee', 12.9358, 77.6247, 'restaurant', 'Koramangala', cuisine='cafe', recommended_dishes='Coffee, Sandwiches', menu_highlights='Bakery, Coffee, Dessert'),
        poi('blr_pack_rest_10', 'The Only Place', 12.9748, 77.6058, 'restaurant', 'Museum Road', cuisine='continental', recommended_dishes='Steak, Burger', menu_highlights='Appetizers, Mains, Dessert'),
    ],
    'mumbai_locality': [
        poi('mum_pack_rest_06', 'Candies', 19.0545, 72.8290, 'restaurant', 'Bandra West', cuisine='cafe', recommended_dishes='Sandwiches, Desserts', menu_highlights='Bakery, Coffee, Dessert'),
        poi('mum_pack_rest_07', 'Pali Village Cafe', 19.0610, 72.8306, 'restaurant', 'Bandra West', cuisine='multicuisine', recommended_dishes='Brunch, Pasta', menu_highlights='Breakfast combo, Mains, Dessert'),
        poi('mum_pack_rest_08', 'Prakash Shakahari Upahar Kendra', 19.0289, 72.8570, 'restaurant', 'Dadar', cuisine='maharashtrian', recommended_dishes='Sabudana khichdi, Thalipeeth', menu_highlights='Breakfast combo, Snacks, Tea'),
        poi('mum_pack_rest_09', 'Mahesh Lunch Home', 18.9298, 72.8330, 'restaurant', 'Fort', cuisine='seafood', recommended_dishes='Crab, Fish curry', menu_highlights='Seafood, Curry, Dessert'),
        poi('mum_pack_rest_10', 'Bombay Canteen', 19.0030, 72.8270, 'restaurant', 'Lower Parel', cuisine='indian', recommended_dishes='Regional tasting menu', menu_highlights='Small plates, Mains, Dessert'),
    ],
    'pune_locality': [
        poi('pun_pack_rest_06', 'Irani Cafe Deccan', 18.5174, 73.8413, 'restaurant', 'Deccan', cuisine='cafe', recommended_dishes='Bun maska, Chai', menu_highlights='Breakfast combo, Bakery, Tea'),
        poi('pun_pack_rest_07', 'Marz-O-Rin', 18.5201, 73.8789, 'restaurant', 'Camp', cuisine='cafe', recommended_dishes='Cheese sandwiches', menu_highlights='Breakfast combo, Snacks, Coffee'),
        poi('pun_pack_rest_08', 'Kayani Bakery', 18.5208, 73.8770, 'restaurant', 'Camp', cuisine='bakery', recommended_dishes='Shrewsbury biscuits', menu_highlights='Bakery, Snacks, Tea'),
        poi('pun_pack_rest_09', 'Le Plaisir', 18.5155, 73.8378, 'restaurant', 'Deccan', cuisine='continental', recommended_dishes='Brunch, Pasta', menu_highlights='Breakfast combo, Mains, Dessert'),
        poi('pun_pack_rest_10', 'Chitale Bandhu Deccan', 18.5134, 73.8419, 'restaurant', 'Deccan', cuisine='snacks', recommended_dishes='Bakharwadi, Sweets', menu_highlights='Snacks, Dessert, Tea'),
    ],
    'hyderabad_locality': [
        poi('hyd_pack_rest_06', 'Sarvi Restaurant', 17.4140, 78.4622, 'restaurant', 'Banjara Hills', cuisine='hyderabadi', recommended_dishes='Mutton biryani, Kebabs', menu_highlights='Biryani, Starters, Curry'),
        poi('hyd_pack_rest_07', 'Roastery Coffee House', 17.4309, 78.4097, 'restaurant', 'Banjara Hills', cuisine='cafe', recommended_dishes='Coffee, Desserts', menu_highlights='Bakery, Coffee, Dessert'),
        poi('hyd_pack_rest_08', 'Rayalaseema Ruchulu', 17.4192, 78.4482, 'restaurant', 'Jubilee Hills', cuisine='andhra', recommended_dishes='Ragi sangati, Chicken fry', menu_highlights='Meals, Curry, Rice'),
        poi('hyd_pack_rest_09', 'Tatva', 17.4397, 78.3698, 'restaurant', 'Hitech City', cuisine='north_indian', recommended_dishes='Kebabs, Curries', menu_highlights='Starters, Curries, Breads'),
        poi('hyd_pack_rest_10', 'Concu', 17.4318, 78.4126, 'restaurant', 'Jubilee Hills', cuisine='bakery', recommended_dishes='Croissants, Cheesecake', menu_highlights='Bakery, Coffee, Dessert'),
    ],
    'delhi_locality': [
        poi('del_pack_rest_06', 'Khan Chacha', 28.5990, 77.2273, 'restaurant', 'Khan Market', cuisine='north_indian', recommended_dishes='Kebab rolls', menu_highlights='Snacks, Wraps, Tea'),
        poi('del_pack_rest_07', 'Moolchand Paratha', 28.5738, 77.2369, 'restaurant', 'Defence Colony', cuisine='north_indian', recommended_dishes='Parathas, Tea', menu_highlights='Breakfast combo, Snacks, Tea'),
        poi('del_pack_rest_08', 'Sita Ram Diwan Chand', 28.6421, 77.2185, 'restaurant', 'Paharganj', cuisine='north_indian', recommended_dishes='Chole bhature', menu_highlights='Breakfast combo, Snacks, Tea'),
        poi('del_pack_rest_09', 'Juggernaut', 28.6316, 77.2209, 'restaurant', 'Connaught Place', cuisine='south_indian', recommended_dishes='Mini tiffin, Filter coffee', menu_highlights='Breakfast combo, Tiffin, Coffee'),
        poi('del_pack_rest_10', 'Diggin', 28.5937, 77.2259, 'restaurant', 'Lodhi Colony', cuisine='continental', recommended_dishes='Pasta, Desserts', menu_highlights='Breakfast combo, Mains, Dessert'),
    ],
}

KARNATAKA_SUPPLEMENTS = {
    'bengaluru_locality': [
        poi('blr_pack_hotel_11', 'The Chancery Pavilion', 12.9612, 77.5993, 'hotel', 'Residency Road', star_rating='5', nightly_fare_inr='7600', checkin='14:00', checkout='12:00', facilities='Wi-Fi, Pool, Breakfast'),
        tour('blr_pack_tour_11', 'Bangalore Palace', 12.9987, 77.5920, 'Bengaluru', 'palace', opening_hours='10:00-17:30'),
        tour('blr_pack_tour_12', 'Visvesvaraya Industrial and Technological Museum', 12.9760, 77.5950, 'Cubbon Park', 'museum', opening_hours='10:00-18:00'),
        tour('blr_pack_tour_13', 'Commercial Street', 12.9826, 77.6089, 'Shivajinagar', 'shopping', opening_hours='10:00-21:00'),
        poi('blr_pack_hosp_11', 'Fortis Hospital Cunningham Road', 12.9864, 77.5929, 'hospital', 'Cunningham Road'),
        poi('blr_pack_fuel_11', 'Shell Koramangala', 12.9347, 77.6132, 'fuel', 'Koramangala'),
        poi('blr_pack_repair_11', 'Bosch Car Service Koramangala', 12.9294, 77.6248, 'repair', 'Koramangala'),
    ],
    'mysuru_locality': [
        poi('mys_pack_hotel_05', 'Lalitha Mahal Palace Hotel', 12.2781, 76.6608, 'hotel', 'Mysuru', star_rating='5', nightly_fare_inr='8200', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Heritage stay'),
        tour('mys_pack_tour_05', 'Jaganmohan Palace Art Gallery', 12.3057, 76.6525, 'Mysuru', 'palace', opening_hours='10:00-17:30'),
        tour('mys_pack_tour_06', 'Regional Museum of Natural History', 12.2810, 76.6530, 'Mysuru', 'museum', opening_hours='10:00-17:30'),
        tour('mys_pack_tour_07', 'Devaraja Market', 12.3083, 76.6509, 'Mysuru', 'shopping', opening_hours='08:00-21:00'),
        poi('mys_pack_hosp_05', 'Apollo BGS Hospital Mysuru', 12.2962, 76.6649, 'hospital', 'Mysuru'),
        poi('mys_pack_fuel_05', 'Shell Mysuru Ring Road', 12.3170, 76.6322, 'fuel', 'Mysuru'),
        poi('mys_pack_repair_05', 'Maruti Service Mysuru', 12.3152, 76.6418, 'repair', 'Mysuru'),
    ],
    'mangaluru_locality': [
        poi('mng_pack_hotel_05', 'The Ocean Pearl', 12.8810, 74.8417, 'hotel', 'Mangaluru', star_rating='4', nightly_fare_inr='6400', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Parking'),
        tour('mng_pack_tour_05', 'Sultan Battery', 12.8735, 74.8384, 'Mangaluru', 'heritage', opening_hours='08:00-18:00'),
        tour('mng_pack_tour_06', 'Aloyseum', 12.8708, 74.8387, 'Mangaluru', 'museum', opening_hours='09:30-17:30'),
        tour('mng_pack_tour_07', 'City Centre Mall', 12.8847, 74.8426, 'Mangaluru', 'shopping', opening_hours='10:00-22:00'),
        poi('mng_pack_hosp_05', 'A J Hospital', 12.8848, 74.8420, 'hospital', 'Mangaluru'),
        poi('mng_pack_fuel_05', 'IndianOil Kankanady', 12.8888, 74.8456, 'fuel', 'Mangaluru'),
    ],
    'udupi_locality': [
        poi('udp_pack_hotel_05', 'Paradise Isle Beach Resort', 13.3473, 74.6934, 'hotel', 'Malpe', star_rating='4', nightly_fare_inr='5600', checkin='13:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Pool'),
        tour('udp_pack_tour_05', 'Sri Krishna Temple', 13.3409, 74.7421, 'Udupi', 'pilgrimage', opening_hours='05:00-21:00'),
        tour('udp_pack_tour_06', 'Hasta Shilpa Heritage Village', 13.3496, 74.7692, 'Udupi', 'museum', opening_hours='10:00-18:00'),
        tour('udp_pack_tour_07', 'Malpe Beach Street', 13.3490, 74.6925, 'Malpe', 'shopping', opening_hours='10:00-21:00'),
        poi('udp_pack_hosp_05', 'Dr TMA Pai Hospital', 13.3405, 74.7480, 'hospital', 'Udupi'),
        poi('udp_pack_fuel_05', 'HP Petrol Pump Udupi', 13.3372, 74.7521, 'fuel', 'Udupi'),
    ],
    'coorg_locality': [
        poi('crg_pack_hotel_05', 'Club Mahindra Madikeri', 12.4431, 75.7705, 'hotel', 'Madikeri', star_rating='4', nightly_fare_inr='8900', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Activities'),
        tour('crg_pack_tour_05', 'Abbey Falls', 12.4487, 75.7201, 'Madikeri', 'waterfall', opening_hours='09:00-17:00'),
        tour('crg_pack_tour_06', 'Government Museum Madikeri', 12.4246, 75.7395, 'Madikeri', 'museum', opening_hours='10:00-17:30'),
        tour('crg_pack_tour_07', 'Coorg Spice Market', 12.4240, 75.7390, 'Madikeri', 'shopping', opening_hours='09:00-20:00'),
        poi('crg_pack_hosp_05', 'District Hospital Madikeri', 12.4227, 75.7420, 'hospital', 'Madikeri'),
    ],
    'chikkamagaluru_locality': [
        poi('ckm_pack_hotel_05', 'Gateway Chikmagalur', 13.3278, 75.7804, 'hotel', 'Chikkamagaluru', star_rating='5', nightly_fare_inr='9400', checkin='14:00', checkout='12:00', facilities='Wi-Fi, Breakfast, Pool'),
        tour('ckm_pack_tour_05', 'Coffee Museum', 13.3187, 75.7739, 'Chikkamagaluru', 'museum', opening_hours='10:00-17:00'),
        tour('ckm_pack_tour_06', 'MG Road Market', 13.3161, 75.7726, 'Chikkamagaluru', 'shopping', opening_hours='10:00-21:00'),
        poi('ckm_pack_hosp_05', 'Apex Hospital Chikkamagaluru', 13.3209, 75.7724, 'hospital', 'Chikkamagaluru'),
        poi('ckm_pack_fuel_05', 'IndianOil Chikkamagaluru', 13.3192, 75.7844, 'fuel', 'Chikkamagaluru'),
    ],
    'hampi_locality': [
        poi('hmp_pack_hotel_05', 'Evolve Back Hampi', 15.2434, 76.3901, 'hotel', 'Kamalapura', star_rating='5', nightly_fare_inr='14500', checkin='14:00', checkout='11:00', facilities='Wi-Fi, Pool, Breakfast'),
        tour('hmp_pack_tour_05', 'Vittala Temple', 15.3354, 76.4685, 'Hampi', 'heritage', opening_hours='08:30-17:30'),
        tour('hmp_pack_tour_06', 'Lotus Mahal', 15.3277, 76.4584, 'Hampi', 'palace', opening_hours='08:30-17:30'),
        tour('hmp_pack_tour_07', 'Archaeological Museum Kamalapura', 15.3169, 76.4745, 'Kamalapura', 'museum', opening_hours='10:00-17:00'),
        tour('hmp_pack_tour_08', 'Hampi Bazaar', 15.3360, 76.4607, 'Hampi', 'shopping', opening_hours='09:00-20:00'),
        poi('hmp_pack_hosp_05', 'Vijayanagara Institute of Medical Sciences', 15.2680, 76.3872, 'hospital', 'Hosapete'),
    ],
    'badami_locality': [
        tour('bdm_pack_tour_05', 'Badami Cave Temples', 15.9173, 75.6850, 'Badami', 'heritage', opening_hours='09:00-17:30'),
        tour('bdm_pack_tour_06', 'Badami Archaeological Museum', 15.9185, 75.6842, 'Badami', 'museum', opening_hours='10:00-17:00'),
        tour('bdm_pack_tour_07', 'Badami Bazaar', 15.9141, 75.6786, 'Badami', 'shopping', opening_hours='10:00-20:00'),
        poi('bdm_pack_hosp_05', 'Government Hospital Badami', 15.9158, 75.6766, 'hospital', 'Badami'),
        poi('bdm_pack_fuel_05', 'IndianOil Badami', 15.9195, 75.6742, 'fuel', 'Badami'),
    ],
    'hassan_heritage_locality': [
        tour('hsn_pack_tour_05', 'Hassan District Museum', 13.0061, 76.1008, 'Hassan', 'museum', opening_hours='10:00-17:00'),
        tour('hsn_pack_tour_06', 'Hassan City Market', 13.0053, 76.1004, 'Hassan', 'shopping', opening_hours='10:00-21:00'),
        poi('hsn_pack_hosp_05', 'Hassan Institute of Medical Sciences', 13.0028, 76.1042, 'hospital', 'Hassan'),
        poi('hsn_pack_fuel_05', 'Bharat Petroleum Hassan', 13.0104, 76.1032, 'fuel', 'Hassan'),
    ],
    'gokarna_locality': [
        poi('gok_pack_hotel_05', 'Kahani Paradise', 14.5297, 74.3197, 'hotel', 'Gokarna', star_rating='4', nightly_fare_inr='6400', checkin='13:00', checkout='11:00', facilities='Wi-Fi, Breakfast, Pool'),
        tour('gok_pack_tour_05', 'Mahabaleshwar Temple', 14.5485, 74.3193, 'Gokarna', 'pilgrimage', opening_hours='06:00-21:00'),
        tour('gok_pack_tour_06', 'Gokarna Beach Market', 14.5479, 74.3185, 'Gokarna', 'shopping', opening_hours='10:00-21:00'),
        poi('gok_pack_hosp_05', 'Government Hospital Gokarna', 14.5511, 74.3198, 'hospital', 'Gokarna'),
        poi('gok_pack_fuel_05', 'HP Petrol Pump Gokarna Road', 14.5361, 74.3222, 'fuel', 'Gokarna'),
    ],
}

KARNATAKA_PACK_KEYS = [
    'bengaluru_locality',
    'bengaluru_mysuru_corridor',
    'mysuru_locality',
    'nandi_hills_locality',
    'mandya_srirangapatna_locality',
    'tumakuru_locality',
    'coorg_locality',
    'chikkamagaluru_locality',
    'sakleshpur_locality',
    'bandipur_kabini_locality',
    'hassan_heritage_locality',
    'shivamogga_jog_locality',
    'davangere_chitradurga_locality',
    'hubballi_dharwad_locality',
    'belagavi_locality',
    'vijayapura_locality',
    'kalaburagi_locality',
    'bidar_locality',
    'ballari_locality',
    'mangaluru_locality',
    'udupi_locality',
    'karwar_dandeli_locality',
    'sirsi_yana_locality',
    'gokarna_locality',
    'hampi_locality',
    'badami_locality',
    'state_karnataka_corridor',
    'north_karnataka_corridor',
    'coastal_karnataka_corridor',
]

BUNDLE_GROUPS = {
    'metro_ncr': ['delhi_locality', 'gurugram_locality', 'noida_locality', 'delhi_jaipur_corridor'],
    'metro_bengaluru': ['bengaluru_locality', 'bengaluru_mysuru_corridor', 'mysuru_locality'],
    'metro_mumbai': ['mumbai_locality', 'mumbai_pune_corridor'],
    'metro_pune': ['pune_locality', 'mumbai_pune_corridor'],
    'metro_hyderabad': ['hyderabad_locality'],
    'state_karnataka': KARNATAKA_PACK_KEYS,
    'region_karnataka_hills': ['nandi_hills_locality', 'coorg_locality', 'chikkamagaluru_locality', 'sakleshpur_locality', 'shivamogga_jog_locality', 'bandipur_kabini_locality'],
    'region_karnataka_heritage': ['mandya_srirangapatna_locality', 'hassan_heritage_locality', 'hampi_locality', 'badami_locality', 'vijayapura_locality', 'kalaburagi_locality', 'bidar_locality', 'ballari_locality'],
    'region_karnataka_coast': ['mangaluru_locality', 'udupi_locality', 'gokarna_locality', 'karwar_dandeli_locality', 'sirsi_yana_locality', 'coastal_karnataka_corridor'],
    'region_karnataka_north': ['tumakuru_locality', 'davangere_chitradurga_locality', 'hubballi_dharwad_locality', 'belagavi_locality', 'vijayapura_locality', 'kalaburagi_locality', 'bidar_locality', 'ballari_locality', 'north_karnataka_corridor'],
    'state_maharashtra': ['mumbai_locality', 'mumbai_pune_corridor', 'pune_locality', 'nagpur_locality'],
    'state_telangana': ['hyderabad_locality'],
    'state_kerala': ['kochi_locality', 'kochi_munnar_corridor'],
    'state_tamil_nadu': ['chennai_locality', 'chennai_pondicherry_corridor', 'coimbatore_locality'],
}

ALL_PACKS = PACKS + ADDITIONAL_PACKS + KARNATAKA_EXPANDED_PACKS


def materialize_pack(pack):
    defaults = pack['defaults']
    rows = []
    for row in list(pack['points']) + PACK_SUPPLEMENTS.get(pack['key'], []) + KARNATAKA_SUPPLEMENTS.get(pack['key'], []):
        item = dict(row)
        item['city'] = defaults.get('city', '')
        item['state'] = defaults.get('state', '')
        item['locality'] = item.get('area', '')
        aliases = defaults.get('aliases')
        if aliases:
            item['aliases'] = aliases
        rows.append(item)
    return rows


def write_bundles(manifest):
    bundle_index = {
        'version': 1,
        'generated_at': manifest['generated_at'],
        'bundles': [],
    }
    pack_by_key = {pack['key']: pack for pack in manifest['packs']}
    for bundle_name, keys in BUNDLE_GROUPS.items():
        bundle_dir = BUNDLE_ROOT / bundle_name
        bundle_dir.mkdir(parents=True, exist_ok=True)
        bundle_manifest = {
            'version': 1,
            'generated_at': manifest['generated_at'],
            'packs': [],
        }
        for key in keys:
            pack = pack_by_key.get(key)
            if not pack:
                continue
            source_file = ROOT / Path(pack['asset']).name
            target_file = bundle_dir / Path(pack['asset']).name
            target_file.write_text(source_file.read_text())
            bundle_manifest['packs'].append({
                k: pack[k]
                for k in ('key', 'asset', 'center_lat', 'center_lon', 'radius_km', 'cities', 'states', 'tags', 'priority', 'record_count')
            })
        (bundle_dir / 'index.json').write_text(json.dumps(bundle_manifest, ensure_ascii=True, indent=2) + '\n')
        bundle_index['bundles'].append({
            'name': bundle_name,
            'pack_count': len(bundle_manifest['packs']),
            'target_dir': bundle_name,
        })
    (BUNDLE_ROOT / 'index.json').write_text(json.dumps(bundle_index, ensure_ascii=True, indent=2) + '\n')


def write():
    manifest = {
        'version': 1,
        'generated_at': datetime.now(timezone.utc).isoformat(),
        'packs': [],
    }
    for pack in ALL_PACKS:
        rows = materialize_pack(pack)
        target = ROOT / Path(pack['asset']).name
        target.write_text(json.dumps(rows, ensure_ascii=True, indent=2) + '\n')
        manifest['packs'].append({
            'key': pack['key'],
            'asset': pack['asset'],
            'center_lat': pack['center_lat'],
            'center_lon': pack['center_lon'],
            'radius_km': pack['radius_km'],
            'cities': pack['cities'],
            'states': pack['states'],
            'tags': pack['tags'],
            'priority': pack['priority'],
            'record_count': len(rows),
        })
    (ROOT / 'index.json').write_text(json.dumps(manifest, ensure_ascii=True, indent=2) + '\n')
    write_bundles(manifest)
    print(f'wrote {len(ALL_PACKS)} packs to {ROOT} and bundles to {BUNDLE_ROOT}')


if __name__ == '__main__':
    write()
