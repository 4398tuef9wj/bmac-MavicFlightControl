# Map Pilot Pro 3.1.23b feature review and clean-room comparison

Date: 2026-12-29
Target: Map Pilot Pro Android APK 3.1.23b (`MapPilotPro_3123b.apk`, 189,432,398 bytes, SHA-256 `259cebcafcfc8de3052dc9133e74f709d8e0e39489ea28b8fb0f3937c35c57c8`)
Our app: `bmac-MavicFlightControl` 0.2.0 (offline planner/simulator, no aircraft link)
Scope: static inspection only. The APK was not run; no aircraft, controller, network capture or upload was used.

This note records what Map Pilot Pro does in clean-room words. No proprietary code, icons, layouts or strings were copied into the app. Text labels in the app are original wording.

## 1. Bottom line

- The Air 2S path in the reviewed app is **virtual stick**, as the earlier flight-control review established. The Air 2S camera forces virtual control, and the app replaces the default waypoint executor with its own path followers.
- Mission types exposed in the code are `NORMAL`, `LINEAR`, `GRID`, `SAMPLING`, `SPOT`, `VERTICAL`, `ORBIT`. For virtual-stick aircraft: **Grid, Linear, Orbit and Vertical are usable**. **Spot Check is blocked** for virtual control. **Sampling is unavailable**. **Stop to Image is hidden** for virtual control. **Active Connect is hidden** for virtual control.
- No dedicated "oblique" or "facade" mission type was found. **Vertical** plus a gimbal angle is the closest published feature.
- Terrain Aware is real and carefully bounded: roughly 30 m route sampling, elevation reduction with a 3 m tolerance, ASL and above-takeoff altitudes, 60 m low-altitude advice, -200 m / +500 m relative limits, and a terrain-aware return-to-home height suggestion.
- Air 2S camera geometry in the APK is **8.4 mm focal length, 5472 × 3648 pixels, 2.4 µm pitch, 20 MP, 3:2** (sensor 13.1328 × 8.7552 mm). The old app's fixed 22 mm / 36 × 24 mm assumption was wrong for this aircraft and is now replaced as default, with the old model kept as "Generic 22 mm".
- The moving-capture rule is a **95% of pass-to-pass distance** trigger inside the boundary, using single-shot `startShootPhoto`, not DJI interval shooting. A camera write-cadence limit converts to a maximum timed-trigger ground speed.
- Map Pilot Pro has no built-in general "checklist screen" found under a checklist name; instead it runs a chain of **preflight state checks** (battery, altitude, overlap, RTH height, gimbal, failsafe, terrain, etc.). Our app implements the planning-only subset that can be computed without hardware.

## 2. Method and evidence

- Earlier review: `../apk/REPORT.md` covers virtual-stick control, the path followers and single-shot camera calls.
- New study with **Craft Anything 0.6.1**. The MCP session held the brief and plan. Because `core_target_open` and Android tools were not exposed as callable MCP tools on this connection, the same engine was driven through its official CLI with `--deep --project /var/lib/openbot/OpenBot/Shared/MapPilotReview/ca-proj-20261229/`; 16 evidence records were stored there.
- Evidence IDs used below (full IDs in section 8): `ev_0e84d459c751b` (mission type enum), `ev_3acdf716e91db` (Air 2S camera), `ev_9246970c57bf8` (camera base class), `ev_32cf6394bf32c` (survey parameters/defaults), `ev_b31f09d4884f4` (footprint/GSD/cadence formulas), `ev_89c170ce95499` (mission estimates), `ev_d282d32a8f029` (terrain profiler), `ev_c048dd8182fbc` (terrain flight generator), `ev_616bacea74f33` (options menu), `ev_d38edf81cd604` (mission type selection), `ev_92fbbaed14c41` (Stop to Image toggle), `ev_c710b7f5b3962` (surveying step), `ev_84ae4ffabbaf2` (virtual executor), `ev_cb7be3054aaff` (offline pack), `ev_68debbbbbfa8a` (export coordinator), `ev_be4982ae795db` (package summary).
- Decompiled paths below are relative to `../apk/decompiled/com/dronesmadeeasy/` unless noted. `REPORT.md` is `../apk/REPORT.md`.
- Resource names come from `aapt2 dump resources` of the same APK. They are named as evidence, with their wording paraphrased.

## 3. Feature inventory

### 3.1 Mission modes

| Feature | What it does / how it is exposed | How it works | Evidence | Proven or inferred |
|---|---|---|---|---|
| Mission types | `MMEMissionType` values: NORMAL(0), LINEAR(1), GRID(2), SAMPLING(3), SPOT(4), VERTICAL(5), ORBIT(6) | Enum drives route creator, generator, path follower and estimates | `dronekitlibrary/MMEMissionType.java:10-18`; `ev_0e84d459c751b`; `OptionsMenuController.getMissionName` around line 324 | Proven |
| Grid | Mission menu entry "Grid"; Base tier; options: mission type, altitude, gimbal angle, rotation, overlap, max speed, max duration, ground offset | Boundary polygon -> lawnmower route; two rotations by 90° are combined (`GridRouteCreator.findRoute`); on Air 2S it becomes `PathLoc`s for the virtual-stick path follower | `GridMissionFeature.java`; `routecreators/GridRouteCreator.java`; `routecreators/NormalRouteCreator.java`; `operation/virtual/MMEVirtualFlightExecutor.java:222-258`; `REPORT.md` §5 | Proven for code path; exact boundary sampling is not replicated in our app |
| Linear | Mission menu entry "Linear"; Pro tier; options include number of passes, rotation, overlap, speed | `LinearRouteCreator.findRoute` uses `numberOfPasses` and a rotation offset to lay passes across a corridor/boundary | `LinearMissionFeature.java`; `routecreators/LinearRouteCreator.java:40-120`; `OptionsMenuController.java:336+`; `ev_616bacea74f33` | Proven feature; our corridor geometry is an original equivalent |
| Orbit | Mission menu entry "Orbit"/"Orbital"; Free tier; options: altitude, surface distance, images per orbit, max speed, max duration, orbit count, separation, gimbal | Center is polygon center of mass. Each plane has altitude `orbitAltitude + i * distanceBetweenOrbits`; points are spaced by `360/imagesPerOrbit` at radius `surfaceDistance`; `OrbitPathFollower` flies it and calls `takePhoto` | `OrbitRouteCreator.java:34-82`; `OrbitMissionFeature.java`; `pathfollower/OrbitPathFollower.java:217`; `OptionsMenuController` makeListForMissionType; `ev_616bacea74f33` | Proven; our Orbit uses a user radius/center and closes each circle |
| Vertical | Mission menu entry "Vertical"/"Vert Mission"; options: lower/upper altitude, surface distance, overlap, gimbal, vertical orientation | Builds flight planes offset from boundary segments by `surfaceDistance`; supports vertical or horizontal image passes; `VerticalPathFollower.takePhoto` at capture points | `routecreators/VerticalRouteCreator.java:51-250`; `operation/generators/flat/VerticalFlightGenerator.java`; `pathfollower/VerticalPathFollower.java:220`; strings `mission_type_satellite_view_vertical`, `vertical_mission_preflight_warning_message` | Proven; our facade scan is an original equivalent |
| Spot Check | Mission menu entry "Spot"; Pro tier; options: spot altitude, gimbal, safe altitude, rotations etc | Selecting Spot while the camera requires virtual control shows a compatibility alert and does not switch mission type; route logic otherwise reuses linear/grid/normal-style pieces | `MissionTypeSatelliteViewController.onSpotCheckMissionImageView` around lines 365-388; `ev_d38edf81cd604`; string `mission_type_satellite_view_spot_check_mission_not_compat_with_vc_message` | Proven blocked for Air 2S/virtual stick |
| Sampling | Mission menu entry shown with "coming soon" label; Pro tier | Clicking shows a "not available yet" alert; code path exists in enum/route creators but is not selectable | `MissionTypeSatelliteViewController.onSamplingMissionImageView` around lines 356-364; strings `mission_type_satellite_view_sampling_mission_not_available_message` and `..._coming_soon` | Proven unavailable |
| Normal | `NORMAL` mission type; listed first in menu; no overlay/export support for some features | Default/manual style mission; path follower falls through to `NormalPathFollower` when not STI | `MMEMissionType.java:11`; `MMEVirtualFlightExecutor.makePathFollower`; `OptionsMenuController.getMissionName`; `ev_84ae4ffabbaf2` | Proven enum/name; exact user workflow not traced |
| Oblique / facade modes | No dedicated enum or mission menu string found for "oblique" or "facade" | Closest existing functions are Vertical and per-mission gimbal angle | `MMEMissionType.java`; resource string search; `UserSurveyParameters.getGimbalAngle` | Inference from absence; not found |
| Victory Lap | Settings option described as going around the survey perimeter after the last survey waypoint; Base tier | Adds perimeter of boundary to route and estimate; our implementation does the same for Grid/Linear rectangles | `VictoryLapFeature.java`; `MissionEstimatesCalculator.java:330-334` (`isVictoryLap` adds perimeter and perimeter/speed); `ev_89c170ce95499` | Proven |

### 3.2 Capture, flight and timing

| Feature | What it does / how it is exposed | How it works | Evidence | Proven or inferred |
|---|---|---|---|---|
| Air 2S flight control | Automatic mapping flights on Air 2S | `MavicAir2SCamera` sets virtual-control requirement. `ProductAdapter` selects `MMEVirtualFlightExecutor`, which sends virtual-stick commands and uses app-side path followers; no DJI waypoint upload on this path | `REPORT.md` §4-5; `MavicAir2SCamera.java:19`; `MMEVirtualFlightExecutor.java:222-258,261-323,504`; `ev_3acdf716e91db`; `ev_84ae4ffabbaf2` | Proven |
| Moving photo trigger | Photo capture during normal grid/linear surveys | `SurveyingFlightStep.handleActivePhotoSurveyingState` checks `dist(prevImageLoc, acLocation) >= passToPassDistance * 0.95` while inside boundary, then calls `takePhoto(true)`; `prevImageLoc` updates on success; leaving boundary triggers `takePhoto(false)` for some cases | `REPORT.md` §6.2; `SurveyingFlightStep.java:371-635` (`ev_c710b7f5b3962`) | Proven from bytecode/Java inspection |
| Stop to Image (STI) | Toggle shown only for some missions/cameras; Pro tier | `canShowSTIToggle` returns false when camera needs virtual control, video, Spot or Orbit; code has STI path followers with 1 m / 0.2 m/s gates, heading rotation, 3 s waits and `takePhoto`, but Air 2S cannot expose it. Resource `virtualstickpfstate_error_message_stop_to_image` exists; its call site was not found in plain DEX | `OptionsMenuController.java:314-322` (`ev_616bacea74f33`); `StopToImageToggleView.java` (`ev_92fbbaed14c41`); `REPORT.md` §5.3/6.3; `normal path follower targetLogicSTI`; resource string name | Toggle hidden: proven. Runtime STI behavior on hardware: untested |
| Camera shutter | Mapping capture | Single shot via `DJI Camera.startShootPhoto`; interval/burst modes are stopped if busy; no `startInterval` caller found for mapping | `REPORT.md` §6.1, §6.5; `DJIV4CameraController.java:263-291,1377-1474` | Proven |
| Photo write cadence | Camera settings / SD speed option | Air 2S camera uses `maxFramingRate`; non-RAW SD speed settings map to 2.0, 2.5, 3.0, 3.5, 4.0 s; RAW maps to 1–5 s. Survey speed limit is along-track spacing divided by cadence; UI text warns speed is limited for timed triggering | `MMECameraUtilities.getMaxFramingRate` around line 681; `RouteSpecificationsKt.getSurveySpeed` lines 18-32 (`ev_b31f09d4884f4`); `UserSurveyParameters` defaults; strings `flilght_speed_set_for_triggering_metric` | Proven |
| Flight time estimate | Mission estimation panel | Adds climb `alt/3`, descent `alt/1.5`, home-to-first + last-to-home, route length/speed, and 5 s per STI image; splits route into sub-flights when battery duration or waypoint count requires | `MissionEstimatesCalculator.java:42-66,117-217,298-336` (`ev_89c170ce95499`); `MavicAir2S` model | Proven; our estimate is simplified (no auto-splitting) |
| Battery estimate | Mission panel battery-limited state | `maxDurationByBattery` default 15 min; estimate `numberOfBatteries` = number of sub-flights | `UserSurveyParameters` constructor defaults (`ev_32cf6394bf32c`); `MissionEstimatesCalculator.findSubFlights`; strings `time_estimation_minutes_label`, `options_menu_info_view_battery_limited` | Proven; our app uses 15 min and divides total mission estimate, without auto-route splitting |
| In-air restart / movable home point | Pro/base features to resume mission or track remote home | Feature flags exist; home-point preflight text describes restarting from abandonment point, manual corner restart, and movable home point within 20 m of aircraft. Not implemented in our simulator | `InAirRestartFeature.java`; `MovableHomePointFeature.java`; strings `homepointpfstate_inairrestart_*`, `postpfstate_movable_homepoint_*`, `newtempappfstate_alert_*` | Feature existence proven; workflow details partial |
| Active Connect | Toggle to keep camera active between passes | Hidden when virtual control is selected (`canShowActiveToggle` returns false) | `OptionsMenuController.java:295-301` (`ev_616bacea74f33`); resource `options_menu_info_view_active_connect` | Proven hidden for Air 2S |

### 3.3 Camera, survey parameters and notices

| Feature | What it does | How it works / values | Evidence |
|---|---|---|---|
| Air 2S camera model | Defines framing for planning | 8.4 mm focal length; 5472 × 3648; pixel pitch 2.4e-6 m; 20 MP; 3:2; sensor dims derived from pixels × pitch; image size = MP × 0.388 + 0.6 MB (about 8.36 MB JPEG); RAW size = MP MB | `MavicAir2SCamera.java:16-32`; `MMECamera.java:417-440`; `ev_3acdf716e91db`, `ev_9246970c57bf8` |
| Footprint and GSD | Planning calculations | X footprint = altitude / focal × sensor X; Y footprint = altitude / focal × sensor Y; GSD from pixel pitch and focal; overlap spacing `footprint × (1 − overlap/100)`; survey speed limit = spacing / cadence | `RouteSpecificationsKt.java:18-52` (`ev_b31f09d4884f4`) |
| Survey defaults | Starting values in `UserSurveyParameters` | Speed 5 m/s; GSD target 5 cm/px; max speed 10 m/s; max battery 15 min; across/along overlap 75/75%; survey altitude 60 m; safe altitude 60 m; orbit altitude 60 m; surface distance 40 m; upper/lower 60/30 m; images/orbit 10; orbit separation 20 m; orbit planes 1; gimbal 90°; passes 5; min/max ground offset -30/+30 m | `UserSurveyParameters` constructor default-markers around lines 381-417 (`ev_32cf6394bf32c`) |
| Overlap guard | Preflight check | Low overlap prompt when across or along <60%; advice text calls 80% recommended. Grid-specific check blocks uploads when either overlap >75% | `OverlapCheckPFState.java:91`; `GridOverlapCheckPFState.java:90`; resource strings `overlapcheckpfstate_alert_message`, `grid_overlap_alert_message` |
| Low altitude guard | Preflight check | Prompt when `surveyAltitude < 5 m`; vertical mission has a separate proximity warning | `CheckLowMissionAltitudePFState.java:80`; `vertical_mission_preflight_warning_message` |
| Grid overlap guard | Preflight check | Prompt titled Grid Overlap Warning when Grid along or across overlap >75% | `GridOverlapCheckPFState.java:90` |
| Raw / camera modes / focus / white balance | Camera capabilities | Feature flags and strings exist for RAW imaging, camera modes, focus control, fixed white balance advice; no Air 2S default RAW. Not implemented in our planner | `RawImagingFeature.java`, `CameraModesFeature.java`, `FocusControlFeature.java`; strings `flatmappfstate_white_balance_alert_message` |

### 3.4 Terrain Aware

| Feature | What it does / how exposed | How it works | Evidence |
|---|---|---|---|
| Terrain Aware mode | Mission option; Base tier also lists Pro/Elite Terrain Aware tiers; feature preview allowed | Downloads/uses elevation tiles, samples route, adjusts waypoints. `TerrainAwareFeature` code "TA" Base; Pro "PTA"; Elite "ETA" | `TerrainAwareFeature.java`, `ProTerrainAwareFeature.java`, `EliteTerrainAwareFeature.java`; `TerrainProfiler.java` (`ev_d282d32a8f029`); `TerrainFlightGenerator.java` (`ev_c048dd8182fbc`) |
| Route sampling | Elevation profile | Sample rate 0.03333 per metre (about every 30 m); max height 500 m, min -200 m; collects ground locations/elevations along route | `TerrainProfiler.java:51-54,284-341` |
| Elevation reduction | Waypoint reduction | Peucker simplification with tolerance 3 m (field `tolerance = 3.0`); builds reduced ASL (ground + altitude) and above-takeoff locations, and maps them back to original waypoint indices | `TerrainProfiler.java:55-82,205-283`; `Peucker.java` |
| Terrain flight generation | Replaces flat waypoints | `TerrainFlightGenerator.addTerrainSurveyWaypoints` uses reduced ATL locations, switches survey/fast speed outside active survey segment, and links each reduced point to the flat route target | `TerrainFlightGenerator.java:101-136`; `FlightGeneratorFactory` profiler flow |
| Terrain limits and advice | Alerts / preflight | Low altitude warning below 60 m AGL; upper limit 500 m above takeoff; lower limit it calls 200 m below takeoff; download/preflight can fail for missing data, out-of-bounds tiles or unavailable data source. Terrain-aware upload can continue without terrain adjusted waypoints after prompt | `TerrainProfiler.makeAlertStrings` lines 176-204; resources `terrain_low_altitude_message`, `terrain_upper_limit_reached_message`, `terrain_lower_limit_reached_message`, `terrain_continue_to_upload_alert_message`; `TerrainProfileData` fields `needLimitLine`, `needBottomLimitLine`, `lowAltitude` |
| Terrain RTH advice | Go-home height preflight | Suggests terrain max + flight height or +40 m extra clearance (FAA wording), refuses/adjusts above 500 m and warns above 122 m / 400 ft; terrain-aware RTH checks exist separately | `GoHomeHeightCheckTerrainPFState.java`; strings `maketerrainpfstate_potential_gohome_height_danger_alert_message_underFAA_metric`, `maketerrainpfstate_go_home_height_setting_error_over_max_message`, `maketerrainpfstate_rth_height_above_faa_metric` |
| Terrain data sources | Download and local cache | Global dataset downloaded as ArcSec tiles from a service plus "Elevator" server sessions; user dataset can reuse nearby Maps Made Easy maps; offline pack downloads terrain tiles too | `terrainaware/arcsecoperations/*`, `sources/globaldatasource/*`, `sources/userdatasource/*`; `PackForOffline` (`ev_cb7be3054aaff`); strings `packitup_downloading_offline_terrain_tiles` |
| Terrain double-check in our app | Offline CSV import, bilinear or IDW sample, adjusted altitudes, 30 m limbs, limit checks | Original implementation; does not use Map Pilot Pro's tile services, Elevator protocol or Peucker waypoint reduction | Our `src/Terrain.java`, `src/Grid.java` |

### 3.5 Offline maps, exports, presets and UI

| Feature | What it does / how exposed | How it works | Evidence | Our status |
|---|---|---|---|---|
| Pack for Offline | Mission plans list action to save basemap and terrain tiles locally | Shows prompts/progress; downloads basemap and terrain tiles for the mission plan; tracks packed info; warns if already packed; can finish with only basemap or only terrain | `activities/missionplans/PackForOffline.java:296-675` (`ev_cb7be3054aaff`); `PackForOffline$startBasemapPacking$job$1.java`; strings `packitup_*` | Planned/not implemented (needs a tile source and storage design) |
| Basemap Saving feature | Base-tier feature flag "Basemap Saving" code `bMap` | Controls access to offline basemap saving; third-party basemap URL setting exists with error message when missing | `BasemapSavingFeature.java`; `third_party_basemap_error_message` | Not implemented |
| Mission plan persistence and sync | Saved mission plans list, load, save with name and home point; optional sync; share with account | Mission plans stored/synced; snapping/saving requires valid home point; camera mismatch detected on load | `SavedMissionPlansUIState.java`; `MissionPlansActivity`/`MissionPlansViewModel`; `mission_saver_*`, `detected_camera_mismatch_*` strings | Local presets added (up to 8 named settings; no account/sync, no home-point validation on save) |
| KMZ export for DJI Fly | Export mission plan as KMZ to DJI Fly folder / Documents | `FlightExportCoordinator` chooses selected folder or DJI Fly folder; Android 10 and below limited to one KMZ / first 200 waypoints; export-only cameras blocked for Vertical/Orbit; strings mention dummy mission in DJI Fly and wayline folder handling | `FlightExportCoordinator.java:76-205` (`ev_68debbbbbfa8a`); `FlightExportToDJIFlyFolderManager.java`; `FlightExportToSelectedFolderManager.java`; `KMZExportFeature.java`; strings `export_*` | Not implemented deliberately: we export visual planning files only and do not generate executable DJI missions |
| KML / KMZ flight logs and maps | Flight logs, KML generator, KML/KMZ collectors for upload/sync | KML generation with takeoff elevation; collectors package files for MME | `KMLGenerator.java`; `KMLFileCollector.java`; `KMZFileCollector.java`; `FlightLogPostProcessorKt.java:351-358` | Visual KML export added; no flight logs or upload |
| Data capture format / video | Photo or video mission settings; shared estimates use video storage rate | `dataCaptureFormat` string ("video"); video estimate uses duration×60 MB? plus 8000 divisor; video missions disable STI toggle; VideoCaptureFeature exists | `MissionEstimatesCalculator.java:290-294,338-350`; `UserSurveyParameters.isVideoMission`; strings `data_capture_format_title` | Not implemented (photo only) |
| Camera settings / profiles | UI camera selector, saved camera mismatch, focus, RAW, high-res, gimbal angle | Camera selection maps to per-model camera classes, settings numbers, sensor data, RAW option; gimbal and exposure controls exist | `CameraSettingsNumberController.java`; `MavicAir2SFeature` camera; `CameraModel` strings; `GimbalReminderPFState.java` | Air 2S + legacy preset added; no live camera settings control |
| Map UI and mission menu | Satellite-view option bar, map overlays, flight-control panel, mission plans file manager, alerts | Options menu swaps satellite tiles (altitude, gimbal, overlap, speed, battery time, ground offset, etc.) per mission type; status/telemetry panels; alert system | `OptionsMenuController.java:336+` (`ev_616bacea74f33`); `OptionsMenuPanel.java`; `activities/newmission/mapview/*`; `AndroidAlertMessageManager.java` | Single scroll planner UI with mode-aware fields, route plot, checks, scrub bar; not a UI clone |
| Simulator | Options menu simulator on/off; start/stop simulator messages | App can start/stop a DJI SDK simulator connection (strings mention propellers off and 10 satellites) | strings `options_menu_connection_label_simulator_on`, `flight_control_start_simulator_message`; logs `simulator_start_failed` | Our local simulation is independent and does not contact DJI |

### 3.6 Safety and preflight checks found

The reviewed app chains preflight states before upload rather than a single checklist screen. Planning-relevant checks found:

| State | Trigger / threshold | Evidence | Implemented in planner checks |
|---|---|---|---|
| Battery | Battery charge <20% | `BatteryPFState.java:83`, string `batterypfstate_not_enough_battery_alert_title` | Battery pack estimate (15 min allowance) is added; live battery % is hardware-only |
| Low mission altitude | Survey altitude <5 m | `CheckLowMissionAltitudePFState.java:80` | Yes: WARN for min AGL <5 m |
| Terrain low altitude | Terrain Aware below 60 m | `terrain_low_altitude_message`; terrain low-altitude warning | Yes: WARN when terrain used and min AGL <60 m |
| Overlap | Across/along <60% prompts; text recommends 80%; Grid >75% blocked | `OverlapCheckPFState.java:91`; `GridOverlapCheckPFState.java:90` | Yes: WARN <60%, WARN Grid >75%, INFO below 80% |
| Max altitude | Mission max + 5 m > aircraft setting; offers to adjust | `CheckMaxFlightAltitudeState.java:127,175` | Not hardware-coupled; relative altitude >122 m and >500 m warnings added |
| Terrain altitude limits | Above +500 m or below -200 m relative to takeoff | `TerrainProfiler.java`; terrain alert resources | Yes: WARN lines and suggested RTH |
| Terrain RTH | Recommend terrain max + flight height (+40 m), cap 500 m, flag >122 m | `GoHomeHeightCheckTerrainPFState.java`; `maketerrainpfstate_*` strings | Yes: suggested RTH computed and warnings added |
| Cadence / speed | Speed limited for camera timed triggering | `RouteSpecificationsKt.getSurveySpeed`; string `flilght_speed_set_for_triggering_metric` | Yes: WARN and speed hint |
| Camera/SD/gimbal | Camera missing, SD card issues, gimbal reminder, thermal errors | `CameraPFState`, `GimbalReminderPFState`, strings `camerapfstate_*`, `gimbalpfstate_remember_to_point_alert_message` | Not feasible offline; listed as future checklist ticks |
| Failsafe | Read/set connection-failsafe to GoHome | `FailSafePFState.java`; strings `failsafepfstate_*` | Not feasible offline |
| Sideways flight | Needed for mapping; offers to disable restriction | `CheckSidewaysFlightPFState.java`; string `sideways_flight_forbidden_message` | Not implemented |
| Solar noon / sun angle | Optional warning near solar noon (within 2.0) | `SolarNoonPFState.java:85-97`; `SunAngle` | Not implemented |
| FAA / legal altitude | Warns when planned flight exceeds FAA height restriction | `LegalPFState.java`; string `legalpfstate_altitude_warning_alert_message` | Partial: 122 m warning line added with source attribution |

## 4. Feature matrix: Map Pilot Pro vs bmac-MavicFlightControl 0.2.0

Legend: **Added** = newly built in 0.2.0; **Already** = existed or preserved; **Blocked** = blocked by Map Pilot Pro for Air 2S; **Planned** = sensible next step; **Not feasible** = needs live hardware, service account or executable mission.

| Map Pilot Pro feature | Evidence | Status in our app |
|---|---|---|
| Grid mission | `MMEMissionType`, `GridMissionFeature`, `GridRouteCreator` | **Added** (rectangle grid, 95% spacing, estimates, exports) |
| Linear corridor mission | `LinearMissionFeature`, `LinearRouteCreator`, `numberOfPasses` | **Added** (auto or explicit passes, narrow single-pass corridor) |
| Orbit mission | `OrbitRouteCreator`, `OrbitMissionFeature`, images/planes/separation | **Added** (radius, centre, planes, images, closed circles) |
| Vertical facade scan | `VerticalRouteCreator`, `VerticalMissionFeature`, lower/upper/surface distance | **Added** (facade columns, stand-off, lower/upper altitude) |
| Spot Check | `MissionTypeSatelliteViewController` alert; VC incompatible string | **Blocked** for Air 2S; not implemented |
| Sampling | `...not_available` / `coming_soon` strings; click alert | **Planned** only if app adds it as a labelled non-Air-2S concept; unavailable in Map Pilot Pro today |
| Normal mission | `MMEMissionType.NORMAL`; path follower fallback | **Planned** (manual/free-form planning not needed for core survey) |
| Oblique / dedicated facade mode | None found in `MMEMissionType` or resource strings | **Not found**; Vertical is nearest |
| Virtual-stick flight for Air 2S | `MavicAir2SCamera`, `MMEVirtualFlightExecutor`, `REPORT.md` §4-5 | **Not feasible** in offline app; live control remains disabled and unverified |
| DJI waypoint executor | `DJIV4FlightExecutor`; not selected for Air 2S | **Not feasible/out of scope** for this simulator |
| 95% moving photo trigger | `SurveyingFlightStep`; `REPORT.md` §6.2 | **Added** as 95% trigger spacing in planner and simulation |
| Single-shot photo capture | `DJIV4CameraController.takePhoto`; `REPORT.md` §6.1 | **Not feasible**; simulation counts exposures locally |
| Stop to Image | Toggle + path followers; hidden for virtual control via `canShowSTIToggle` | **Added as what-if only**, clearly warned; not exposed for Air 2S |
| Active Connect | `canShowActiveToggle` returns false for VC | **Blocked** for Air 2S; not implemented |
| Air 2S camera geometry (8.4 mm, 5472×3648, 2.4 µm) | `MavicAir2SCamera`; `MMECamera`; `RouteSpecificationsKt` | **Added** as default; old 22 mm kept as legacy preset |
| GSD and footprint reporting | `RouteSpecificationsKt`; camera fields | **Added** |
| Camera write cadence (2.0–4.0 s) and timed speed limit | `MMECameraUtilities.getMaxFramingRate`; `getSurveySpeed` | **Added** as cadence selector and warning |
| Survey defaults 60 m, 75/75%, 60 m safe/orbit altitude, 40 m stand-off, 60/30 m vertical, 10 images/orbit, 20 m orbit spacing, 15 min battery | `UserSurveyParameters` constructor defaults | **Adopted** as planner defaults (speed 4 m/s kept for app continuity; Map Pilot Pro default is 5 m/s) |
| Terrain Aware, offline terrain data | `TerrainProfiler`, ArcSec/Elevator sources, `PackForOffline` | **Added** with user-supplied CSV; online tile download and Peucker waypoint reduction **Planned**/not implemented |
| Terrain-aware altitude and limit checks | `TerrainProfiler`, `TerrainFlightGenerator`, alert resources | **Added** (30 m sampling, ASL/relative alt, ±200/500 m, RTH suggestion) |
| Preflight planning checks | `preflightstates/*`; threshold strings | **Added** for plan-computable checks (overlap, Grid 75%, low alt, terrain, RTH, cadence, battery estimate, altitude, STI) |
| Hardware preflight checks (battery %, compass, gimbal, SD, failsafe, RC) | `BatteryPFState`, `CameraPFState`, `GimbalReminderPFState`, `FailSafePFState`, etc. | **Not feasible** offline; manual checklist section **Planned** |
| Victory Lap | `VictoryLapFeature`; estimate adds perimeter | **Added** for Grid/Linear rectangles |
| In-air restart / movable home point | `InAirRestartFeature`, `MovableHomePointFeature`, strings | **Planned** (not implemented) |
| Mission estimates (time, images, storage, battery count) | `MissionEstimatesCalculator`, `MissionEstimates` | **Added** simplified (survey + climb/descent/return + 5 s STI dwell; battery count; no auto route split) |
| Auto sub-flight split on battery/waypoints | `MissionEstimatesCalculator.splitIntoSubFlights` | **Planned**; current app only reports estimated packs/flights |
| Saved mission plans / presets | `MissionPlansActivity`, mission plan sync, save dialogs | **Added** local 8 named presets; account/cloud sync and pinning **Planned** |
| Pack for Offline / basemap saving / third-party basemap | `PackForOffline`, `BasemapSavingFeature`, `offline_map_*` strings | **Planned**/not implemented (needs tile provider and storage policy) |
| GeoJSON export | Not a Map Pilot Pro feature found; our original preview format | **Added** |
| KML export | Map Pilot Pro has KML/KMZ export and flight-log KML; exact user-facing KML map export not fully traced | **Added** as visual preview only |
| DJI Fly KMZ export | `FlightExportCoordinator`, `export_*` strings; Android 10 limit 1 KMZ/200 waypoints | **Not feasible by design** here: avoid generating executable DJI missions in this simulator |
| Camera modes, RAW, focus, white balance, focus control | `CameraModesFeature`, `RawImagingFeature`, `FocusControlFeature`, strings | **Planned** (planner settings) / hardware controls **Not feasible** offline |
| Video capture estimates | `isVideoMission`, `MissionEstimatesCalculator.determineStorage` | **Planned** (photo only today) |
| Online map tiles and map UI | Mapbox/Google Map views, options satellite views | **Not feasible offline** without a map provider; not implemented |
| Cloud account, mission sharing, MME uploads, points | `PointsManager`, `mission_sharing_requires_account`, sync collectors | **Not feasible** without account/service and not needed for offline planning |

## 5. What changed in bmac-MavicFlightControl 0.2.0

New or replaced files in this folder:

- `src/CameraSpec.java` (new): Air 2S and legacy camera geometry, GSD and JPEG size.
- `src/Terrain.java` (new): offline CSV parser, regular-grid bilinear sampling, nearest-point weighting, coverage, 20,000-sample limit.
- `src/Grid.java` (rewritten): Grid, Linear, Orbit and Vertical route builders, terrain-aware altitudes and limbs, estimates, check generation, simulator with distance and stop-and-shoot trigger models, seek/resume, GeoJSON/KML output, config encode/decode for presets.
- `src/Main.java` (rewritten): mission/camera/capture/cadence selectors, mode-specific fields, terrain CSV import/clear, checklist view, presets, export format dialog, scrub bar, updated plot.
- `test/Test.java` (expanded): camera, 240-case grid sweep, all modes, victory lap, terrain, warnings, stop-and-shoot dwell simulation, exports, preset round-trip.
- `build.sh`: tests and generated-example validation updated for 120 photos / 121 features.
- `AndroidManifest.xml`: version 0.2.0 (code 3).
- `README.md`: rewritten for the new planner and its limits.
- `MAPPILOT_FEATURE_MATRIX.md` (this file): evidence map and comparison.

Staging output: Craft Anything project and evidence are in `/var/lib/openbot/OpenBot/Shared/MapPilotReview/ca-proj-20261229/` (`evidence/`, `exports/`). The app changes are in place in `bmac-MavicFlightControl/`.

Build:

    export JAVA_HOME=/var/tmp/opencode/toolchain/jdk-21.0.13.1+2
    export ANDROID_HOME=/var/tmp/opencode/toolchain/android-sdk
    cd /var/lib/openbot/OpenBot/Agents/agent-165462ed-9904-40bb-be3b-d60bb94bcbc9/bmac-MavicFlightControl
    bash build.sh

## 6. Verification

Verified on 2026-12-29 with the Linux build toolchain only:

- `bash build.sh`: passes. Tests run with `-ea`; default Grid produces 8 passes, 15 photos per pass, 120 photos, 1,910 m route, 477.5 s survey, 575.0 s mission estimate, 1 battery pack, 1,003.2 MB storage, 1.714 cm/px GSD; zero WARN checks for the default plan.
- 240 grid configurations across bearings and widths pass overlap, simulation and completion assertions; 80% front overlap plan produces a Grid >75% warning as intended.
- Linear auto/explicit pass validation, single-pass corridor, Victory Lap perimeter.
- Orbit single/two-plane closure, altitude steps, top limit.
- Vertical facade counts, stand-off coordinates, single-column case, lower/upper validation.
- Stop & shoot 5 s dwell, first immediate capture, second capture timing, full run and battery estimate.
- Terrain parse errors, regular-grid bilinear exactness, single-sample constant, nearest-point mode, coverage outside warning.
- Terrain-aware synthetic slope: takeoff/relative/absolute alt, ground range, suggested RTH, 60 m low-altitude warning, ±200/500 m warnings, DEM coverage warning.
- Check thresholds: overlap low, Grid >75%, cadence at 10 m/s and 4 s, <5 m vertical, >122 m altitude, 1-minute battery count, invalid configs, 15,000-photo cap.
- Exports: GeoJSON has 121 features (1 LineString + 120 points) and finite numbers; KML has 121 placemarks and finite numbers; mode-specific properties present. The build validates `example.geojson` with Python `json.load`.
- Preset encode/decode round-trip for all four modes and rejection of malformed presets.
- APK: `bmac-MavicFlightControl.apk`, 86,480 bytes, SHA-256 `6e0fc1e396455cde46ebe36e6abdaec3b78b45fe6f35e0d06847882d4886fedd`, versionCode 3 / versionName 0.2.0, signed with the build's temporary preview key, `apksigner verify` passes.

Partially verified on the ARM64 emulator:

- The headless ARM64 Android 8 emulator booted and `./adb.sh install -r bmac-MavicFlightControl.apk` returned `Success`. Host memory then fell below its guard threshold (an x86 emulator was also active on the host), and the guard stopped the ARM emulator (`logs/guard.log`: stopped with 460 MB free) before launch could be confirmed. No x86 emulator was used for this app.

Not verified:

- **UI launch and interaction on an emulator/device.** App start, mode switching, terrain file picking, export file pickers, rotation state restore and shared-preference presets are untested at runtime. This needs a fresh ARM64 emulator session when at least 1.8 GB memory is available (or a physical device).
- No physical Android device, controller, DJI SDK runtime, registration/key, aircraft or live flight test. `adapter/DjiReadout.java` was not compiled with a DJI JAR in this run unless `DJI_JAR` is supplied.
- Map Pilot Pro itself was not executed; all statements about it are static code/resource readings. Exact runtime behavior of the DJI SDK, timestamps and camera cadence is unmeasured.
- The KMZ exporter's full format and runtime behavior were not traced; we deliberately did not imitate it.

## 7. Next steps and blockers

1. **Launch and UI test on ARM64 emulator** when at least 1.8 GB memory is free and the x86 emulator is stopped: start the ARM AVD, install the APK if needed, then open the app, change Mission mode, import a small terrain CSV, export GeoJSON/KML, rotate, save/load a preset. The app has no native libraries, so arm64-v8a is sufficient for the app itself; the DJI SDK remains a separate test.
2. **Align remaining defaults / features**: Map Pilot Pro default speed is 5 m/s; our planner keeps 4 m/s for continuity. Add a user-editable battery allowance and, if wanted, automatic sub-flight splitting on battery and estimated waypoints.
3. **Live SDK control is still blocked and should stay behind a flag**: needs DJI developer app key, registered app, SDK runtime lifecycle, telemetry freshness checks, pilot override, loss-of-link behavior, and a separate safety review. Do not enable live autonomous flight from this simulator.
4. **Offline map packing** needs a licensed tile provider and cache design; not feasible with current offline/no-network app permissions.
5. **Oblique/facade**: Vertical is the only documented vertical-surface mode found. If the owner wants true oblique façade capture, treat it as a new feature design, not a Map Pilot Pro replication.
6. **Physical Air 2S test** remains the only way to validate camera write cadence, GPS spacing, terrain data accuracy, virtual-stick tracking and actual mission timing.

## 8. Evidence index

Craft Anything project: `/var/lib/openbot/OpenBot/Shared/MapPilotReview/ca-proj-20261229/`

- `ev_be4982ae795db...` — `android_package_show` for `MapPilotPro_3123b.apk` (package, version, SDK, signing, DEX/native summary).
- `ev_0e84d459c751b...` — `android_class_show` `MMEMissionType` (enum constants 0–6).
- `ev_32cf6394bf32c...` — `android_class_show` `UserSurveyParameters` (fields and constructor defaults).
- `ev_3acdf716e91db...` — `android_class_show` `MavicAir2SCamera`.
- `ev_9246970c57bf8...` — `android_class_show` `MMECamera` (FOV/size helpers).
- `ev_b31f09d4884f4...` — `android_class_show` `RouteSpecificationsKt` (footprint, GSD, cadence formulas).
- `ev_89c170ce95499...` — `android_class_show` `MissionEstimatesCalculator`.
- `ev_d282d32a8f029...` — `android_class_show` `TerrainProfiler`.
- `ev_c048dd8182fbc...` — `android_class_show` `TerrainFlightGenerator`.
- `ev_616bacea74f33...` — `android_class_show` `OptionsMenuController`.
- `ev_d38edf81cd604...` — `android_class_show` `MissionTypeSatelliteViewController`.
- `ev_92fbbaed14c41...` — `android_class_show` `StopToImageToggleView`.
- `ev_c710b7f5b3962...` — `android_class_show` `SurveyingFlightStep`.
- `ev_84ae4ffabbaf2...` — `android_class_show` `MMEVirtualFlightExecutor`.
- `ev_cb7be3054aaff...` — `android_class_show` `PackForOffline`.
- `ev_68debbbbbfa8a...` — `android_class_show` `FlightExportCoordinator`.

Resource-name evidence was read from `aapt2 dump resources` output of the same APK (temporary file `/var/tmp/mpp-res.txt`, not part of the app). No APK resource files or proprietary text were copied into this project.
