from __future__ import annotations

import json
from pathlib import Path
from datetime import datetime, timezone

ROOT = Path(__file__).resolve().parents[1] / 'android' / 'app' / 'src' / 'main' / 'assets' / 'locality_packs'
ROOT.mkdir(parents=True, exist_ok=True)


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


def materialize_pack(pack):
    defaults = pack['defaults']
    rows = []
    for row in pack['points']:
        item = dict(row)
        item['city'] = defaults.get('city', '')
        item['state'] = defaults.get('state', '')
        item['locality'] = item.get('area', '')
        aliases = defaults.get('aliases')
        if aliases:
            item['aliases'] = aliases
        rows.append(item)
    return rows


def write():
    manifest = {
        'version': 1,
        'generated_at': datetime.now(timezone.utc).isoformat(),
        'packs': [],
    }
    for pack in PACKS:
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
    print(f'wrote {len(PACKS)} packs to {ROOT}')


if __name__ == '__main__':
    write()
