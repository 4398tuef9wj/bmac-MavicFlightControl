import media.bmac.mavicflightcontrol.Grid;
public class Test {
  public static void main(String[] args) {
    Grid base = new Grid(150, 220, 60, 4, 80, 75, 0, 35, -95);
    assert base.rows == 8 && base.shots == 18;
    for (int a = 0; a < 360; a += 15)
      for (int w = 10; w < 550; w += 53) {
        Grid g = new Grid(w, 213, 65, 4, 80, 75, a, 35, -95);
        assert g.step <= g.across * .25 + 1e-6 && g.gap <= g.along * .2 + 1e-6;
        int n = 0;
        Grid.Run r = g.new Run();
        double prev = 0;
        for (Grid.Point p : g.photos) {
          Grid.Point q = g.at(p.d);
          assert Math.hypot(p.x - q.x, p.y - q.y) < 1e-6;
          r.advance((p.d - prev) / g.speed);
          assert r.taken == ++n;
          prev = p.d;
        }
        r.advance(100000);
        assert r.taken == g.photos.size() && r.distance == g.total;
      }
    try {
      new Grid(2000, 2000, 10, 1, 95, 95, 90, 0, 0);
      throw new AssertionError();
    } catch (IllegalArgumentException ok) {
    }
    System.out.println(base.geo());
  }
}
