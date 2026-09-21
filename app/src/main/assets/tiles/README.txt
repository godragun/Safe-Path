Offline tile archives for SafePath (OsmDroid)

================================================================================
GOAL
================================================================================
Ship a Sri Lanka basemap that renders with ZERO network. Place archives here;
they are copied on first launch to:
  context.filesDir/osmdroid/archives/

================================================================================
DIRECTORY LAYOUT
================================================================================
app/src/main/assets/tiles/
  README.txt                 (this file)
  sri_lanka.mbtiles          ← preferred (MBTiles, zoom 8–16)
  ratnapura.zip              ← optional OsmDroid ZIP atlas
  kegalle.zip
  kalutara.zip

Supported extensions: .mbtiles  .zip  .sqlite

Do NOT commit multi-GB tile packs to git unless your team agrees — keep large
archives on a release USB / CI artifact and copy them into this folder before
building the disaster-response APK.

================================================================================
HOW TO BUILD TILES (MOBAC — Mobile Atlas Creator)
================================================================================
1. Download MOBAC: https://mobac.sourceforge.io/
2. Atlas → New Atlas → format: **Osmdroid ZIP**  OR  **MBTiles**
3. Map source: OpenStreetMap / Mapnik (or a humanitarian style)
4. Select bounding box covering Sri Lanka (or pilot districts):
     Ratnapura, Kegalle, Kalutara  (or whole island)
5. Zoom levels: **8 through 16** (required band for SafePath)
6. Create atlas → copy the output file into this folder
7. Rebuild the app (./gradlew :app:assembleDebug)

Approximate sizes:
  Island z8–12     ~ 50–150 MB
  Island z8–16     ~ 1–3 GB   (prefer district packs for APK size)
  3 districts z10–16 ~ 200–500 MB

================================================================================
RUNTIME BEHAVIOUR
================================================================================
- OfflineTileRepository configures OsmDroid disk cache (512 MB max) and
  an in-memory tile slot count (81) to avoid OOM during rapid pan/zoom.
- If an archive is present → OfflineTileProvider is used (no HTTP).
- If no archive is present → map stays offline (`setUseDataConnection(false)`)
  and draws local GeoJSON roads + hazard polygons as the visual basemap.
  Routing / shelters still work.

================================================================================
VERIFY OFFLINE
================================================================================
1. Install APK, open Offline Evacuation Map once (copies archives).
2. Enable Airplane Mode.
3. Kill & reopen the app → basemap (or vector overlays) must still render.
4. Tap the green FAB → Dijkstra route polyline (#00C853) should appear.

Unit tests:
  ./gradlew :app:testDebugUnitTest --tests "com.hades.safepath.map.offline.*"
  ./gradlew :app:testDebugUnitTest --tests "com.hades.safepath.routing.GraphBuilderHazardTest"

Instrumented:
  ./gradlew :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.hades.safepath.map.offline.OfflineMapInstrumentedTest
