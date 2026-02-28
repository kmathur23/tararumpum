# Karnataka Baseline Pack

## Scope
Android-native, offline-first Karnataka POI pack for itinerary grounding and search.

Covers:
- restaurants
- hotels / stays
- attractions
- transit POIs
- key amenities

## Storage design
- Primary store: `Room` database in `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackDatabase.kt`
- POI source of truth: `karnataka_poi`
- Alias table: `karnataka_poi_alias`
- Pack metadata: `karnataka_pack_metadata`
- Builder checkpoints: `karnataka_pack_checkpoint`
- Build stats: `karnataka_pack_stats`
- Search index: manual SQLite `FTS5` virtual table `karnataka_poi_fts`

## Main files
- Entities/DAO:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackEntities.kt`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackDao.kt`
- DB + FTS5 setup:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackDatabase.kt`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/Fts5Indexer.kt`
- Installer/downloader:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackInstaller.kt`
- Search:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/PoiSearchService.kt`
- Optional builder/update path:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackBuilder.kt`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackRepository.kt`
- Boundary / taxonomy / aliases / tiles:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/karnataka/karnataka_boundary.geojson`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/karnataka/karnataka_taxonomy.json`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/karnataka/karnataka_aliases.json`
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/assets/karnataka/karnataka_district_tiles.json`

## Prebuilt pack flow
Recommended mode:
1. Host a signed/versioned Karnataka pack manifest (`pack_version.json`) and data artifact on your CDN.
2. Call `KarnatakaPackRepository.installFromManifest(...)`.
3. The installer:
   - downloads manifest
   - downloads pack file
   - verifies SHA-256 checksum
   - installs atomically
   - updates pack metadata

Supported pack formats:
- `sqlite`
- `sqlite-gzip`
- `jsonl`
- `jsonl-gzip`

## Local publisher output
The repository now includes a Kotlin publisher utility:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/main/java/com/tararumpum/mobile/data/karnataka/KarnatakaPackPublisher.kt`

Generated local distribution output:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/karnataka_pack_dist/pack_version.json`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/karnataka_pack_dist/karnataka-baseline-v1.jsonl.gz`

This output is ready to place behind a CDN or static host. The current `data_url` in `pack_version.json` is a sibling file name, so for production hosting either:
- host both files in the same directory and rewrite `data_url` to the final absolute URL, or
- keep the same relative layout behind your static origin.

## Bundled baseline mode
For immediate offline coverage without CDN:
- call `KarnatakaPackRepository.installBundledBaseline()`
- this imports the existing Karnataka locality pack assets into the Room/FTS5 store

## On-device builder/update mode
Optional dev/admin path:
- schedule `KarnatakaPackRepository.scheduleBackgroundRefresh()`
- or schedule `KarnatakaPackRepository.schedulePeriodicRefresh()`
- runs `KarnatakaPackBuildWorker` via WorkManager
- uses:
  - Overpass chunked by Karnataka tiles
  - optional Wikidata enrichment
  - checkpoint table for resumable progress
  - incremental `newer:`-style refresh when prior sync metadata exists

## Search behavior
`PoiSearchService` supports:
- text search with FTS5
- geo prefilter via `geo_cell`
- radius filtering with haversine
- type/subtype/city/district filters
- simple veg/budget flags
- bounded LRU response cache

Scoring combines:
- text relevance
- geo proximity
- popularity
- diversity penalty

## Validation
Use:
- `KarnatakaPackRepository.validate()`
- `validateDetailed(...)`

Checks:
- POI centroid inside Karnataka boundary
- counts by city and district
- pack totals

## Licensing / attribution
Store and surface:
- `source`
- `source_ref`
- `license`
- `last_updated`

Default baseline attribution:
- OpenStreetMap contributors (ODbL)
- Wikidata (CC0)
- app-curated metadata

## Source notes
Recommended live/update sources for Karnataka-first packs:
- OpenStreetMap / Overpass for canonical POIs and amenities
- Wikidata entity enrichment where `wikidata=*` tags exist
- Karnataka tourism or government open-data catalogs for curated monuments/museums where stable machine-readable feeds are available

## Current limitations
- The on-device builder uses coarse Karnataka tiles, not a final district-perfect production tiling set.
- The bundled baseline imports from current locality-pack assets, so coverage quality depends on those assets.
- FTS is implemented as manual SQLite `FTS5` virtual table management beside Room, because Room does not natively manage FTS5 as cleanly as standard entities.
