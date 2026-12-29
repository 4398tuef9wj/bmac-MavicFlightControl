package media.bmac.mavicflightcontrol;

/**
 * Camera geometry used for planning estimates. Values are clean-room parameters
 * measured from public sensor specifications and the camera model found in the
 * Map Pilot Pro Air 2S code (focal length, pixel pitch, 5472 x 3648 sensor).
 */
public final class CameraSpec {
  public final String id;
  public final String label;
  public final double focalMm;
  public final double sensorWidthMm;
  public final double sensorHeightMm;
  public final double pixelPitchMm;
  public final double pixelsX;
  public final double pixelsY;
  public final double megapixels;

  private CameraSpec(String id, String label, double focalMm, double sensorWidthMm,
      double sensorHeightMm, double pixelPitchMm, double pixelsX, double pixelsY,
      double megapixels) {
    this.id = id;
    this.label = label;
    this.focalMm = focalMm;
    this.sensorWidthMm = sensorWidthMm;
    this.sensorHeightMm = sensorHeightMm;
    this.pixelPitchMm = pixelPitchMm;
    this.pixelsX = pixelsX;
    this.pixelsY = pixelsY;
    this.megapixels = megapixels;
  }

  /** DJI Air 2S: 8.4 mm lens, 2.4 um pixels, 5472 x 3648 (20 MP), 3:2. */
  public static final CameraSpec AIR_2S = new CameraSpec("air2s",
      "DJI Air 2S · 8.4 mm · 20 MP", 8.4d, 5472d * 0.0024d, 3648d * 0.0024d, 0.0024d,
      5472d, 3648d, 20d);

  /** Legacy generic 3:2 camera: 22 mm lens on a 36 x 24 mm sensor, 20 MP. */
  public static final CameraSpec GENERIC_22 = new CameraSpec("generic22",
      "Generic 22 mm · 36×24 mm", 22d, 36d, 24d, 36d / 5472d, 5472d, 3648d, 20d);

  public static final CameraSpec[] PRESETS = {AIR_2S, GENERIC_22};

  /** Ground footprint across the flight direction at a given height over ground. */
  public double footprintWidth(double aglMeters) {
    return aglMeters * sensorWidthMm / focalMm;
  }

  /** Ground footprint along the flight direction at a given height over ground. */
  public double footprintLength(double aglMeters) {
    return aglMeters * sensorHeightMm / focalMm;
  }

  /** Ground sample distance in centimetres per pixel. */
  public double gsdCm(double aglMeters) {
    return aglMeters * pixelPitchMm / focalMm * 100d;
  }

  /**
   * JPEG size estimate used by the planner: 20 MP gives 8.36 MB, using the same
   * linear storage model as the reviewed camera class (megapixels * 0.388 + 0.6).
   */
  public double imageMb() {
    return megapixels * 0.388d + 0.6d;
  }

  public static CameraSpec byId(String id) {
    if (id != null) {
      for (CameraSpec c : PRESETS)
        if (c.id.equals(id))
          return c;
    }
    return AIR_2S;
  }

  @Override
  public String toString() {
    return label;
  }
}
