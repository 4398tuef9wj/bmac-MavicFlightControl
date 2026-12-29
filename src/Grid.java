package media.bmac.mavicflightcontrol;

import static java.lang.Math.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Clean-room survey planner and simulator for the DJI Air 2S.
 *
 * Modes mirror the mission types exposed by Map Pilot Pro for virtual-stick
 * aircraft (Grid, Linear, Orbit, Vertical). Geometry, estimates, checks and
 * output are original implementations based on documented behaviour; this is
 * a planning/simulation preview only and never produces flight commands.
 */
public final class Grid {
  public enum Mode { GRID, LINEAR, ORBIT, VERTICAL }
  public enum Trigger { DISTANCE, STOP_AND_SHOOT }

  public static final int MAX_PHOTOS = 15000;
  public static final double STOP_DWELL_SECONDS = 5.0d;
  public static final double TRIGGER_LEAD = 0.95d;
  public static final double DEFAULT_BATTERY_MIN = 15.0d;
  public static final double MAX_REL_ALT_M = 500.0d;
  public static final double MIN_REL_ALT_M = -200.0d;
  public static final double FAA_ALT_M = 122.0d;
  public static final double LOW_ALT_M = 5.0d;
  public static final double TERRAIN_LOW_ALT_M = 60.0d;
  private static final double EARTH_R = 6378137.0d;

  public static final class Config {
    public Mode mode = Mode.GRID;
    public CameraSpec camera = CameraSpec.AIR_2S;
    public Trigger trigger = Trigger.DISTANCE;
    public double width = 150d, length = 220d, alt = 60d, speed = 4d;
    public double frontOverlap = 75d, sideOverlap = 75d, heading = 0d, lat = 35d, lon = -95d;
    public int passes = 0;
    public int imagesPerOrbit = 10;
    public int orbitPlanes = 1;
    public double surfaceDistance = 40d;
    public double writeSec = 2.0d;
    public double batteryMinutes = DEFAULT_BATTERY_MIN;
    public boolean victoryLap = false;
    public boolean terrainAware = false;

    public Config() {}

    public Config(Mode mode) {
      this.mode = mode == null ? Mode.GRID : mode;
      if (this.mode == Mode.ORBIT) {
        width = 50d; length = 20d; alt = 60d;
        imagesPerOrbit = 10; orbitPlanes = 1;
      } else if (this.mode == Mode.VERTICAL) {
        width = 60d; length = 30d; alt = 60d; surfaceDistance = 40d;
      }
    }

    /** Stable one-line encoding used by on-device presets. */
    public String encode() {
      StringBuilder b = new StringBuilder("v1");
      b.append('|').append(mode.name()).append('|').append(camera.id).append('|').append(trigger.name());
      double[] nums = {writeSec, batteryMinutes, width, length, alt, speed, frontOverlap, sideOverlap,
          heading, lat, lon};
      for (double v : nums)
        b.append('|').append(Double.toString(v));
      b.append('|').append(passes).append('|').append(imagesPerOrbit).append('|').append(orbitPlanes)
          .append('|').append(Double.toString(surfaceDistance));
      b.append('|').append(victoryLap).append('|').append(terrainAware);
      return b.toString();
    }

    public static Config decode(String s) {
      String[] p = s == null ? new String[0] : s.split("\\|", -1);
      if (p.length < 21 || !p[0].equals("v1"))
        throw new IllegalArgumentException("Preset format not recognised.");
      Config c = new Config(Mode.valueOf(p[1]));
      c.camera = CameraSpec.byId(p[2]);
      c.trigger = Trigger.valueOf(p[3]);
      c.writeSec = Double.parseDouble(p[4]);
      c.batteryMinutes = Double.parseDouble(p[5]);
      c.width = Double.parseDouble(p[6]);
      c.length = Double.parseDouble(p[7]);
      c.alt = Double.parseDouble(p[8]);
      c.speed = Double.parseDouble(p[9]);
      c.frontOverlap = Double.parseDouble(p[10]);
      c.sideOverlap = Double.parseDouble(p[11]);
      c.heading = Double.parseDouble(p[12]);
      c.lat = Double.parseDouble(p[13]);
      c.lon = Double.parseDouble(p[14]);
      c.passes = Integer.parseInt(p[15]);
      c.imagesPerOrbit = Integer.parseInt(p[16]);
      c.orbitPlanes = Integer.parseInt(p[17]);
      c.surfaceDistance = Double.parseDouble(p[18]);
      c.victoryLap = Boolean.parseBoolean(p[19]);
      c.terrainAware = Boolean.parseBoolean(p[20]);
      return c;
    }
  }

  public static final class Point {
    public final double x, y, d;
    public final double alt;      // target height above ground
    public final double lat, lon;
    public final double ground;   // MSL ground elevation; NaN when no terrain is used
    public final double relAlt;   // height above takeoff; NaN? always set (flat == alt)
    public final double absAlt;   // MSL aircraft altitude; NaN when no terrain is used
    Point(double x, double y, double d, double alt, double lat, double lon,
        double ground, double relAlt, double absAlt) {
      this.x = x;
      this.y = y;
      this.d = d;
      this.alt = alt;
      this.lat = lat;
      this.lon = lon;
      this.ground = ground;
      this.relAlt = relAlt;
      this.absAlt = absAlt;
    }
  }

  public static final class Check {
    public static final int OK = 0, INFO = 1, WARN = 2;
    public final int level;
    public final String text;
    Check(int level, String text) {
      this.level = level;
      this.text = text;
    }
    public String tag() {
      return level == WARN ? "WARN" : level == INFO ? "INFO" : "OK";
    }
  }

  public final Config config;
  public final Mode mode;
  public final CameraSpec camera;
  public final Trigger trigger;
  public final double frontOverlap, sideOverlap, width, length, alt, speed, heading, lat, lon;
  public final double lowerAlt, upperAlt;
  public final int passes, imagesPerOrbit, orbitPlanes;
  public final double surfaceDistance, writeSec, batteryMinutes;
  public final double across, along, gsdCm;
  public final double nominalGap, gap;
  public final double step, total;
  public final double surveySeconds, missionSeconds, returnDistance, victoryLapMeters;
  public final double storageMb, maxTimedSpeed;
  public final double minAgl, maxAgl, minRelAlt, maxRelAlt;
  public final double takeoffGround, groundMin, groundMax, maxAbsAlt, suggestedRth;
  public final boolean victoryLap, terrainAware, terrainUsed, terrainOutside, stopAndShoot;
  public final int rows, shots, photoCount, flightsNeeded;
  public final double plotMinX, plotMaxX, plotMinY, plotMaxY;
  public final List<Point> photos = new ArrayList<>();
  public final List<Check> checks = new ArrayList<>();
  public final Terrain terrain;

  private static final class Leg {
    double x1, y1, z1, x2, y2, z2;
    double gx1, gy1, gx2, gy2, lat1, lon1, lat2, lon2;
    double start, len;
  }
  private final List<Leg> legs = new ArrayList<>();
  private final List<double[]> routeLatLon = new ArrayList<>();
  private final List<double[]> routeXY = new ArrayList<>();
  private boolean hasCurrent;
  private double cx, cy, cz, cgx, cgy, clat, clon, cd;

  // -------------------------------------------------------------------------
  // Constructors

  public Grid(double w, double l, double h, double v, double front, double side, double a,
      double latitude, double longitude) {
    this(legacyConfig(w, l, h, v, front, side, a, latitude, longitude), null);
  }

  private static Config legacyConfig(double w, double l, double h, double v, double front,
      double side, double a, double latitude, double longitude) {
    Config c = new Config();
    c.width = w;
    c.length = l;
    c.alt = h;
    c.speed = v;
    c.frontOverlap = front;
    c.sideOverlap = side;
    c.heading = a;
    c.lat = latitude;
    c.lon = longitude;
    return c;
  }

  public Grid(Config c) {
    this(c, null);
  }

  public Grid(Config c, Terrain terrain) {
    if (c == null || c.mode == null || c.camera == null || c.trigger == null)
      throw new IllegalArgumentException("Missing planner settings.");
    if (!(c.speed >= 0.5 && c.speed <= 12 && c.frontOverlap >= 50 && c.frontOverlap <= 95
            && c.sideOverlap >= 50 && c.sideOverlap <= 95 && c.heading >= 0 && c.heading < 360
            && abs(c.lat) <= 80 && abs(c.lon) <= 179 && c.writeSec >= 1 && c.writeSec <= 5
            && c.batteryMinutes >= 1 && c.batteryMinutes <= 120))
      throw new IllegalArgumentException(
          "Check speed (0.5–12 m/s), overlaps (50–95%), bearing (0–<360°), cadence (1–5 s), battery (1–120 min) and coordinates.");
    this.config = c;
    this.mode = c.mode;
    this.camera = c.camera;
    this.trigger = c.trigger;
    this.width = c.width;
    this.length = c.length;
    this.alt = c.alt;
    this.speed = c.speed;
    this.frontOverlap = c.frontOverlap;
    this.sideOverlap = c.sideOverlap;
    this.heading = c.heading;
    this.lat = c.lat;
    this.lon = c.lon;
    this.writeSec = c.writeSec;
    this.batteryMinutes = c.batteryMinutes;
    this.passes = c.passes;
    this.imagesPerOrbit = c.imagesPerOrbit;
    this.orbitPlanes = c.orbitPlanes;
    this.surfaceDistance = c.surfaceDistance;
    this.terrain = terrain;
    this.terrainAware = c.terrainAware;
    this.terrainUsed = c.terrainAware && terrain != null;
    this.stopAndShoot = c.trigger == Trigger.STOP_AND_SHOOT;
    this.victoryLap = c.victoryLap && (mode == Mode.GRID || mode == Mode.LINEAR);
    this.takeoffGround = terrainUsed ? terrain.sample(lat, lon) : Double.NaN;

    double ac, al, gsd, ngap, dgap, nstep, effHeight;
    int nRows, nShots;
    double lapMeters = 0;

    if (mode == Mode.GRID || mode == Mode.LINEAR) {
      if (!(width >= 10 && width <= 2000 && length >= 10 && length <= 2000 && alt >= 10 && alt <= 120))
        throw new IllegalArgumentException(mode == Mode.GRID
            ? "Grid needs width 10–2000 m, length 10–2000 m and height 10–120 m AGL."
            : "Linear needs corridor width 10–2000 m, length 10–2000 m and height 10–120 m AGL.");
      ac = camera.footprintWidth(alt);
      al = camera.footprintLength(alt);
      effHeight = alt;
      gsd = camera.gsdCm(alt);
      double stepNominal = ac * (1d - sideOverlap / 100d);
      if (mode == Mode.GRID) {
        nRows = 1 + (int) ceil(width / stepNominal);
        nstep = nRows > 1 ? width / (nRows - 1) : 0d;
      } else {
        int auto = width <= ac + 1e-9 ? 1 : 1 + (int) ceil(width / stepNominal);
        if (passes == 0) {
          nRows = auto;
        } else {
          if (passes < 1 || passes > 50)
            throw new IllegalArgumentException("Passes must be 0 (auto) or 1–50.");
          if (passes == 1) {
            if (width > ac + 1e-9)
              throw new IllegalArgumentException(String.format(Locale.US,
                  "One pass covers up to %.1f m width at %d m height. Use at least %d passes or fly higher.",
                  ac, (int) alt, auto));
            nRows = 1;
          } else {
            double spacing = width / (passes - 1);
            if (spacing > stepNominal + 1e-9)
              throw new IllegalArgumentException(String.format(Locale.US,
                  "%d passes leave %.1f m between tracks; %d%% side overlap needs %.1f m or less. Use at least %d passes.",
                  passes, spacing, (int) sideOverlap, stepNominal, auto));
            nRows = passes;
          }
        }
        nstep = nRows > 1 ? width / (nRows - 1) : 0d;
      }
      ngap = al * (1d - frontOverlap / 100d);
      dgap = ngap * (stopAndShoot ? 1d : TRIGGER_LEAD);
      nShots = 1 + (int) floor(length / dgap + 1e-9);
      checkPhotoCount((long) nRows * nShots);
      rows = nRows;
      shots = nShots;
      step = nstep;
      nominalGap = ngap;
      gap = dgap;
      across = ac;
      along = al;
      gsdCm = gsd;
      buildLawnmower(nRows, nstep, mode == Mode.LINEAR);
      if (victoryLap) {
        double before = cd;
        addVictoryLap();
        lapMeters = cd - before;
      }
      lowerAlt = Double.NaN;
      upperAlt = Double.NaN;
      maxTimedSpeed = ngap / writeSec;
    } else if (mode == Mode.ORBIT) {
      if (!(width >= 10 && width <= 500 && length >= 0 && length <= 100 && alt >= 10 && alt <= 500
              && imagesPerOrbit >= 3 && imagesPerOrbit <= 120 && orbitPlanes >= 1 && orbitPlanes <= 20))
        throw new IllegalArgumentException(
            "Orbit needs radius 10–500 m, base altitude 10–500 m, plane spacing 0–100 m, images/orbit 3–120 and planes 1–20.");
      if (alt + (orbitPlanes - 1) * length > 500 + 1e-9)
        throw new IllegalArgumentException("Top orbit plane exceeds 500 m AGL.");
      checkPhotoCount((long) imagesPerOrbit * orbitPlanes);
      ac = camera.footprintWidth(alt);
      al = camera.footprintLength(alt);
      effHeight = alt;
      gsd = camera.gsdCm(alt);
      ngap = 2d * PI * width / imagesPerOrbit;
      dgap = ngap;
      nstep = orbitPlanes > 1 ? length : 0d;
      checkPhotoCount((long) imagesPerOrbit * orbitPlanes);
      rows = orbitPlanes;
      shots = imagesPerOrbit;
      step = nstep;
      nominalGap = ngap;
      gap = dgap;
      across = ac;
      along = al;
      gsdCm = gsd;
      for (int p = 0; p < orbitPlanes; p++) {
        double z = alt + p * length;
        for (int k = 0; k < imagesPerOrbit; k++) {
          double ang = 2d * PI * k / imagesPerOrbit;
          double x = width * sin(ang), y = width * cos(ang);
          if (p == 0 && k == 0)
            start(x, y, z, x, y);
          else
            moveTo(x, y, z, x, y);
          addPhoto();
        }
        // Close the full circle before climbing to the next plane (or returning).
        moveTo(0, width, z, 0, width);
        if (p + 1 < orbitPlanes)
          moveTo(0, width, z + length, 0, width);
      }
      lowerAlt = Double.NaN;
      upperAlt = Double.NaN;
      maxTimedSpeed = ngap / writeSec;
    } else { // VERTICAL
      double facade = width;
      double lower = length;
      double upper = alt;
      if (!(facade >= 5 && facade <= 1000 && lower >= 1 && lower <= 499 && upper >= 5 && upper <= 500
              && lower < upper && surfaceDistance >= 5 && surfaceDistance <= 200))
        throw new IllegalArgumentException(
            "Vertical needs facade length 5–1000 m, lower 1–499 m, upper 5–500 m (upper > lower) and surface distance 5–200 m.");
      ac = camera.footprintWidth(surfaceDistance);
      al = camera.footprintLength(surfaceDistance);
      effHeight = surfaceDistance;
      gsd = camera.gsdCm(surfaceDistance);
      double dx = ac * (1d - sideOverlap / 100d);
      int cols = facade <= dx + 1e-9 ? 1 : 1 + (int) ceil(facade / dx);
      nstep = cols > 1 ? facade / (cols - 1) : 0d;
      ngap = al * (1d - frontOverlap / 100d);
      dgap = ngap * (stopAndShoot ? 1d : TRIGGER_LEAD);
      double span = upper - lower;
      nShots = 1 + (int) floor(span / dgap + 1e-9);
      checkPhotoCount((long) cols * nShots);
      rows = cols;
      shots = nShots;
      step = nstep;
      nominalGap = ngap;
      gap = dgap;
      across = ac;
      along = al;
      gsdCm = gsd;
      lowerAlt = lower;
      upperAlt = upper;
      for (int j = 0; j < cols; j++) {
        double colX = cols == 1 ? facade / 2d : j * nstep;
        boolean up = (j % 2 == 0);
        double zStart = up ? lower : upper;
        double zEnd = up ? upper : lower;
        double dir = up ? 1d : -1d;
        if (j == 0)
          start(colX, zStart, zStart, surfaceDistance, colX);
        else
          moveTo(colX, zStart, zStart, surfaceDistance, colX);
        addPhoto();
        for (int k = 1; k < nShots; k++) {
          double z = zStart + dir * k * dgap;
          z = max(lower, min(upper, z));
          moveTo(colX, z, z, surfaceDistance, colX);
          addPhoto();
        }
        moveTo(colX, zEnd, zEnd, surfaceDistance, colX);
      }
      maxTimedSpeed = ngap / writeSec;
    }

    if (effHeight < 0)
      throw new IllegalStateException();

    // Terrain profile / altitude extremes, sampled every ~30 m along the route.
    double loAgl = Double.POSITIVE_INFINITY, hiAgl = Double.NEGATIVE_INFINITY;
    double loRel = Double.POSITIVE_INFINITY, hiRel = Double.NEGATIVE_INFINITY;
    double loG = Double.POSITIVE_INFINITY, hiG = Double.NEGATIVE_INFINITY, hiAbs = Double.NEGATIVE_INFINITY;
    boolean outside = false;
    for (Point p : photos) {
      loAgl = min(loAgl, p.alt);
      hiAgl = max(hiAgl, p.alt);
      loRel = min(loRel, p.relAlt);
      hiRel = max(hiRel, p.relAlt);
      if (terrainUsed) {
        loG = min(loG, p.ground);
        hiG = max(hiG, p.ground);
        hiAbs = max(hiAbs, p.absAlt);
      }
    }
    for (Leg leg : legs) {
      int n = max(1, (int) ceil(leg.len / Terrain.SAMPLE_STEP_M));
      for (int s = 0; s <= n; s++) {
        double t = s / (double) n;
        double agl = leg.z1 + (leg.z2 - leg.z1) * t;
        loAgl = min(loAgl, agl);
        hiAgl = max(hiAgl, agl);
        if (terrainUsed) {
          double la = leg.lat1 + (leg.lat2 - leg.lat1) * t;
          double lo = leg.lon1 + (leg.lon2 - leg.lon1) * t;
          if (!terrain.covers(la, lo))
            outside = true;
          double g = terrain.sample(la, lo);
          double rel = agl + g - takeoffGround;
          loRel = min(loRel, rel);
          hiRel = max(hiRel, rel);
          loG = min(loG, g);
          hiG = max(hiG, g);
          hiAbs = max(hiAbs, g + agl);
        } else {
          loRel = min(loRel, agl);
          hiRel = max(hiRel, agl);
        }
      }
    }
    if (!(loAgl <= hiAgl)) { // zero-length route fallback
      loAgl = hiAgl = min(loAgl, alt);
      loRel = hiRel = loAgl;
    }
    if (terrainUsed) {
      groundMin = loG;
      groundMax = hiG;
      maxAbsAlt = hiAbs;
      suggestedRth = hiAbs + 40d;
    } else {
      groundMin = Double.NaN;
      groundMax = Double.NaN;
      maxAbsAlt = Double.NaN;
      suggestedRth = Double.NaN;
    }
    terrainOutside = outside;
    minAgl = loAgl;
    maxAgl = hiAgl;
    minRelAlt = loRel;
    maxRelAlt = hiRel;

    total = cd;
    victoryLapMeters = lapMeters;
    returnDistance = hasCurrent ? hypot(cgx, cgy) : 0d;
    photoCount = photos.size();
    surveySeconds = total / speed + (stopAndShoot ? photoCount * STOP_DWELL_SECONDS : 0d);
    double climb = maxAgl / 3d;
    double descent = maxAgl / 1.5d;
    missionSeconds = total / speed + climb + descent + returnDistance / speed
        + (stopAndShoot ? photoCount * STOP_DWELL_SECONDS : 0d);
    flightsNeeded = max(1, (int) ceil(missionSeconds / (batteryMinutes * 60d) - 1e-9));
    storageMb = photoCount * camera.imageMb();

    double minX, maxX, minY, maxY;
    if (mode == Mode.ORBIT) {
      minX = minY = -width;
      maxX = maxY = width;
    } else if (mode == Mode.VERTICAL) {
      minX = 0; maxX = width; minY = lowerAlt; maxY = upperAlt;
    } else {
      minX = 0; maxX = width; minY = 0; maxY = length;
    }
    for (Leg leg : legs) {
      minX = min(minX, min(leg.x1, leg.x2));
      maxX = max(maxX, max(leg.x1, leg.x2));
      minY = min(minY, min(leg.y1, leg.y2));
      maxY = max(maxY, max(leg.y1, leg.y2));
    }
    for (Point p : photos) {
      minX = min(minX, p.x);
      maxX = max(maxX, p.x);
      minY = min(minY, p.y);
      maxY = max(maxY, p.y);
    }
    plotMinX = minX;
    plotMaxX = maxX;
    plotMinY = minY;
    plotMaxY = maxY;

    buildChecks();
  }

  private static void checkPhotoCount(long n) {
    if (n > MAX_PHOTOS)
      throw new IllegalArgumentException("More than 15,000 photos. Split the survey.");
  }

  // -------------------------------------------------------------------------
  // Route building

  private double[] geo(double gx, double gy) {
    double a = toRadians(heading);
    double north = gy * cos(a) - gx * sin(a);
    double east = gx * cos(a) + gy * sin(a);
    return new double[] {lat + toDegrees(north / EARTH_R),
        lon + toDegrees(east / (EARTH_R * cos(toRadians(lat))))};
  }

  private void start(double plotX, double plotY, double agl, double gx, double gy) {
    cx = plotX; cy = plotY; cz = agl; cgx = gx; cgy = gy;
    double[] ll = geo(gx, gy);
    clat = ll[0]; clon = ll[1];
    cd = 0d;
    hasCurrent = true;
    routeLatLon.clear();
    routeLatLon.add(new double[] {clat, clon});
    routeXY.clear();
    routeXY.add(new double[] {plotX, plotY});
  }

  private void moveTo(double plotX, double plotY, double agl, double gx, double gy) {
    if (!hasCurrent) {
      start(plotX, plotY, agl, gx, gy);
      return;
    }
    double dx = plotX - cx, dyPlot = plotY - cy, dz = agl - cz;
    double len = mode == Mode.VERTICAL ? hypot(dx, dz) : sqrt(dx * dx + dyPlot * dyPlot + dz * dz);
    double[] ll = geo(gx, gy);
    if (len > 1e-9) {
      Leg leg = new Leg();
      leg.x1 = cx; leg.y1 = cy; leg.z1 = cz;
      leg.x2 = plotX; leg.y2 = plotY; leg.z2 = agl;
      leg.gx1 = cgx; leg.gy1 = cgy; leg.gx2 = gx; leg.gy2 = gy;
      leg.lat1 = clat; leg.lon1 = clon; leg.lat2 = ll[0]; leg.lon2 = ll[1];
      leg.start = cd;
      leg.len = len;
      legs.add(leg);
      cd += len;
      routeLatLon.add(new double[] {ll[0], ll[1]});
      routeXY.add(new double[] {plotX, plotY});
    }
    cx = plotX; cy = plotY; cz = agl; cgx = gx; cgy = gy; clat = ll[0]; clon = ll[1];
  }

  private Point makePoint(double plotX, double plotY, double d, double agl, double la, double lo,
      double gx, double gy) {
    double ground = Double.NaN, rel, abs = Double.NaN;
    if (terrainUsed) {
      ground = terrain.sample(la, lo);
      rel = agl + ground - takeoffGround;
      abs = ground + agl;
    } else {
      rel = agl;
    }
    return new Point(plotX, plotY, d, agl, la, lo, ground, rel, abs);
  }

  private void addPhoto() {
    if (photos.size() >= MAX_PHOTOS)
      throw new IllegalArgumentException("More than 15,000 photos. Split the survey.");
    photos.add(makePoint(cx, cy, cd, cz, clat, clon, cgx, cgy));
  }

  private void buildLawnmower(int nRows, double stepMeters, boolean centerIfSingle) {
    double ds = gap;
    for (int i = 0; i < nRows; i++) {
      double x = (nRows == 1 && centerIfSingle) ? width / 2d : i * stepMeters;
      int dir = (i % 2 == 0) ? 1 : -1;
      double yStart = dir == 1 ? 0d : length;
      if (i == 0)
        start(x, yStart, alt, x, yStart);
      else
        moveTo(x, yStart, alt, x, yStart);
      addPhoto();
      for (int k = 1; k < shots; k++) {
        double y = yStart + dir * k * ds;
        y = max(0d, min(length, y));
        moveTo(x, y, alt, x, y);
        addPhoto();
      }
      double yEnd = dir == 1 ? length : 0d;
      moveTo(x, yEnd, alt, x, yEnd);
    }
  }

  private void addVictoryLap() {
    double endY = cy;
    if (abs(cx - width) > 1e-9)
      moveTo(width, endY, alt, width, endY);
    if (endY <= 1e-9) {
      moveTo(0, 0, alt, 0, 0);
      moveTo(0, length, alt, 0, length);
      moveTo(width, length, alt, width, length);
      moveTo(width, 0, alt, width, 0);
    } else {
      moveTo(0, length, alt, 0, length);
      moveTo(0, 0, alt, 0, 0);
      moveTo(width, 0, alt, width, 0);
      moveTo(width, length, alt, width, length);
    }
  }

  // -------------------------------------------------------------------------
  // Plot marker / polyline

  public Point at(double d) {
    if (photos.isEmpty())
      return null;
    if (legs.isEmpty())
      return photos.get(0);
    d = max(0d, min(total, d));
    int lo = 0, hi = legs.size() - 1;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      Leg leg = legs.get(mid);
      if (leg.start + leg.len < d - 1e-12)
        lo = mid + 1;
      else
        hi = mid;
    }
    Leg l = legs.get(lo);
    double t = l.len <= 1e-12 ? 0d : max(0d, min(1d, (d - l.start) / l.len));
    double x = l.x1 + (l.x2 - l.x1) * t;
    double y = l.y1 + (l.y2 - l.y1) * t;
    double z = l.z1 + (l.z2 - l.z1) * t;
    double la = l.lat1 + (l.lat2 - l.lat1) * t;
    double lo2 = l.lon1 + (l.lon2 - l.lon1) * t;
    double gx = l.gx1 + (l.gx2 - l.gx1) * t;
    double gy = l.gy1 + (l.gy2 - l.gy1) * t;
    return makePoint(x, y, d, z, la, lo2, gx, gy);
  }

  public List<double[]> routeLatLon() {
    return routeLatLon;
  }

  public List<double[]> routeXY() {
    return routeXY;
  }

  // -------------------------------------------------------------------------
  // Simulation

  public final class Run {
    public double distance;
    public int taken;
    public double elapsed;
    private double dwell;

    public void advance(double seconds) {
      if (!(seconds >= 0))
        throw new IllegalArgumentException();
      if (done())
        return;
      if (stopAndShoot) {
        double budget = seconds;
        while (budget > 1e-9) {
          if (dwell > 1e-9) {
            double use = min(dwell, budget);
            dwell -= use;
            budget -= use;
            if (dwell > 1e-9)
              break;
          }
          if (taken < photos.size()) {
            double nextD = photos.get(taken).d;
            if (distance < nextD - 1e-9) {
              double need = (nextD - distance) / speed;
              if (budget >= need) {
                budget -= need;
                distance = nextD;
              } else {
                distance += speed * budget;
                budget = 0;
              }
            }
            if (distance >= nextD - 1e-9) {
              distance = nextD;
              taken++;
              dwell = STOP_DWELL_SECONDS;
              continue;
            }
          } else {
            double remain = (total - distance) / speed;
            if (budget >= remain) {
              budget -= remain;
              distance = total;
              break;
            }
            distance += speed * budget;
            budget = 0;
          }
        }
        elapsed += seconds - budget;
      } else {
        double before = distance;
        distance = min(total, distance + speed * seconds);
        while (taken < photos.size() && photos.get(taken).d <= distance + 1e-7)
          taken++;
        elapsed += (distance - before) / speed;
      }
    }

    public void seek(double d) {
      distance = max(0d, min(total, d));
      dwell = 0d;
      elapsed = 0d;
      taken = 0;
      while (taken < photos.size() && photos.get(taken).d <= distance + 1e-7)
        taken++;
    }

    public double dwellRemaining() {
      return dwell;
    }

    public boolean done() {
      return distance >= total - 1e-7 && taken >= photos.size() && dwell <= 1e-9;
    }
  }

  // -------------------------------------------------------------------------
  // Summary and preflight checks

  public String rowLabel() {
    return mode == Mode.ORBIT ? "planes" : mode == Mode.VERTICAL ? "columns" : "passes";
  }

  public String summary() {
    String terrainText = terrainUsed ? "terrain on" : "flat ground";
    String triggerText = trigger == Trigger.DISTANCE ? "95% distance trigger" : "stop & shoot what-if";
    String spacingLine = mode == Mode.ORBIT
        ? String.format(Locale.US, "%d plane%s · %.1f m arc per photo · %s", rows, rows == 1 ? "" : "s",
            nominalGap, triggerText)
        : String.format(Locale.US, "%.1f m tracks · %.1f m photos (nominal %.1f m) · %s", step, gap,
            nominalGap, triggerText);
    return String.format(Locale.US,
        "%d %s · %d photos · %.2f cm/px · %s\n"
            + "Survey %.1f min · mission est. %.1f min · %d pack%s · %.0f MB\n%s",
        rows, rowLabel(), photoCount, gsdCm, terrainText, surveySeconds / 60d,
        missionSeconds / 60d, flightsNeeded, flightsNeeded == 1 ? "" : "s", storageMb, spacingLine);
  }

  public String caption() {
    if (mode == Mode.ORBIT)
      return String.format(Locale.US, "Orbit · %.0f m radius · %.0f° start · %d plane%s",
          width, heading, orbitPlanes, orbitPlanes == 1 ? "" : "s");
    if (mode == Mode.VERTICAL)
      return String.format(Locale.US, "Vertical · %.0f m facade · %.0f–%.0f m AGL · %.0f m stand-off",
          width, lowerAlt, upperAlt, surfaceDistance);
    return String.format(Locale.US, "↑ %.1f° · %.0f × %.0f m", heading, width, length);
  }

  private void add(int level, String text) {
    checks.add(new Check(level, text));
  }

  private void buildChecks() {
    checks.clear();
    add(Check.OK, String.format(Locale.US, "Photos: %d · JPEG storage ≈ %.0f MB.", photoCount, storageMb));
    add(Check.OK, String.format(Locale.US, "Ground resolution: %.2f cm/px at %.0f m %s.", gsdCm,
        mode == Mode.VERTICAL ? surfaceDistance : (mode == Mode.ORBIT ? alt : alt),
        mode == Mode.VERTICAL ? "stand-off" : "AGL"));

    if (mode == Mode.ORBIT) {
      add(Check.INFO, String.format(Locale.US,
          "%d images per orbit × %d plane%s · %.1f m arc between frames.", imagesPerOrbit,
          orbitPlanes, orbitPlanes == 1 ? "" : "s", nominalGap));
    } else {
      boolean warned = false;
      if (frontOverlap < 60 || sideOverlap < 60) {
        add(Check.WARN,
            "Overlap below 60% triggers Map Pilot Pro's low-overlap warning; its advice recommends 80% or more.");
        warned = true;
      }
      if (mode == Mode.GRID && (frontOverlap > 75 || sideOverlap > 75)) {
        add(Check.WARN,
            "Grid overlap above 75%: Map Pilot Pro's Grid preflight blocks uploads above 75% overlap.");
        warned = true;
      }
      if (!warned && (frontOverlap < 80 || sideOverlap < 80)) {
        add(Check.INFO, String.format(Locale.US,
            "Overlap %d/%d%% is below Map Pilot Pro's 80%% recommendation; %s.", (int) frontOverlap,
            (int) sideOverlap, mode == Mode.GRID ? "Grid allows up to 75%" : "planner accepts 50–95%"));
      } else if (!warned) {
        add(Check.OK, String.format(Locale.US, "Overlap %d/%d%% within planner limits.",
            (int) frontOverlap, (int) sideOverlap));
      }
    }

    if (minAgl < LOW_ALT_M - 1e-9)
      add(Check.WARN, String.format(Locale.US,
          "Extremely low altitude: %.1f m AGL is below Map Pilot Pro's 5 m low-altitude warning.",
          minAgl));
    if (terrainUsed && minAgl < TERRAIN_LOW_ALT_M - 1e-9)
      add(Check.WARN, String.format(Locale.US,
          "Terrain Aware below %.0f m AGL is flagged as not recommended by Map Pilot Pro (requested %.1f m).",
          TERRAIN_LOW_ALT_M, minAgl));

    if (terrainUsed) {
      add(Check.OK, String.format(Locale.US,
          "Terrain: %d samples · takeoff %.1f m MSL · route ground %.1f–%.1f m.", terrain.sampleCount,
          takeoffGround, groundMin, groundMax));
      if (terrainOutside)
        add(Check.WARN, "Part of the route lies outside the terrain CSV coverage; terrain adjustment is incomplete.");
      if (terrain.isConstant())
        add(Check.INFO, "Terrain CSV has one sample; it is treated as constant ground elevation.");
      if (maxRelAlt > MAX_REL_ALT_M + 1e-6)
        add(Check.WARN, String.format(Locale.US,
            "Terrain-adjusted altitude reaches %.1f m above takeoff, above Map Pilot Pro's 500 m upper terrain limit.",
            maxRelAlt));
      if (minRelAlt < MIN_REL_ALT_M - 1e-6)
        add(Check.WARN, String.format(Locale.US,
            "Terrain-adjusted altitude drops to %.1f m relative to takeoff, below Map Pilot Pro's 200 m lower terrain limit.",
            minRelAlt));
      add(Check.INFO, String.format(Locale.US,
          "Relative altitude %.1f–%.1f m above takeoff; suggested terrain RTH ≈ %.0f m MSL (max terrain+AGL+40 m).",
          minRelAlt, maxRelAlt, suggestedRth));
      if (suggestedRth > MAX_REL_ALT_M + 1e-6)
        add(Check.WARN,
            "Suggested terrain RTH exceeds 500 m; Map Pilot Pro's terrain preflight refuses a GoHome height above 500 m.");
      if (suggestedRth > FAA_ALT_M + 1e-6)
        add(Check.WARN, String.format(Locale.US,
            "Suggested terrain RTH %.0f m is above 122 m / 400 ft; Map Pilot Pro flags RTH heights above that against the FAA limit. Check local rules.",
            suggestedRth));
    } else {
      add(Check.INFO, terrain == null
          ? "Terrain: flat-ground model (no DEM loaded)."
          : "Terrain: flat-ground model (DEM loaded but terrain aware is off).");
      if (maxRelAlt > MAX_REL_ALT_M + 1e-6)
        add(Check.WARN, String.format(Locale.US,
            "Planned altitude %.1f m exceeds Map Pilot Pro's 500 m limit above takeoff.", maxRelAlt));
    }
    if (maxRelAlt > FAA_ALT_M + 1e-6)
      add(Check.WARN, String.format(Locale.US,
          "Plan reaches %.1f m above takeoff, above Map Pilot Pro's FAA 400 ft (122 m) altitude warning.",
          maxRelAlt));

    if (stopAndShoot) {
      add(Check.WARN,
          "Stop & shoot is a what-if: Map Pilot Pro hides Stop to Image for Air 2S / virtual-stick control (a related error message resource also exists, but its call site was not traced).");
    } else if (speed > maxTimedSpeed + 1e-6) {
      add(Check.WARN, String.format(Locale.US,
          "Photo spacing %.1f m every %.1f s would exceed camera cadence at %.1f m/s; Map Pilot Pro limits timed-trigger speed to %.1f m/s for this plan. Lower speed to %.1f m/s.",
          gap, writeSec, speed, maxTimedSpeed, maxTimedSpeed));
    } else {
      add(Check.OK, String.format(Locale.US,
          "Camera cadence: %.1f s; max timed-trigger speed %.1f m/s (planned %.1f m/s).", writeSec,
          maxTimedSpeed, speed));
    }

    if (missionSeconds > batteryMinutes * 60d + 1e-6)
      add(Check.INFO, String.format(Locale.US,
          "Mission estimate %.1f min exceeds the %.0f min battery allowance; plan %d packs / flights (estimate, not an auto-split).",
          missionSeconds / 60d, batteryMinutes, flightsNeeded));
    else
      add(Check.OK, String.format(Locale.US,
          "Mission estimate %.1f min fits one %.0f min battery allowance.", missionSeconds / 60d,
          batteryMinutes));
    if (victoryLap)
      add(Check.INFO, String.format(Locale.US,
          "Victory Lap adds %.0f m perimeter after the survey; surveys %.1f min, full mission estimate %.1f min.",
          victoryLapMeters, surveySeconds / 60d, missionSeconds / 60d));
  }

  // -------------------------------------------------------------------------
  // Exports (GIS preview files only; never a DJI flight mission)

  private static String f(double v, int dp) {
    return String.format(Locale.US, "%." + dp + "f", v);
  }

  public String geo() {
    StringBuilder b = new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\","
        + "\"properties\":{\"preview\":true,\"simulation_only\":true,\"mission_type\":\"" + mode.name()
        + "\",\"camera\":\"" + camera.id + "\",\"trigger\":\"" + trigger.name() + "\",\"terrain_aware\":"
        + terrainUsed + ",\"height_m\":" + f(mode == Mode.VERTICAL ? upperAlt : alt, 2)
        + ",\"speed_m_s\":" + f(speed, 2) + ",\"front_overlap_pct\":" + f(frontOverlap, 0)
        + ",\"side_overlap_pct\":" + f(sideOverlap, 0) + ",\"photo_count\":" + photoCount
        + ",\"route_length_m\":" + f(total, 2) + ",\"gsd_cm_px\":" + f(gsdCm, 3)
        + ",\"write_cadence_s\":" + f(writeSec, 2) + ",\"estimated_survey_min\":"
        + f(surveySeconds / 60d, 2) + ",\"estimated_mission_min\":" + f(missionSeconds / 60d, 2)
        + ",\"storage_mb\":" + f(storageMb, 1) + ",\"battery_packs_estimate\":" + flightsNeeded
        + ",\"victory_lap\":" + victoryLap);
    if (mode == Mode.ORBIT)
      b.append(",\"radius_m\":").append(f(width, 2)).append(",\"images_per_orbit\":")
          .append(imagesPerOrbit).append(",\"orbit_planes\":").append(orbitPlanes);
    else if (mode == Mode.VERTICAL)
      b.append(",\"facade_length_m\":").append(f(width, 2)).append(",\"lower_alt_m\":")
          .append(f(lowerAlt, 2)).append(",\"upper_alt_m\":").append(f(upperAlt, 2))
          .append(",\"surface_distance_m\":").append(f(surfaceDistance, 2));
    else
      b.append(",\"width_m\":").append(f(width, 2)).append(",\"length_m\":").append(f(length, 2));
    if (terrainUsed)
      b.append(",\"takeoff_ground_m\":").append(f(takeoffGround, 2))
          .append(",\"ground_min_m\":").append(f(groundMin, 2))
          .append(",\"ground_max_m\":").append(f(groundMax, 2))
          .append(",\"rel_alt_min_m\":").append(f(minRelAlt, 2))
          .append(",\"rel_alt_max_m\":").append(f(maxRelAlt, 2))
          .append(",\"suggested_rth_m\":").append(f(suggestedRth, 2));
    b.append("},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
    for (int i = 0; i < routeLatLon.size(); i++) {
      if (i > 0)
        b.append(',');
      b.append('[').append(f(routeLatLon.get(i)[1], 8)).append(',')
          .append(f(routeLatLon.get(i)[0], 8)).append(']');
    }
    b.append("]}}");
    int i = 0;
    for (Point p : photos) {
      b.append(",{\"type\":\"Feature\",\"properties\":{\"photo\":").append(++i)
          .append(",\"alt_agl_m\":").append(f(p.alt, 2)).append(",\"alt_rel_takeoff_m\":")
          .append(f(p.relAlt, 2));
      if (terrainUsed)
        b.append(",\"ground_msl_m\":").append(f(p.ground, 2)).append(",\"abs_alt_msl_m\":")
            .append(f(p.absAlt, 2));
      b.append("},\"geometry\":{\"type\":\"Point\",\"coordinates\":[").append(f(p.lon, 8))
          .append(',').append(f(p.lat, 8)).append("]}}");
    }
    return b.append("]}").toString();
  }

  public String kml() {
    StringBuilder b = new StringBuilder(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>"
            + "<name>bmac-MavicFlightControl preview</name>"
            + "<description>Simulation preview only. Not a flight mission.</description>"
            + "<Style id=\"route\"><LineStyle><color>ff75c2ff</color><width>2</width></LineStyle></Style>"
            + "<Placemark><name>Preview route</name><styleUrl>#route</styleUrl><LineString><tessellate>1</tessellate><coordinates>");
    for (double[] ll : routeLatLon)
      b.append(f(ll[1], 8)).append(',').append(f(ll[0], 8)).append(",0 ");
    b.append("</coordinates></LineString></Placemark>");
    int i = 0;
    for (Point p : photos) {
      b.append("<Placemark><name>Photo ").append(++i).append("</name><description>")
          .append(String.format(Locale.US, "AGL %.1f m; above takeoff %.1f m", p.alt, p.relAlt))
          .append("</description><Point><coordinates>").append(f(p.lon, 8)).append(',')
          .append(f(p.lat, 8)).append(",0</coordinates></Point></Placemark>");
    }
    return b.append("</Document></kml>").toString();
  }
}
