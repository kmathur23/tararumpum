# Offline Pack Bundles

The Android app supports two offline POI sources:

- bundled asset packs in `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/locality_packs`
- downloaded bundle directories scanned at runtime from the app files area:
  - `filesDir/offline_packs`
  - `externalFilesDir/offline_packs`

## Bundle layout

Each bundle is a directory containing:

- `index.json`
- one or more pack JSON files referenced by `index.json`

Example:

```text
offline_packs/
  metro_ncr/
    index.json
    delhi_locality.json
    gurugram_locality.json
    noida_locality.json
```

## `index.json` format

```json
{
  "version": 1,
  "generated_at": "2026-02-28T00:00:00Z",
  "packs": [
    {
      "key": "delhi_locality",
      "asset": "locality_packs/delhi_locality.json",
      "center_lat": 28.6139,
      "center_lon": 77.2090,
      "radius_km": 18.0,
      "cities": ["Delhi", "New Delhi"],
      "states": ["Delhi", "NCT of Delhi"],
      "tags": ["metro", "ncr"],
      "priority": 90,
      "record_count": 10
    }
  ]
}
```

Notes:

- `asset` should point to the pack filename. The loader accepts:
  - the exact manifest path
  - the basename only
  - `locality_packs/<basename>`
- `record_count` is metadata only.
- The app deduplicates POIs after loading packs.

## Generator

Use the generator to rebuild bundled assets and downloadable bundles:

```bash
python3 /Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/scripts/build_locality_packs.py
```

Current generated outputs:

- bundled asset manifest:
  `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/locality_packs/index.json`
- downloadable bundle root:
  `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/offline_pack_bundles`

## Runtime behavior

- `OfflinePoiIndex.queryNear(...)` hot-loads nearby locality packs.
- `OfflinePoiIndex.queryAlongRoute(...)` hot-loads corridor-relevant packs.
- `OfflinePoiIndex.preloadFor(...)` can be used after geocoding or after a precise location fix to warm the relevant packs before retrieval.
