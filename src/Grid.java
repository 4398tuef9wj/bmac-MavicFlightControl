package media.bmac.mavicflightcontrol;
import static java.lang.Math.*;

import java.util.*;
public final class Grid {
  public final double frontOverlap, sideOverlap;
  public final double width, length, alt, speed, heading, lat, lon, across, along, step, gap, total;
  public final int rows, shots;
  public static final class Point {
    public final double x, y, d;
    Point(double x, double y, double d) {
      this.x = x;
      this.y = y;
      this.d = d;
    }
  }
  public final List<Point> photos = new ArrayList<>();
  public Grid(double w, double l, double h, double v, double front, double side, double a,
      double latitude, double longitude) {
    if (!(w >= 10 && w <= 2000 && l >= 10 && l <= 2000 && h >= 10 && h <= 120 && v >= 0.5 && v <= 12
            && front >= 50 && front <= 95 && side >= 50 && side <= 95 && a >= 0 && a < 360
            && abs(latitude) <= 80 && abs(longitude) <= 179))
      throw new IllegalArgumentException("Check the ranges below each field.");
    frontOverlap = front;
    sideOverlap = side;
    width = w;
    length = l;
    alt = h;
    speed = v;
    heading = a;
    lat = latitude;
    lon = longitude;
    // Approximate nadir footprint from a 22 mm equivalent lens, 3:2 landscape.
    across = h * 36 / 22;
    along = h * 24 / 22;
    rows = 1 + (int) ceil(w / (across * (1 - side / 100)));
    shots = 1 + (int) ceil(l / (along * (1 - front / 100)));
    if ((long) rows * shots > 15000)
      throw new IllegalArgumentException("More than 15,000 photos. Split the survey.");
    step = w / (rows - 1);
    gap = l / (shots - 1);
    total = rows * l + w;
    for (int i = 0; i < rows; i++)
      for (int j = 0; j < shots; j++)
        photos.add(
            new Point(i * step, (i % 2 == 0 ? j : shots - 1 - j) * gap, i * (l + step) + j * gap));
  }
  public Point at(double d) {
    d = max(0, min(total, d));
    int i = min(rows - 1, (int) (d / (length + step)));
    double s = d - i * (length + step), y = min(length, s);
    return new Point(i * step + max(0, s - length), i % 2 == 0 ? y : length - y, d);
  }
  public String coord(Point p) {
    double a = toRadians(heading), north = p.y * cos(a) - p.x * sin(a),
           east = p.x * cos(a) + p.y * sin(a);
    return String.format(Locale.US, "[%.8f,%.8f]",
        lon + toDegrees(east / 6378137 / cos(toRadians(lat))), lat + toDegrees(north / 6378137));
  }
  public String geo() {
    StringBuilder b =
        new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\","
                          + "\"properties\":{\"preview\":true,\"height_m\":"
            + alt + ",\"speed_m_s\":" + speed
            + "},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
    for (int i = 0; i < rows; i++) {
      if (i > 0)
        b.append(',');
      b.append(coord(photos.get(i * shots)))
          .append(',')
          .append(coord(photos.get((i + 1) * shots - 1)));
    }
    b.append("]}}");
    int i = 0;
    for (Point p : photos)
      b.append(",{\"type\":\"Feature\",\"properties\":{\"photo\":")
          .append(++i)
          .append("},\"geometry\":{\"type\":\"Point\",\"coordinates\":")
          .append(coord(p))
          .append("}}");
    return b.append("]}").toString();
  }
  public final class Run {
    public double distance;
    public int taken;
    public void advance(double seconds) {
      if (!(seconds >= 0))
        throw new IllegalArgumentException();
      distance = min(total, distance + speed * seconds);
      while (taken < photos.size() && photos.get(taken).d <= distance + 1e-7) taken++;
    }
  }
}
