package media.bmac.mavicflightcontrol;
import dji.common.flightcontroller.*;
import dji.common.product.Model;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.products.Aircraft;
// Optional module. Caller supplies an already registered, connected aircraft.
// Cached coordinates carry no freshness guarantee. Display only.
public final class DjiReadout {
  public static double[] sample(Aircraft a) {
    if (a == null || !a.isConnected() || a.getModel() != Model.DJI_AIR_2S)
      return null;
    FlightController f = a.getFlightController();
    FlightControllerState s = f == null ? null : f.getState();
    LocationCoordinate3D p = s == null ? null : s.getAircraftLocation();
    if (p == null || !(Math.abs(p.getLatitude()) <= 90 && Math.abs(p.getLongitude()) <= 180)
        || Double.isNaN(p.getAltitude()) || Double.isInfinite(p.getAltitude()))
      return null;
    return new double[] {p.getLatitude(), p.getLongitude(), p.getAltitude()};
  }
}
