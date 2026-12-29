package media.bmac.mavicflightcontrol;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;
public class Main extends Activity {
  static final int BG = 0xff0b191f, CARD = 0xff142930, MINT = 0xff79edca, WHITE = 0xffeef8f7,
                   MUTED = 0xffacc5c9, GOLD = 0xffffc275;
  Grid g;
  Grid.Run run;
  Plot plot;
  TextView stats, status, note;
  Button play;
  boolean active;
  long last;
  LinearLayout root;
  ScrollView scroll;
  EditText[] fields = new EditText[9];
  Grid exporting;
  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }
  GradientDrawable box(int c) {
    GradientDrawable b = new GradientDrawable();
    b.setColor(c);
    b.setCornerRadius(dp(12));
    return b;
  }
  TextView label(LinearLayout p, String s, int size, int c) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(c);
    t.setPadding(0, dp(5), 0, dp(5));
    p.addView(t);
    return t;
  }
  LinearLayout row() {
    LinearLayout l = new LinearLayout(this);
    root.addView(l, -1, -2);
    return l;
  }
  void put(LinearLayout p, View t) {
    LinearLayout.LayoutParams v = new LinearLayout.LayoutParams(0, -2, 1);
    v.setMargins(dp(2), dp(4), dp(2), dp(4));
    p.addView(t, v);
  }
  Button button(LinearLayout p, String name, boolean main, View.OnClickListener action) {
    Button t = new Button(this);
    t.setAllCaps(false);
    t.setText(name);
    t.setTextSize(14);
    t.setBackground(box(main ? MINT : CARD));
    t.setTextColor(main ? BG : WHITE);
    t.setOnClickListener(action);
    put(p, t);
    return t;
  }
  String fmt(String s, Object... a) {
    return String.format(Locale.US, s, a);
  }
  void stop() {
    active = false;
    plot.removeCallbacks(tick);
    play.setText(run.distance >= g.total ? "Replay" : "Run 10×");
  }
  Runnable tick = new Runnable() {
    public void run() {
      if (!active)
        return;
      long now = SystemClock.elapsedRealtime();
      run.advance((now - last) / 100.0);
      last = now;
      refresh();
      if (run.distance >= g.total)
        stop();
      else
        plot.postDelayed(this, 40);
    }
  };
  void refresh() {
    status.setText(fmt(
        "%d / %d frames    ·    %.0f / %.0f m", run.taken, g.photos.size(), run.distance, g.total));
    plot.invalidate();
  }
  void set(Grid grid) {
    g = grid;
    run = g.new Run();
    stop();
    refresh();
    stats.setText(fmt("%d passes    ·    %d photos    ·    %.1f min\n%.1f m between tracks    ·    "
                      + "%.1f m per photo",
        g.rows, g.photos.size(), g.total / g.speed / 60, g.step, g.gap));
    note.setText(fmt("%.1f s between shots%s", g.gap / g.speed,
        g.gap / g.speed < 2 ? "   •   Check camera write speed" : ""));
  }
  double[] values() {
    double[] d = new double[9];
    for (int i = 0; i < 9; i++)
      d[i] = Double.parseDouble(fields[i].getText().toString().trim().replace(',', '.'));
    return d;
  }
  Grid grid(double[] d) {
    return new Grid(d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8]);
  }
  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    scroll = new ScrollView(this);
    scroll.setBackgroundColor(BG);
    root = new LinearLayout(this);
    root.setFocusableInTouchMode(true);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(12), dp(16), dp(32));
    scroll.addView(root);
    setContentView(scroll);
    scroll.setOnApplyWindowInsetsListener((v, i) -> {
      v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
          i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
      return i;
    });
    label(root, "BMAC.MEDIA    /    AIR 2S     •     SIMULATION", 12, MINT).setLetterSpacing(.08f);
    label(root, "bmac-MavicFlightControl", 22, WHITE).setTypeface(Typeface.DEFAULT_BOLD);
    stats = label(root, "", 15, WHITE);
    note = label(root, "", 13, GOLD);
    plot = new Plot();
    plot.setBackground(box(CARD));
    root.addView(plot, -1, dp(264));
    status = label(root, "", 15, MINT);
    LinearLayout actions = row();
    play = button(actions, "Run 10×", true, v -> {
      if (active) {
        stop();
        return;
      }
      if (run.distance >= g.total)
        run = g.new Run();
      active = true;
      last = SystemClock.elapsedRealtime();
      play.setText("Pause");
      tick.run();
    });
    button(actions, "Reset", false, v -> set(g));
    button(actions, "Export", false, v -> {
      stop();
      exporting = g;
      try {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                   .setType("application/geo+json")
                                   .addCategory(Intent.CATEGORY_OPENABLE)
                                   .putExtra(Intent.EXTRA_TITLE, "bmac-MavicFlightControl.geojson"),
            8);
      } catch (ActivityNotFoundException e) {
        toast("No file picker available");
      }
    });
    label(root,
        "Export saves the applied route and photo points as GeoJSON. Preview only. No aircraft "
        + "connection.",
        13, MUTED);
    label(root, "Survey settings", 21, WHITE);
    label(root,
        "Example coordinates. Start at the lower left. Bearing sets the first pass clockwise from "
        + "true north.",
        14, MUTED);
    String[] names = {"Width · m", "Length · m", "Height · m", "Speed · m/s", "Front overlap %",
        "Side overlap %", "First bearing °", "Start latitude", "Start longitude"};
    String[] ranges = {"10–2000", "10–2000", "10–120", "0.5–12", "50–95", "50–95", "0 to <360",
        "−80 to 80", "−179 to 179"};
    double[] d = b == null ? new double[] {150, 220, 60, 4, 80, 75, 0, 35, -95}
                           : b.getDoubleArray("settings");
    LinearLayout pair = null;
    for (int j = 0; j < 9; j++) {
      if (j % 2 == 0)
        pair = row();
      LinearLayout cell = new LinearLayout(this);
      cell.setOrientation(LinearLayout.VERTICAL);
      put(pair, cell);
      label(cell, names[j], 14, WHITE);
      EditText e = fields[j] = new EditText(this);
      e.setId(100 + j);
      e.setTextColor(WHITE);
      e.setBackground(box(CARD));
      e.setPadding(dp(10), dp(10), dp(10), dp(10));
      e.setInputType(12290);
      e.setSingleLine();
      e.setText(Double.toString(d[j]));
      cell.addView(e, -1, dp(48));
      label(cell, ranges[j], 12, MUTED);
    }
    button(row(), "Apply grid", true, v -> {
      try {
        set(grid(values()));
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(v.getWindowToken(), 0);
        scroll.post(() -> scroll.scrollTo(0, 0));
      } catch (NumberFormatException ex) {
        toast("Enter a number in every field.");
      } catch (IllegalArgumentException ex) {
        toast(ex.getMessage());
      }
    });
    label(root,
        "Flat ground, downward camera, constant speed. Estimates exclude takeoff, acceleration, "
        + "turn delays and return. No terrain or obstacle checks.",
        13, MUTED);
    set(grid(d));
    if (b != null) {
      run.advance(b.getDouble("elapsed"));
      refresh();
      if (b.getBoolean("saving"))
        exporting = g;
    }
  }
  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putDoubleArray("settings",
        new double[] {g.width, g.length, g.alt, g.speed, g.frontOverlap, g.sideOverlap, g.heading,
            g.lat, g.lon});
    b.putDouble("elapsed", run.distance / g.speed);
    b.putBoolean("saving", exporting != null);
  }
  protected void onPause() {
    stop();
    super.onPause();
  }
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 8 || result != RESULT_OK || data == null || data.getData() == null
        || exporting == null)
      return;
    Grid snapshot = exporting;
    exporting = null;
    new Thread(() -> {
      try (OutputStream s = getContentResolver().openOutputStream(data.getData())) {
        if (s == null)
          throw new IOException();
        s.write(snapshot.geo().getBytes("UTF-8"));
      } catch (Exception e) {
        runOnUiThread(() -> toast("Could not save file"));
        return;
      }
      runOnUiThread(() -> toast("GeoJSON saved"));
    }).start();
  }
  class Plot extends View {
    Paint p = new Paint(1);
    Plot() {
      super(Main.this);
      setContentDescription("Survey grid with planned photo points and simulated progress");
    }
    protected void onDraw(Canvas c) {
      if (g == null)
        return;
      float w = getWidth(), h = getHeight();
      p.setStrokeWidth(dp(1));
      p.setColor(0xff203c44);
      for (int i = 0; i < w; i += dp(24)) c.drawLine(i, 0, i, h, p);
      for (int i = 0; i < h; i += dp(24)) c.drawLine(0, i, w, i, p);
      p.setColor(MUTED);
      p.setTextSize(dp(12));
      c.drawText(
          fmt("↑ %.1f°     /     %.0f × %.0f m", g.heading, g.width, g.length), dp(12), dp(20), p);
      float k = (float) Math.min((w - dp(40)) / g.width, (h - dp(58)) / g.length);
      c.translate((w - k * (float) g.width) / 2, (h + k * (float) g.length) / 2 + dp(6));
      c.scale(k, -k);
      p.setStrokeWidth(dp(1) / k);
      Grid.Point prev = null;
      for (Grid.Point q : g.photos) {
        p.setColor(q.d <= run.distance ? MINT : 0xff53818b);
        if (prev != null)
          c.drawLine((float) prev.x, (float) prev.y, (float) q.x, (float) q.y, p);
        prev = q;
      }
      int i = 0;
      for (Grid.Point q : g.photos) {
        p.setColor(i++ < run.taken ? MINT : 0xffbfdbdf);
        c.drawCircle((float) q.x, (float) q.y, dp(g.photos.size() > 600 ? 1 : 2) / k, p);
      }
      Grid.Point q = g.at(run.distance);
      p.setColor(GOLD);
      c.drawCircle((float) q.x, (float) q.y, dp(6) / k, p);
    }
  }
}
