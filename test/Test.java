import static java.lang.Math.*;

import java.util.Locale;
import media.bmac.mavicflightcontrol.CameraSpec;
import media.bmac.mavicflightcontrol.Grid;
import media.bmac.mavicflightcontrol.Terrain;

public class Test {
  static final double R = 6378137.0d;

  static void check(boolean ok, String msg) {
    if (!ok)
      throw new AssertionError(msg);
  }

  static void near(double actual, double expected, double eps, String msg) {
    if (Math.abs(actual - expected) > eps)
      throw new AssertionError(msg + ": got " + actual + ", expected " + expected);
  }

  static int count(String s, String needle) {
    int n = 0, from = 0;
    while ((from = s.indexOf(needle, from)) >= 0) {
      n++;
      from += needle.length();
    }
    return n;
  }

  static int warnCount(Grid g) {
    int n = 0;
    for (Grid.Check c : g.checks)
      if (c.level == Grid.Check.WARN)
        n++;
    return n;
  }

  static boolean hasCheck(Grid g, int level, String fragment) {
    for (Grid.Check c : g.checks)
      if (c.level == level && c.text.contains(fragment))
        return true;
    return false;
  }

  static double latOf(double northMeters) {
    return 35d + toDegrees(northMeters / R);
  }

  static double lonOf(double eastMeters) {
    return -95d + toDegrees(eastMeters / (R * cos(toRadians(35d))));
  }

  static String demCsv(double base, double dNorth, double dEast) {
    StringBuilder b = new StringBuilder("lat,lon,elev_m\n");
    double[] north = {-50, 50, 150, 250, 350};
    double[] east = {-50, 50, 150, 250, 350};
    for (double n : north)
      for (double e : east)
        b.append(String.format(Locale.US, "%.8f,%.8f,%.2f\n", latOf(n), lonOf(e),
            base + dNorth * n + dEast * e));
    return b.toString();
  }

  public static void main(String[] args) {
    cameraGeometry();
    gridGeometryAndSimulation();
    linearMode();
    orbitMode();
    verticalMode();
    stopAndShoot();
    terrainParsingAndSampling();
    terrainAwarePlanning();
    warningsAndLimits();
    exports();
    presetRoundTrip();
    Grid base = new Grid(new Grid.Config(), null);
    System.out.println(base.geo());
  }

  static void cameraGeometry() {
    near(CameraSpec.AIR_2S.footprintWidth(60), 93.80571428571429, 1e-9, "Air 2S across footprint");
    near(CameraSpec.AIR_2S.footprintLength(60), 62.53714285714286, 1e-9, "Air 2S along footprint");
    near(CameraSpec.AIR_2S.gsdCm(60), 1.7142857142857142, 1e-9, "Air 2S GSD");
    near(CameraSpec.AIR_2S.imageMb(), 8.36, 1e-9, "Air 2S JPEG size");
    near(CameraSpec.GENERIC_22.footprintWidth(60), 98.18181818181819, 1e-9, "legacy across");
    near(CameraSpec.GENERIC_22.footprintLength(60), 65.45454545454545, 1e-9, "legacy along");
    near(CameraSpec.GENERIC_22.gsdCm(60), 60d * (36d / 5472d) / 22d * 100d, 1e-9, "legacy GSD");
  }

  static void gridGeometryAndSimulation() {
    Grid g = new Grid(new Grid.Config(), null);
    check(g.rows == 8 && g.shots == 15 && g.photoCount == 120, "default grid counts");
    near(g.step, 150d / 7d, 1e-9, "default track spacing");
    near(g.across, 93.80571428571429, 1e-9, "default across");
    near(g.along, 62.53714285714286, 1e-9, "default along");
    near(g.nominalGap, g.along * .25d, 1e-9, "nominal photo spacing");
    near(g.gap, g.nominalGap * .95d, 1e-9, "95% trigger spacing");
    near(g.total, 1910d, 1e-6, "default route length");
    near(g.surveySeconds, 477.5d, 1e-6, "survey seconds");
    near(g.missionSeconds, 575d, 1e-6, "mission seconds incl climb, descent, return");
    near(g.returnDistance, 150d, 1e-6, "return distance");
    check(g.flightsNeeded == 1, "one battery default");
    near(g.storageMb, 1003.2d, 1e-6, "storage estimate");
    near(g.gsdCm, 1.7142857142857142, 1e-9, "default GSD");
    check(warnCount(g) == 0, "default plan should have no warnings");
    check(g.photos.get(0).d == 0d, "first photo at start");
    near(g.photos.get(0).lat, 35d, 1e-12, "first lat");
    near(g.photos.get(0).lon, -95d, 1e-12, "first lon");
    Grid.Point mid = g.at(g.total / 2d);
    check(mid != null && mid.d >= 0 && mid.d <= g.total, "mid marker");

    int n = 0;
    double prev = 0;
    Grid.Run r = g.new Run();
    for (Grid.Point p : g.photos) {
      Grid.Point q = g.at(p.d);
      check(Math.hypot(p.x - q.x, p.y - q.y) < 1e-6, "at() matches planned photo");
      r.advance((p.d - prev) / g.speed);
      check(r.taken == ++n, "simulation counts photo " + n + " got " + r.taken);
      prev = p.d;
    }
    check(r.taken == g.photoCount, "all photos captured");
    check(!r.done() || g.photos.get(g.photoCount - 1).d >= g.total - 1e-7, "done only at route end");
    r.advance(100000);
    check(r.taken == g.photoCount && r.distance == g.total && r.done(), "simulation completes");
    r.seek(g.total / 2d);
    check(r.distance == g.total / 2d && r.taken > 0 && r.taken < g.photoCount, "seek mid-route");
    r.seek(g.total);
    check(r.done() && r.taken == g.photoCount, "seek end marks done");

    // 240-case sweep carried over from the original test, now against Air 2S geometry.
    for (int a = 0; a < 360; a += 15)
      for (int w = 10; w < 550; w += 53) {
        Grid s = new Grid(w, 213, 65, 4, 80, 75, a, 35, -95);
        check(s.step <= s.across * .25d + 1e-6 && s.gap <= s.along * .2d + 1e-6,
            "overlap guarantee at width " + w + " bearing " + a);
        int k = 0;
        double last = 0;
        Grid.Run sr = s.new Run();
        for (Grid.Point p : s.photos) {
          Grid.Point q = s.at(p.d);
          check(Math.hypot(p.x - q.x, p.y - q.y) < 1e-6, "sweep at()");
          sr.advance((p.d - last) / s.speed);
          check(sr.taken == ++k, "sweep simulation");
          last = p.d;
        }
        sr.advance(100000);
        check(sr.taken == s.photos.size() && sr.distance == s.total, "sweep complete");
      }
    Grid legacy80 = new Grid(150, 220, 60, 4, 80, 75, 0, 35, -95);
    check(legacy80.rows == 8 && legacy80.photos.size() == 152, "80% overlap grid count");
    check(hasCheck(legacy80, Grid.Check.WARN, "above 75%"), "Grid >75% overlap warning");
    try {
      new Grid(2000, 2000, 10, 1, 95, 95, 90, 0, 0);
      throw new AssertionError("oversized grid accepted");
    } catch (IllegalArgumentException ok) {
    }
  }

  static void linearMode() {
    Grid auto = new Grid(new Grid.Config(Grid.Mode.LINEAR), null);
    check(auto.rows == 8 && auto.photoCount == 120, "linear auto passes/photos");
    near(auto.step, 150d / 7d, 1e-9, "linear auto spacing");
    near(auto.total, 1910d, 1e-6, "linear auto total");

    Grid.Config oneCfg = new Grid.Config(Grid.Mode.LINEAR);
    oneCfg.width = 20d;
    Grid one = new Grid(oneCfg, null);
    check(one.rows == 1 && one.step == 0d && one.photoCount == 15, "linear single pass");
    near(one.total, 220d, 1e-6, "linear single pass length");
    near(one.photos.get(0).x, 10d, 1e-9, "single pass centred in corridor");
    Grid.Point start = one.at(0);
    near(start.x, 10d, 1e-9, "single pass start x");

    Grid.Config tenCfg = new Grid.Config(Grid.Mode.LINEAR);
    tenCfg.passes = 10;
    Grid ten = new Grid(tenCfg, null);
    check(ten.rows == 10 && ten.photoCount == 150, "linear 10 passes");
    near(ten.step, 150d / 9d, 1e-9, "linear 10 pass spacing");
    near(ten.total, 2350d, 1e-6, "linear 10 pass total");
    tenCfg.victoryLap = true;
    Grid lap = new Grid(tenCfg, null);
    near(lap.total, 3090d, 1e-6, "Victory Lap adds perimeter");
    near(lap.victoryLapMeters, 740d, 1e-6, "Victory Lap length");
    check(hasCheck(lap, Grid.Check.INFO, "Victory Lap adds"), "Victory Lap info check");

    Grid.Config bad = new Grid.Config(Grid.Mode.LINEAR);
    bad.passes = 4;
    try {
      new Grid(bad, null);
      throw new AssertionError("too few passes accepted");
    } catch (IllegalArgumentException e) {
      check(e.getMessage().contains("Use at least 8 passes"), "helpful pass count message: " + e.getMessage());
    }
    Grid.Config two = new Grid.Config(Grid.Mode.LINEAR);
    two.width = 20d;
    two.passes = 2;
    Grid twoG = new Grid(two, null);
    check(twoG.rows == 2 && twoG.photoCount == 30, "two-pass narrow corridor");
    near(twoG.total, 460d, 1e-6, "two pass total");
  }

  static void orbitMode() {
    Grid o = new Grid(new Grid.Config(Grid.Mode.ORBIT), null);
    check(o.rows == 1 && o.shots == 10 && o.photoCount == 10, "default orbit counts");
    near(o.nominalGap, 2d * PI * 50d / 10d, 1e-9, "orbit arc spacing");
    near(o.gap, o.nominalGap, 1e-9, "orbit spacing unchanged by 95% rule");
    near(o.total, 10d * 2d * 50d * sin(PI / 10d), 1e-6, "closed decagon route length");
    near(o.returnDistance, 50d, 1e-6, "orbit closes at start azimuth");
    near(o.photos.get(0).lat, latOf(50d), 1e-9, "orbit first photo north");
    near(o.photos.get(0).lon, -95d, 1e-9, "orbit first photo lon");
    check(o.photos.get(0).alt == 60d && o.photos.get(9).alt == 60d, "orbit plane altitude");

    Grid.Config c = new Grid.Config(Grid.Mode.ORBIT);
    c.width = 40d;
    c.length = 20d;
    c.alt = 60d;
    c.imagesPerOrbit = 8;
    c.orbitPlanes = 2;
    c.heading = 90d;
    Grid two = new Grid(c, null);
    check(two.rows == 2 && two.shots == 8 && two.photoCount == 16, "orbit two planes");
    near(two.total, 2d * (8d * 2d * 40d * sin(PI / 8d)) + 20d, 1e-6, "two-plane orbit route");
    check(two.photos.get(0).alt == 60d && two.photos.get(8).alt == 80d, "orbit plane heights");
    near(two.minAgl, 60d, 1e-9, "orbit min AGL");
    near(two.maxAgl, 80d, 1e-9, "orbit max AGL");
    near(two.photos.get(0).lon, lonOf(40d), 1e-9, "orbit heading rotates first photo");
    check(warnCount(two) == 0, "two-plane orbit should have no warnings");

    Grid.Config high = new Grid.Config(Grid.Mode.ORBIT);
    high.alt = 200d;
    high.length = 100d;
    high.orbitPlanes = 5;
    try {
      new Grid(high, null);
      throw new AssertionError("orbit above 500 m accepted");
    } catch (IllegalArgumentException e) {
      check(e.getMessage().contains("500"), "orbit top limit message");
    }
  }

  static void verticalMode() {
    Grid v = new Grid(new Grid.Config(Grid.Mode.VERTICAL), null);
    check(v.rows == 5 && v.shots == 4 && v.photoCount == 20, "default vertical counts");
    near(v.step, 15d, 1e-9, "vertical column spacing");
    near(v.nominalGap, 10.422857142857143, 1e-9, "vertical nominal spacing");
    near(v.gap, v.nominalGap * .95d, 1e-9, "vertical trigger spacing");
    near(v.total, 210d, 1e-6, "vertical route length");
    near(v.gsdCm, 60d * 0.0024d / 8.4d * 100d * 40d / 60d, 1e-9, "vertical GSD");
    near(v.minAgl, 30d, 1e-9, "vertical lower");
    near(v.maxAgl, 60d, 1e-9, "vertical upper");
    Grid.Point first = v.photos.get(0);
    near(first.alt, 30d, 1e-9, "first column bottom");
    near(first.lat, 35d, 1e-9, "vertical first lat");
    near(first.lon, lonOf(40d), 1e-9, "stand-off to the right");
    Grid.Point secondCol = v.photos.get(4);
    near(secondCol.x, 15d, 1e-9, "second column position");
    near(secondCol.alt, 60d, 1e-9, "second column descends from top");
    near(secondCol.lat, latOf(15d), 1e-9, "second column along facade");

    Grid.Config c = new Grid.Config(Grid.Mode.VERTICAL);
    c.width = 60d;
    c.length = 10d;
    c.alt = 80d;
    c.surfaceDistance = 25d;
    Grid tall = new Grid(c, null);
    check(tall.rows == 8 && tall.shots == 12 && tall.photoCount == 96, "vertical 60 m facade counts");
    near(tall.step, 60d / 7d, 1e-9, "vertical 60 m column spacing");
    near(tall.total, 620d, 1e-6, "vertical 60 m route length");
    near(tall.photos.get(0).lon, lonOf(25d), 1e-9, "25 m stand-off");
    near(tall.photos.get(0).alt, 10d, 1e-9, "tall lower");
    near(tall.rows * tall.shots, tall.photoCount, 1e-9, "vertical count product");

    Grid.Config narrow = new Grid.Config(Grid.Mode.VERTICAL);
    narrow.width = 5d;
    Grid n = new Grid(narrow, null);
    check(n.rows == 1 && n.step == 0d && n.photoCount == 4, "single vertical column");
    near(n.photos.get(0).x, 2.5d, 1e-9, "single column centred");
    near(n.total, 30d, 1e-6, "single column length");

    Grid.Config bad = new Grid.Config(Grid.Mode.VERTICAL);
    bad.length = 60d;
    bad.alt = 60d;
    try {
      new Grid(bad, null);
      throw new AssertionError("upper not above lower accepted");
    } catch (IllegalArgumentException e) {
      check(e.getMessage().contains("upper > lower"), "vertical bounds message");
    }
    Grid.Config far = new Grid.Config(Grid.Mode.VERTICAL);
    far.surfaceDistance = 4d;
    try {
      new Grid(far, null);
      throw new AssertionError("surface distance 4 accepted");
    } catch (IllegalArgumentException ok) {
    }
  }

  static void stopAndShoot() {
    Grid.Config c = new Grid.Config();
    c.trigger = Grid.Trigger.STOP_AND_SHOOT;
    Grid s = new Grid(c, null);
    check(s.stopAndShoot, "stop-and-shoot flag");
    near(s.gap, s.nominalGap, 1e-9, "no 95% lead when stopping");
    check(s.shots == 15 && s.photoCount == 120, "STI photos");
    near(s.surveySeconds, 1910d / 4d + 120d * 5d, 1e-6, "STI survey seconds");
    near(s.missionSeconds, 1910d / 4d + 20d + 40d + 150d / 4d + 120d * 5d, 1e-6, "STI mission seconds");
    check(s.flightsNeeded == 2, "STI needs second pack");
    check(hasCheck(s, Grid.Check.WARN, "what-if"), "STI what-if warning");

    Grid.Run r = s.new Run();
    r.advance(0.1d);
    check(r.taken == 1 && r.distance == 0d, "STI captures first photo immediately");
    near(r.dwellRemaining(), 4.9d, 1e-9, "STI first dwell");
    double toSecond = 4.9d + s.photos.get(1).d / s.speed;
    r.advance(toSecond);
    check(r.taken == 2, "STI second photo after dwell and travel: " + r.taken);
    near(r.distance, s.photos.get(1).d, 1e-7, "STI arrives at second photo");
    near(r.dwellRemaining(), 5d, 1e-7, "STI second dwell");
    r.advance(100000d);
    check(r.done() && r.taken == s.photoCount, "STI completes");
    near(r.elapsed, s.surveySeconds, 1e-3, "STI elapsed matches survey time");
  }

  static void terrainParsingAndSampling() {
    Terrain regular = Terrain.parse(
        "# synthetic\nlat,lon,elev_m\n35.0,-95.0,100\n35.01,-95.0,100\n35.0,-94.99,110\n35.01,-94.99,110\n");
    check(regular.sampleCount == 4 && regular.isRegularGrid(), "regular DEM detection");
    near(regular.minElev, 100d, 1e-9, "DEM min");
    near(regular.maxElev, 110d, 1e-9, "DEM max");
    check(regular.covers(35.005, -94.995), "DEM inside coverage");
    check(!regular.covers(36d, -95d), "DEM outside coverage");
    near(regular.sample(35.005, -94.995), 105d, 1e-9, "bilinear centre");
    near(regular.sample(35.0025, -94.9925), 107.5d, 1e-9, "bilinear quarter");
    near(regular.sample(36d, -95d), 100d, 1e-9, "bilinear clamps outside");

    Terrain constant = Terrain.parse("35,-95,120");
    check(constant.sampleCount == 1 && constant.isConstant(), "constant DEM");
    near(constant.sample(10d, 20d), 120d, 1e-9, "constant sample anywhere");
    check(constant.covers(-80d, 179d), "constant covers anywhere");

    Terrain irregular = Terrain.parse("35.0;-95.0;100\n35.001 -95.0 110\n35.0,-94.999,120\n");
    check(!irregular.isRegularGrid(), "irregular DEM");
    near(irregular.sample(35d, -95d), 100d, 1e-9, "IDW exact sample");
    check(irregular.covers(35.0005, -94.9995) && !irregular.covers(35.1, -95d), "irregular coverage bbox");

    String[] bad = {"1,2", "95,0,100\n35,-95,100", "35,-95,10000", "35,-95,100\n35,-95,101", "lat,lon,elev\nfoo,bar,baz"};
    for (String s : bad) {
      try {
        Terrain.parse(s);
        throw new AssertionError("bad terrain accepted: " + s);
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  static void terrainAwarePlanning() {
    Terrain dem = Terrain.parse(demCsv(100d, 0.04d, 0.02d));
    check(dem.sampleCount == 25 && dem.isRegularGrid(), "synthetic regular DEM");
    Grid.Config c = new Grid.Config();
    c.terrainAware = true;
    Grid g = new Grid(c, dem);
    check(g.terrainUsed && !g.terrainOutside && g.terrainAware, "terrain used and covered");
    near(g.takeoffGround, 100d, 1e-6, "takeoff ground");
    near(g.minRelAlt, 60d, 1e-6, "terrain min relative altitude");
    near(g.maxRelAlt, 60d + 0.04d * 220d + 0.02d * 150d, 1e-6, "terrain max relative altitude");
    near(g.groundMin, 100d, 1e-6, "route ground min");
    near(g.groundMax, 100d + 0.04d * 220d + 0.02d * 150d, 1e-6, "route ground max");
    near(g.maxAbsAlt, 160d + 0.04d * 220d + 0.02d * 150d, 1e-6, "max absolute altitude");
    near(g.suggestedRth, g.maxAbsAlt + 40d, 1e-6, "suggested RTH");
    near(g.photos.get(0).ground, 100d, 1e-6, "first photo ground");
    near(g.photos.get(0).absAlt, 160d, 1e-6, "first photo absolute");
    near(g.photos.get(0).relAlt, 60d, 1e-6, "first photo relative");
    check(hasCheck(g, Grid.Check.OK, "Terrain: 25 samples"), "terrain check line");
    check(hasCheck(g, Grid.Check.WARN, "122 m / 400 ft"), "terrain RTH flagged above 122 m");
    check(g.geo().contains("\"ground_msl_m\""), "terrain properties in GeoJSON");

    // A single sample means constant ground elevation.
    Grid flatTerrain = new Grid(c, Terrain.parse("35,-95,120"));
    check(flatTerrain.terrainUsed && !flatTerrain.terrainOutside, "constant DEM used");
    near(flatTerrain.takeoffGround, 120d, 1e-9, "constant takeoff");
    near(flatTerrain.minRelAlt, 60d, 1e-9, "constant rel min");
    near(flatTerrain.maxRelAlt, 60d, 1e-9, "constant rel max");
    check(hasCheck(flatTerrain, Grid.Check.INFO, "one sample"), "constant DEM note");

    // DEM too small for the route.
    StringBuilder small = new StringBuilder("lat,lon,elev_m\n");
    for (double n : new double[] {0, 100})
      for (double e : new double[] {0, 100})
        small.append(String.format(Locale.US, "%.8f,%.8f,100\n", latOf(n), lonOf(e)));
    Grid outside = new Grid(c, Terrain.parse(small.toString()));
    check(outside.terrainUsed && outside.terrainOutside, "outside coverage detected");
    check(hasCheck(outside, Grid.Check.WARN, "outside the terrain CSV coverage"), "coverage warning");

    // Low terrain-aware altitude.
    Grid.Config low = new Grid.Config();
    low.terrainAware = true;
    low.alt = 50d;
    Grid lowTerrain = new Grid(low, dem);
    check(lowTerrain.rows > 0, "low terrain plan built");
    check(hasCheck(lowTerrain, Grid.Check.WARN, "below 60 m AGL"), "terrain low altitude warning");

    // Rising terrain breaks the 500 m relative limit and the suggested RTH cap.
    Grid steep = new Grid(c, Terrain.parse(demCsv(100d, 2.5d, 0d)));
    check(steep.maxRelAlt > 500d, "steep terrain exceeds 500 m relative");
    check(hasCheck(steep, Grid.Check.WARN, "500 m upper terrain limit"), "upper terrain limit warning");
    check(hasCheck(steep, Grid.Check.WARN, "refuses a GoHome height above 500 m"), "RTH 500 m warning");

    // Falling terrain breaks the -200 m relative limit.
    Grid falling = new Grid(c, Terrain.parse(demCsv(100d, -1.5d, 0d)));
    check(falling.minRelAlt < -200d, "falling terrain under -200 m relative");
    check(hasCheck(falling, Grid.Check.WARN, "200 m lower terrain limit"), "lower terrain limit warning");

    // Terrain-aware vertical mode uses the stand-off ground elevation.
    Grid.Config vc = new Grid.Config(Grid.Mode.VERTICAL);
    vc.terrainAware = true;
    Grid vt = new Grid(vc, dem);
    check(vt.terrainUsed && !vt.terrainOutside, "vertical terrain used");
    near(vt.takeoffGround, dem.sample(35d, -95d), 1e-9, "vertical takeoff at facade origin");
    check(vt.photos.get(0).absAlt > 130d, "vertical absolute altitude includes ground");
  }

  static void warningsAndLimits() {
    Grid.Config lowOverlap = new Grid.Config();
    lowOverlap.frontOverlap = 55d;
    lowOverlap.sideOverlap = 55d;
    Grid lo = new Grid(lowOverlap, null);
    check(hasCheck(lo, Grid.Check.WARN, "low-overlap"), "low overlap warning");

    Grid.Config fast = new Grid.Config();
    fast.speed = 10d;
    Grid fg = new Grid(fast, null);
    check(fg.maxTimedSpeed < 10d, "cadence limit below speed");
    check(hasCheck(fg, Grid.Check.WARN, "limits timed-trigger speed"), "cadence warning");

    Grid.Config slowCadence = new Grid.Config();
    slowCadence.writeSec = 4d;
    Grid sg = new Grid(slowCadence, null);
    check(sg.maxTimedSpeed < 4d, "4 s cadence limits default speed");
    check(hasCheck(sg, Grid.Check.WARN, "limits timed-trigger speed"), "4 s cadence warning");
    slowCadence.speed = 3d;
    Grid okCadence = new Grid(slowCadence, null);
    check(!hasCheck(okCadence, Grid.Check.WARN, "limits timed-trigger speed"), "3 m/s fits 4 s cadence");

    Grid.Config lowVert = new Grid.Config(Grid.Mode.VERTICAL);
    lowVert.width = 20d;
    lowVert.length = 3d;
    lowVert.alt = 20d;
    Grid lv = new Grid(lowVert, null);
    check(hasCheck(lv, Grid.Check.WARN, "5 m low-altitude"), "below 5 m warning");

    Grid.Config highVert = new Grid.Config(Grid.Mode.VERTICAL);
    highVert.width = 60d;
    highVert.length = 30d;
    highVert.alt = 150d;
    Grid hv = new Grid(highVert, null);
    check(hasCheck(hv, Grid.Check.WARN, "FAA 400 ft"), "122 m altitude warning");

    Grid.Config battery = new Grid.Config();
    battery.batteryMinutes = 1d;
    Grid bg = new Grid(battery, null);
    check(bg.flightsNeeded == 10, "battery pack count: " + bg.flightsNeeded);
    check(hasCheck(bg, Grid.Check.INFO, "10 packs / flights"), "battery info line");

    String[] invalid = {"speed", "heading", "alt", "width", "lat", "write", "battery"};
    for (String which : invalid) {
      Grid.Config c = new Grid.Config();
      if (which.equals("speed")) c.speed = 0.4d;
      if (which.equals("heading")) c.heading = 360d;
      if (which.equals("alt")) c.alt = 121d;
      if (which.equals("width")) c.width = 5d;
      if (which.equals("lat")) c.lat = 81d;
      if (which.equals("write")) c.writeSec = 0.5d;
      if (which.equals("battery")) c.batteryMinutes = 0.5d;
      try {
        new Grid(c, null);
        throw new AssertionError("invalid config accepted: " + which);
      } catch (IllegalArgumentException expected) {
      }
    }
    Grid.Config cap = new Grid.Config();
    cap.width = 2000d;
    cap.length = 2000d;
    cap.alt = 10d;
    cap.frontOverlap = 95d;
    cap.sideOverlap = 95d;
    try {
      new Grid(cap, null);
      throw new AssertionError("photo cap not enforced");
    } catch (IllegalArgumentException e) {
      check(e.getMessage().contains("15,000 photos"), "photo cap message");
    }
  }

  static void presetRoundTrip() {
    for (Grid.Mode m : Grid.Mode.values()) {
      Grid.Config c = new Grid.Config(m);
      c.camera = m == Grid.Mode.ORBIT ? CameraSpec.GENERIC_22 : CameraSpec.AIR_2S;
      c.trigger = m == Grid.Mode.VERTICAL ? Grid.Trigger.STOP_AND_SHOOT : Grid.Trigger.DISTANCE;
      c.writeSec = 3.5d;
      c.batteryMinutes = 22d;
      c.victoryLap = m == Grid.Mode.LINEAR;
      c.terrainAware = true;
      c.heading = 123.5d;
      c.passes = 12;
      c.imagesPerOrbit = 18;
      c.orbitPlanes = 3;
      c.surfaceDistance = 55.5d;
      Grid.Config d = Grid.Config.decode(c.encode());
      check(d.mode == c.mode && d.camera == c.camera && d.trigger == c.trigger, "preset enum/identity fields: " + m);
      check(d.writeSec == c.writeSec && d.batteryMinutes == c.batteryMinutes, "preset numbers: " + m);
      check(d.width == c.width && d.length == c.length && d.alt == c.alt && d.speed == c.speed, "preset geometry: " + m);
      check(d.frontOverlap == c.frontOverlap && d.sideOverlap == c.sideOverlap && d.heading == c.heading, "preset overlap/bearing: " + m);
      check(d.lat == c.lat && d.lon == c.lon, "preset origin: " + m);
      check(d.passes == c.passes && d.imagesPerOrbit == c.imagesPerOrbit && d.orbitPlanes == c.orbitPlanes, "preset integers: " + m);
      check(d.surfaceDistance == c.surfaceDistance && d.victoryLap == c.victoryLap && d.terrainAware == c.terrainAware, "preset extras: " + m);
    }
    String[] bad = {null, "", "v2|x", "v1|GRID|air2s|DISTANCE|2"};
    for (String s : bad) {
      try {
        Grid.Config.decode(s);
        throw new AssertionError("bad preset accepted");
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  static void exports() {
    Grid g = new Grid(new Grid.Config(), null);
    String geo = g.geo();
    check(geo.startsWith("{\"type\":\"FeatureCollection\",\"features\":["), "GeoJSON start");
    check(geo.endsWith("]}"), "GeoJSON end");
    check(geo.contains("\"mission_type\":\"GRID\""), "mission type property");
    check(geo.contains("\"photo_count\":120"), "photo count property");
    check(count(geo, "\"type\":\"Feature\"") == 121, "GeoJSON feature count");
    check(count(geo, "\"type\":\"Point\"") == 120, "GeoJSON photo point count");
    check(count(geo, "\"type\":\"LineString\"") == 1, "GeoJSON route count");
    check(!geo.contains("NaN") && !geo.contains("Infinity"), "GeoJSON finite numbers");
    String kml = g.kml();
    check(kml.contains("<kml xmlns=\"http://www.opengis.net/kml/2.2\">"), "KML root");
    check(count(kml, "<Placemark>") == 121, "KML placemarks");
    check(!kml.contains("NaN") && !kml.contains("Infinity"), "KML finite numbers");

    Grid o = new Grid(new Grid.Config(Grid.Mode.ORBIT), null);
    check(o.geo().contains("\"radius_m\":50.00") && o.geo().contains("\"images_per_orbit\":10"), "orbit properties");
    Grid v = new Grid(new Grid.Config(Grid.Mode.VERTICAL), null);
    check(v.geo().contains("\"lower_alt_m\":30.00") && v.geo().contains("\"upper_alt_m\":60.00"), "vertical properties");
    Grid l = new Grid(new Grid.Config(Grid.Mode.LINEAR), null);
    check(l.geo().contains("\"mission_type\":\"LINEAR\""), "linear properties");
    check(v.kml().contains("above takeoff 30.0 m"), "vertical KML description");
  }
}
