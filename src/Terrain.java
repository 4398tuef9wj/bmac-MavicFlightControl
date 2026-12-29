package media.bmac.mavicflightcontrol;

import java.util.Arrays;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Offline terrain samples. Input rows are: latitude, longitude, ground elevation
 * in metres. A complete regular lat/lon grid is sampled bilinearly; other sets
 * use inverse-distance weighting over the nearest samples.
 *
 * This is a local planning aid, not a certified elevation dataset.
 */
public final class Terrain {
  public static final int MAX_SAMPLES = 20000;
  /** Reviewed terrain profiler samples roughly every 30 m (0.0333 samples per metre). */
  public static final double SAMPLE_STEP_M = 30.0d;

  public final int sampleCount;
  public final double minLat, maxLat, minLon, maxLon, minElev, maxElev;
  private final double[] lat, lon, elev;
  private final boolean regular;
  private final double[] gridLat, gridLon, gridElev;
  private final boolean constant;

  private Terrain(double[] lat, double[] lon, double[] elev, boolean regular,
      double[] gridLat, double[] gridLon, double[] gridElev) {
    this.lat = lat;
    this.lon = lon;
    this.elev = elev;
    this.sampleCount = lat.length;
    this.regular = regular;
    this.gridLat = gridLat;
    this.gridLon = gridLon;
    this.gridElev = gridElev;
    this.constant = sampleCount == 1;
    double loLat = Double.POSITIVE_INFINITY, hiLat = Double.NEGATIVE_INFINITY;
    double loLon = Double.POSITIVE_INFINITY, hiLon = Double.NEGATIVE_INFINITY;
    double loElev = Double.POSITIVE_INFINITY, hiElev = Double.NEGATIVE_INFINITY;
    for (int i = 0; i < sampleCount; i++) {
      loLat = Math.min(loLat, lat[i]);
      hiLat = Math.max(hiLat, lat[i]);
      loLon = Math.min(loLon, lon[i]);
      hiLon = Math.max(hiLon, lon[i]);
      loElev = Math.min(loElev, elev[i]);
      hiElev = Math.max(hiElev, elev[i]);
    }
    minLat = loLat;
    maxLat = hiLat;
    minLon = loLon;
    maxLon = hiLon;
    minElev = loElev;
    maxElev = hiElev;
  }

  public static Terrain parse(String csv) {
    if (csv == null)
      throw new IllegalArgumentException("No terrain text.");
    if (csv.length() > 0 && csv.charAt(0) == '\uFEFF')
      csv = csv.substring(1);
    String[] lines = csv.split("\\r?\\n", -1);
    double[] lat = new double[64], lon = new double[64], elev = new double[64];
    int n = 0;
    boolean firstRow = true;
    for (int lineNo = 0; lineNo < lines.length; lineNo++) {
      String line = lines[lineNo].trim();
      if (line.length() == 0 || line.startsWith("#"))
        continue;
      String[] parts = line.split("[;,\\s]+");
      if (parts.length < 3) {
        if (firstRow && line.toLowerCase(Locale.US).contains("lat"))
          continue;
        throw new IllegalArgumentException(
            "Line " + (lineNo + 1) + ": expected latitude, longitude, elevation_m.");
      }
      double a, b, c;
      try {
        a = Double.parseDouble(parts[0].replace("\"", ""));
        b = Double.parseDouble(parts[1].replace("\"", ""));
        c = Double.parseDouble(parts[2].replace("\"", ""));
      } catch (NumberFormatException ex) {
        if (firstRow && hasLetters(parts[0])) {
          firstRow = false;
          continue;
        }
        throw new IllegalArgumentException(
            "Line " + (lineNo + 1) + ": expected latitude, longitude, elevation_m.");
      }
      firstRow = false;
      if (!(Math.abs(a) <= 90) || !(Math.abs(b) <= 180) || !isFinite(a) || !isFinite(b)
          || !isFinite(c))
        throw new IllegalArgumentException("Line " + (lineNo + 1) + ": value is out of range.");
      if (c < -500 || c > 9000)
        throw new IllegalArgumentException(
            "Line " + (lineNo + 1) + ": elevation must be between -500 and 9000 m.");
      if (n >= MAX_SAMPLES)
        throw new IllegalArgumentException("Terrain CSV is limited to 20,000 samples.");
      if (n == lat.length) {
        int size = lat.length * 2;
        lat = Arrays.copyOf(lat, size);
        lon = Arrays.copyOf(lon, size);
        elev = Arrays.copyOf(elev, size);
      }
      lat[n] = a;
      lon[n] = b;
      elev[n] = c;
      n++;
    }
    if (n == 0)
      throw new IllegalArgumentException("No terrain samples found. Expected latitude, longitude, elevation_m.");
    lat = Arrays.copyOf(lat, n);
    lon = Arrays.copyOf(lon, n);
    elev = Arrays.copyOf(elev, n);

    // Reject duplicate coordinates: they make coverage and interpolation ambiguous.
    for (int i = 0; i < n; i++)
      for (int j = i + 1; j < n; j++)
        if (Math.abs(lat[i] - lat[j]) < 1e-10 && Math.abs(lon[i] - lon[j]) < 1e-10)
          throw new IllegalArgumentException("Duplicate terrain sample at " + lat[i] + ", " + lon[i] + ".");

    TreeSet<Double> uniqueLat = new TreeSet<>(), uniqueLon = new TreeSet<>();
    for (int i = 0; i < n; i++) {
      uniqueLat.add(lat[i]);
      uniqueLon.add(lon[i]);
    }
    double[] gLat = new double[uniqueLat.size()], gLon = new double[uniqueLon.size()];
    int k = 0;
    for (double v : uniqueLat)
      gLat[k++] = v;
    k = 0;
    for (double v : uniqueLon)
      gLon[k++] = v;
    boolean regular = gLat.length >= 2 && gLon.length >= 2
        && (long) gLat.length * (long) gLon.length == n;
    double[] gElev = null;
    if (regular) {
      gElev = new double[n];
      Arrays.fill(gElev, Double.NaN);
      for (int i = 0; i < n; i++) {
        int ri = Arrays.binarySearch(gLat, lat[i]);
        int ci = Arrays.binarySearch(gLon, lon[i]);
        if (ri < 0 || ci < 0) {
          regular = false;
          break;
        }
        int idx = ri * gLon.length + ci;
        if (!Double.isNaN(gElev[idx])) {
          regular = false;
          break;
        }
        gElev[idx] = elev[i];
      }
      if (regular) {
        for (double v : gElev)
          if (Double.isNaN(v)) {
            regular = false;
            break;
          }
      }
    }
    return new Terrain(lat, lon, elev, regular, regular ? gLat : null, regular ? gLon : null, gElev);
  }

  private static boolean hasLetters(String s) {
    for (int i = 0; i < s.length(); i++)
      if (Character.isLetter(s.charAt(i)))
        return true;
    return false;
  }

  private static boolean isFinite(double v) {
    return !Double.isNaN(v) && !Double.isInfinite(v);
  }

  public boolean isConstant() {
    return constant;
  }

  public boolean isRegularGrid() {
    return regular;
  }

  /** True when this data set claims to cover the point. */
  public boolean covers(double latitude, double longitude) {
    if (constant)
      return true;
    return latitude >= minLat - 1e-9 && latitude <= maxLat + 1e-9
        && longitude >= minLon - 1e-9 && longitude <= maxLon + 1e-9;
  }

  /** Ground elevation in metres at the point. */
  public double sample(double latitude, double longitude) {
    if (constant)
      return elev[0];
    if (regular)
      return bilinear(latitude, longitude);
    return idw(latitude, longitude);
  }

  private double bilinear(double la, double lo) {
    int il = bracket(gridLat, la), io = bracket(gridLon, lo);
    double t = clamp01((la - gridLat[il]) / (gridLat[il + 1] - gridLat[il]));
    double u = clamp01((lo - gridLon[io]) / (gridLon[io + 1] - gridLon[io]));
    int cols = gridLon.length;
    double v00 = gridElev[il * cols + io], v01 = gridElev[il * cols + io + 1];
    double v10 = gridElev[(il + 1) * cols + io], v11 = gridElev[(il + 1) * cols + io + 1];
    return (1 - t) * ((1 - u) * v00 + u * v01) + t * ((1 - u) * v10 + u * v11);
  }

  private static int bracket(double[] sorted, double v) {
    if (v <= sorted[0])
      return 0;
    if (v >= sorted[sorted.length - 1])
      return sorted.length - 2;
    int idx = Arrays.binarySearch(sorted, v);
    if (idx >= 0)
      return Math.min(idx, sorted.length - 2);
    int ins = -idx - 1;
    return Math.max(0, Math.min(sorted.length - 2, ins - 1));
  }

  private static double clamp01(double v) {
    return v < 0 ? 0 : (v > 1 ? 1 : v);
  }

  private double idw(double la, double lo) {
    final int K = 8;
    double[] bestD = new double[K];
    int[] bestI = new int[K];
    Arrays.fill(bestD, Double.POSITIVE_INFINITY);
    Arrays.fill(bestI, -1);
    double cos = Math.cos(Math.toRadians(la));
    for (int i = 0; i < sampleCount; i++) {
      double dy = (la - lat[i]) * 110540d;
      double dx = (lo - lon[i]) * cos * 111320d;
      double d2 = dx * dx + dy * dy;
      if (d2 < bestD[K - 1]) {
        int p = K - 1;
        while (p > 0 && d2 < bestD[p - 1]) {
          bestD[p] = bestD[p - 1];
          bestI[p] = bestI[p - 1];
          p--;
        }
        bestD[p] = d2;
        bestI[p] = i;
      }
    }
    if (bestI[0] < 0)
      return elev[0];
    if (bestD[0] < 1e-12)
      return elev[bestI[0]];
    double sumW = 0, sum = 0;
    for (int k = 0; k < K && bestI[k] >= 0; k++) {
      double w = 1d / (bestD[k] + 1e-9);
      sumW += w;
      sum += w * elev[bestI[k]];
    }
    return sum / sumW;
  }

  public String summary() {
    return String.format(Locale.US, "%d samples · ground %.1f–%.1f m MSL%s",
        sampleCount, minElev, maxElev, constant ? " (constant)" : "");
  }
}
