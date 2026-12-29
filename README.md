# bmac-MavicFlightControl | FieldGrid for Android

Offline rectangular survey simulator for planning Air 2S photography. Original project source is provided under Apache License 2.0. DJI binaries and Map Pilot Pro code are excluded.

## Install on Android 8 or newer

Search for `4398tuef9wj/bmac-MavicFlightControl` in Komi Store or download [FieldGrid.apk](https://github.com/4398tuef9wj/bmac-MavicFlightControl/releases/latest/download/FieldGrid.apk). The app appears as **FieldGrid**. It runs offline without an aircraft and cannot fly a drone or trigger a camera.

If Android reports a signature conflict with the original 0.1 preview, save exports and uninstall that preview first. Official releases starting with 0.1.1 use a dedicated signing key.

## Try the example

Press Run 10×. The gold marker follows the grid and mint dots count simulated exposures. The default 150 × 220 m example produces eight tracks and 144 exposure points. Press Pause to inspect progress or Reset to restart. Simulation pauses when the app leaves the foreground.

For another site, enter the latitude and longitude of the first corner in decimal degrees. The first run goes up the diagram at your bearing clockwise from true north. The survey extends to the right of that run. Apply grid before exporting. Coordinates initially shown are examples. Export writes the applied route and numbered exposure points to GeoJSON using Android's file picker. Open the file in GIS software to review it. It contains location data and is not a flight mission.

## What the model assumes

Straight passes alternate directions. The first and last run lie on the edges. The calculator rounds up the number of spaces so both requested overlaps are minimums in the ideal model. Footprint assumes a 22 mm equivalent lens and 3:2 landscape nadir framing over level ground. GPS conversion uses a local spherical approximation. The simulator counts every planned exposure crossed, even if several are crossed in a single animation frame. No exposures on connecting segments except their endpoints. The two-second warning is illustrative, not a camera guarantee.

Time excludes turn dynamics, climb, takeoff, return and landing. No map, terrain, obstacles, airspace, battery or camera feedback. Never use the output as an executable route. No Android permissions, DJI registration, aircraft link, control commands or actual photography in this APK.

## Build and checks

Use Linux, JDK 21, Python 3, Android SDK build tools 36.0.0 and platform android-37.0. Set JAVA_HOME and ANDROID_HOME. From this folder run:

    bash build.sh

The build tests 264 configurations, an oversized grid rejection and the example export. By default it generates FieldGrid.apk with a new temporary development signing key each time. Builds signed with different keys require uninstalling the old preview before installing the next one. Save any exports first.

To sign your own releases, set SIGNING_KEY to your private PKCS#8 DER key path and SIGNING_CERT to the matching PEM certificate path. Keep both outside the checkout.

The optional adapter/DjiReadout.java reads cached Air 2S coordinates from a supplied DJI SDK Aircraft. Set DJI_JAR to the absolute path of the DJI 4.18 provided JAR to compile-check it during the build. It is excluded from the APK. No DJI key is needed for this simulator. Real use would need a registered DJI app, SDK runtime and connection lifecycle, telemetry validation, flight and camera control, pilot override and loss-of-link testing. Version 0.1 completed the example on an Android 8 x86 emulator. Physical device and live flight testing are outstanding.

DJI reference https://github.com/dji-sdk/Mobile-SDK-Android
