# SafePath Offline Evacuation Map

Production offline map for disaster response when cellular infrastructure fails.

## Architecture (implemented)

| Layer | Implementation |
|-------|----------------|
| Rendering | OsmDroid 6.1.17 (`OfflineMapFragment`) |
| Tiles | `OfflineTileRepository` — bundled `.mbtiles` / `.zip` / `.sqlite` from `assets/tiles/` → `filesDir/osmdroid/archives/` |
| Caches | Memory tile slots = 81; disk cache max 512 MB (trim 384 MB); zoom band **8–16** |
| Overlays | `OfflineMapLayerRepository` loads local GeoJSON on `Dispatchers.IO` |
| Hazards | `res/raw/flood_zones.geojson` (blue `#40007BFF`), `landslide_zones.geojson` (red `#40DC3545`) |
| Roads | `res/raw/road_network.geojson` (gray polylines + Dijkstra graph) |
| Shelters | Room `ShelterDao.getAllActiveShelters()` → green markers + bottom sheet |
| Routing | `RoutingEngine` + `GraphBuilder` + `Dijkstra` — hazardous edges skipped (infinite cost) |
| Route UI | Bright green polyline `#00C853` |
| GPS | `FusedLocationProviderClient` + `LastLocationCache` fallback (Airplane Mode safe) |
| Nav entry | `nav_graph.xml` → `evacuationMapFragment` = `OfflineMapFragment` |

Network tile downloads are **disabled** (`setUseDataConnection(false)`). If no archive is present, the map still works offline using the dark canvas + vector GeoJSON overlays.

## Key classes

```
app/src/main/java/com/hades/safepath/
  ui/map/offline/
    OfflineMapFragment.kt
    OfflineMapViewModel.kt
  map/offline/
    OfflineTileRepository.kt
    OfflineMapLayerRepository.kt
  routing/
    RoutingEngine.kt
    GraphBuilder.kt
    Dijkstra.kt
    HazardMapLoader.kt
    GeoUtils.kt
```

## Tile archive setup

```
app/src/main/assets/tiles/
  README.txt              (instructions)
  sri_lanka.mbtiles       ← preferred (zoom 8–16)
  ratnapura.zip           ← optional district OsmDroid ZIP
  kegalle.zip
  kalutara.zip
```

### Build tiles with MOBAC

1. Download [Mobile Atlas Creator](https://mobac.sourceforge.io/)
2. New Atlas → format **MBTiles** or **Osmdroid ZIP**
3. Map source: OpenStreetMap / Mapnik (or humanitarian style)
4. Bounding box: Sri Lanka or Ratnapura / Kegalle / Kalutara
5. Zoom levels: **8 through 16**
6. Create atlas → copy file into `app/src/main/assets/tiles/`
7. Rebuild: `./gradlew :app:assembleDebug`

Do **not** commit multi-GB packs unless the team agrees — keep large archives as CI/release artifacts.

### Runtime copy path

On first `OfflineTileRepository.prepare()`:

`assets/tiles/*.(mbtiles|zip|sqlite)` → `context.filesDir/osmdroid/archives/`

## GeoJSON sources

Bundled under `app/src/main/res/raw/` (parsed by `HazardMapLoader`, zero network):

| File | Role |
|------|------|
| `road_network.geojson` | LineStrings for graph + gray map overlay |
| `flood_zones.geojson` | Flood polygons (pilot placeholders) |
| `landslide_zones.geojson` | Landslide polygons (pilot placeholders) |
| `shelters_ratnapura.geojson` | Optional point reference (Room is authoritative) |

Replace placeholders with surveyed district polygons before production drills.

## How to use in the app

1. Open **Home → View Map** (or Imminent Alert → Leave now)
2. Grant location when prompted (or use last-known / Ratnapura fallback)
3. Tap a **green shelter** → capacity + contact bottom sheet
4. Tap **Navigate to this shelter** or the green FAB → Dijkstra route `#00C853`
5. Verify in **Airplane Mode** after first launch (archives already copied)

## Tests

```bash
# Unit
./gradlew :app:testDebugUnitTest --tests "com.hades.safepath.map.offline.*"
./gradlew :app:testDebugUnitTest --tests "com.hades.safepath.routing.GraphBuilderHazardTest"

# Instrumented (prefer Airplane Mode)
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.hades.safepath.map.offline.OfflineMapInstrumentedTest
```

Coverage includes: offline tile prepare without network, GeoJSON overlay parsing, hazard edge flagging, zoom band 8–16, routing init without `UnknownHostException`.
