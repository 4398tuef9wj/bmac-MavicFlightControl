package media.bmac.mavicflightcontrol;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;

public class Main extends Activity {
  static final int BG = 0xff0b191f, CARD = 0xff142930, MINT = 0xff79edca, WHITE = 0xffeef8f7,
                   MUTED = 0xffacc5c9, GOLD = 0xffffc275, LINE = 0xff2c4d56;
  static final int EXPORT_REQUEST = 8, TERRAIN_REQUEST = 9;
  static final Grid.Mode[] MODES = Grid.Mode.values();
  static final String[] MODE_NAMES = {"Grid", "Linear corridor", "Orbit", "Vertical facade"};
  static final String[] TRIGGER_NAMES = {"Distance trigger (95% rule)", "Stop & shoot (what-if)"};
  static final String[] CADENCE_NAMES = {"2.0 s (standard)", "2.5 s", "3.0 s", "3.5 s", "4.0 s"};
  static final double[] CADENCES = {2.0d, 2.5d, 3.0d, 3.5d, 4.0d};

  Grid g;
  Grid.Run run;
  Plot plot;
  ScrollView scroll;
  LinearLayout root, extraRow;
  TextView stats, status, note, helper, terrainInfo, checklist;
  Button play;
  SeekBar seek;
  Spinner missionSpinner, cameraSpinner, triggerSpinner, cadenceSpinner;
  CheckBox victoryCheck, terrainCheck;
  EditText[] fields = new EditText[9];
  EditText[] extras = new EditText[2];
  TextView[] fieldLabels = new TextView[9];
  TextView[] fieldHints = new TextView[9];
  TextView[] extraLabels = new TextView[2];
  TextView[] extraHints = new TextView[2];
  View[] extraCells = new View[2];
  Terrain terrain;
  String terrainCsv;
  double batteryMinutes = Grid.DEFAULT_BATTERY_MIN;
  Grid exporting;
  int exportFormat;
  boolean active, suppress, updatingSeek;
  long last;
  int currentModeIdx = -1;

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

  static String numText(double v) {
    if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e9)
      return Long.toString(Math.round(v));
    return Double.toString(v);
  }

  Spinner spinner(LinearLayout parent, String title, String[] items) {
    LinearLayout cell = new LinearLayout(this);
    cell.setOrientation(LinearLayout.VERTICAL);
    put(parent, cell);
    label(cell, title, 13, WHITE);
    Spinner s = new Spinner(this);
    ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
      @Override public View getView(int pos, View cv, ViewGroup parent) {
        TextView t = (TextView) super.getView(pos, cv, parent);
        t.setTextColor(WHITE);
        t.setTextSize(13);
        t.setPadding(dp(6), dp(4), dp(4), dp(4));
        return t;
      }
      @Override public View getDropDownView(int pos, View cv, ViewGroup parent) {
        TextView t = (TextView) super.getDropDownView(pos, cv, parent);
        t.setTextColor(WHITE);
        t.setBackgroundColor(CARD);
        t.setTextSize(14);
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        return t;
      }
    };
    ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    s.setAdapter(ad);
    s.setBackground(box(CARD));
    cell.addView(s, -1, dp(44));
    return s;
  }

  void styleCheck(CheckBox c, String text) {
    c.setText(text);
    c.setTextColor(WHITE);
    c.setTextSize(13);
    c.setButtonTintList(ColorStateList.valueOf(MINT));
    c.setPadding(dp(4), dp(4), dp(4), dp(4));
  }

  EditText editField(LinearLayout cell, int id, int heightDp) {
    EditText e = new EditText(this);
    e.setId(id);
    e.setTextColor(WHITE);
    e.setHintTextColor(MUTED);
    e.setBackground(box(CARD));
    e.setPadding(dp(10), dp(10), dp(10), dp(10));
    e.setInputType(12290);
    e.setSingleLine();
    cell.addView(e, -1, dp(heightDp));
    return e;
  }

  // -------------------------------------------------------------------------
  // Lifecycle and UI construction

  @Override protected void onCreate(Bundle b) {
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
    root.addView(plot, -1, dp(280));
    status = label(root, "", 15, MINT);
    seek = new SeekBar(this);
    seek.setMax(1000);
    seek.setProgressTintList(ColorStateList.valueOf(MINT));
    seek.setThumbTintList(ColorStateList.valueOf(GOLD));
    seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff203c44));
    root.addView(seek, -1, dp(40));
    LinearLayout actions = row();
    play = button(actions, "Run 10×", true, v -> {
      if (active) {
        stop();
        refresh();
        return;
      }
      if (run.done())
        run = g.new Run();
      active = true;
      last = SystemClock.elapsedRealtime();
      updatePlayLabel();
      tick.run();
    });
    button(actions, "Reset", false, v -> set(g));
    button(actions, "Export", false, v -> promptExport());
    label(root, "Export saves a GIS preview route and photo points (GeoJSON or KML). No aircraft connection, no live control commands.",
        13, MUTED);
    label(root, "Mission settings", 21, WHITE);

    LinearLayout spinnerRow1 = row();
    missionSpinner = spinner(spinnerRow1, "Mission", MODE_NAMES);
    cameraSpinner = spinner(spinnerRow1, "Camera", new String[] {CameraSpec.AIR_2S.label, CameraSpec.GENERIC_22.label});
    LinearLayout spinnerRow2 = row();
    triggerSpinner = spinner(spinnerRow2, "Capture", TRIGGER_NAMES);
    cadenceSpinner = spinner(spinnerRow2, "Camera cadence", CADENCE_NAMES);
    helper = label(root, "", 13, MUTED);

    LinearLayout pair = null;
    for (int j = 0; j < 9; j++) {
      if (j % 2 == 0)
        pair = row();
      LinearLayout cell = new LinearLayout(this);
      cell.setOrientation(LinearLayout.VERTICAL);
      put(pair, cell);
      fieldLabels[j] = label(cell, "", 14, WHITE);
      fields[j] = editField(cell, 100 + j, 48);
      fieldHints[j] = label(cell, "", 12, MUTED);
    }
    extraRow = row();
    for (int j = 0; j < 2; j++) {
      LinearLayout cell = new LinearLayout(this);
      cell.setOrientation(LinearLayout.VERTICAL);
      put(extraRow, cell);
      extraCells[j] = cell;
      extraLabels[j] = label(cell, "", 14, WHITE);
      extras[j] = editField(cell, 120 + j, 48);
      extraHints[j] = label(cell, "", 12, MUTED);
    }
    LinearLayout options = row();
    victoryCheck = new CheckBox(this);
    styleCheck(victoryCheck, "Victory lap");
    victoryCheck.setChecked(false);
    put(options, victoryCheck);
    terrainCheck = new CheckBox(this);
    styleCheck(terrainCheck, "Terrain aware (CSV)");
    terrainCheck.setEnabled(false);
    put(options, terrainCheck);

    LinearLayout terrainRow = row();
    button(terrainRow, "Import terrain CSV", false, v -> promptImportTerrain());
    button(terrainRow, "Clear terrain", false, v -> clearTerrain());
    terrainInfo = label(root, "", 13, MUTED);

    LinearLayout applyRow = row();
    button(applyRow, "Apply settings", true, v -> {
      if (applySettings(true)) {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null)
          imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        scroll.post(() -> scroll.scrollTo(0, 0));
      }
    });
    button(applyRow, "Reset defaults", false, v -> applyModeDefaults(MODES[currentModeIdx < 0 ? 0 : currentModeIdx]));
    label(root,
        "Terrain CSV: rows of latitude, longitude, ground elevation in metres. A header and # comments are allowed. Offline only; one row is treated as constant elevation. Not a certified DEM.",
        12, MUTED);
    label(root, "Preflight checks", 21, WHITE);
    label(root, "Planning checks only, not airworthiness, obstacle or airspace clearance.", 13, MUTED);
    checklist = new TextView(this);
    checklist.setTextSize(13);
    checklist.setTextColor(WHITE);
    checklist.setLineSpacing(dp(3), 1f);
    checklist.setBackground(box(CARD));
    checklist.setPadding(dp(12), dp(10), dp(12), dp(10));
    root.addView(checklist, -1, -2);

    LinearLayout presetRow = row();
    button(presetRow, "Save preset", false, v -> promptSavePreset());
    button(presetRow, "Load preset", false, v -> promptLoadPreset());
    label(root,
        "Flat ground or imported CSV terrain only. No obstacles, buildings, airspace, wind, live telemetry, map tiles, or aircraft control. Spacing, altitude and time figures are planning models, not flight measurements.",
        12, MUTED);

    missionSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
      @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
        if (suppress || pos == currentModeIdx)
          return;
        currentModeIdx = pos;
        applyModeDefaults(MODES[pos]);
      }
      @Override public void onNothingSelected(AdapterView<?> p) {}
    });
    AdapterView.OnItemSelectedListener resettle = new AdapterView.OnItemSelectedListener() {
      @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
        if (!suppress)
          applySettings(false);
      }
      @Override public void onNothingSelected(AdapterView<?> p) {}
    };
    cameraSpinner.setOnItemSelectedListener(resettle);
    triggerSpinner.setOnItemSelectedListener(resettle);
    cadenceSpinner.setOnItemSelectedListener(resettle);
    victoryCheck.setOnCheckedChangeListener((btn, checked) -> {
      if (!suppress)
        applySettings(false);
    });
    terrainCheck.setOnCheckedChangeListener((btn, checked) -> {
      if (!suppress)
        applySettings(false);
    });
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
        if (!fromUser || g == null || run == null)
          return;
        stop();
        run.seek(progress / 1000d * g.total);
        refresh();
        updatePlayLabel();
      }
      @Override public void onStartTrackingTouch(SeekBar s) {}
      @Override public void onStopTrackingTouch(SeekBar s) {}
    });

    if (b != null)
      restoreState(b);
    else
      loadConfig(new Grid.Config(Grid.Mode.GRID), false);
  }

  @Override protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    if (g != null)
      b.putString("config", g.config.encode());
    if (run != null)
      b.putDouble("distance", run.distance);
    b.putBoolean("saving", exporting != null);
    b.putInt("exportFormat", exportFormat);
    if (terrainCsv != null && terrainCsv.length() <= 300000)
      b.putString("terrainCsv", terrainCsv);
  }

  void restoreState(Bundle b) {
    String csv = b.getString("terrainCsv", null);
    if (csv != null) {
      try {
        terrain = Terrain.parse(csv);
        terrainCsv = csv;
      } catch (IllegalArgumentException e) {
        terrain = null;
        terrainCsv = null;
      }
    }
    terrainCheck.setEnabled(terrain != null);
    boolean ok = false;
    String cfg = b.getString("config", null);
    if (cfg != null) {
      try {
        loadConfig(Grid.Config.decode(cfg), false);
        ok = true;
      } catch (RuntimeException e) {
        ok = false;
      }
    }
    if (!ok)
      loadConfig(new Grid.Config(Grid.Mode.GRID), false);
    if (b.getBoolean("saving", false))
      exporting = g;
    exportFormat = b.getInt("exportFormat", 0);
    if (run != null) {
      run.seek(b.getDouble("distance", 0d));
      refresh();
      updatePlayLabel();
    }
  }

  @Override protected void onPause() {
    stop();
    refresh();
    super.onPause();
  }

  // -------------------------------------------------------------------------
  // Simulation controls

  void stop() {
    active = false;
    if (plot != null)
      plot.removeCallbacks(tick);
    updatePlayLabel();
  }

  void updatePlayLabel() {
    if (play == null)
      return;
    if (active)
      play.setText("Pause");
    else if (run != null && run.done())
      play.setText("Replay");
    else if (run != null && run.distance > 0.05)
      play.setText("Resume");
    else
      play.setText("Run 10×");
  }

  Runnable tick = new Runnable() {
    @Override public void run() {
      if (!active || g == null || run == null)
        return;
      long now = SystemClock.elapsedRealtime();
      run.advance((now - last) / 100.0);
      last = now;
      refresh();
      if (run.done()) {
        stop();
        refresh();
      } else {
        plot.postDelayed(this, 40);
      }
    }
  };

  void refresh() {
    if (g == null || run == null)
      return;
    status.setText(fmt("%d / %d frames · %.0f / %.0f m · %.1f min sim", run.taken,
        g.photos.size(), run.distance, g.total, run.elapsed / 60d));
    if (!updatingSeek) {
      updatingSeek = true;
      seek.setProgress(g.total <= 0 ? 0 : (int) Math.round(Math.min(1d, run.distance / g.total) * 1000d));
      updatingSeek = false;
    }
    plot.invalidate();
  }

  void set(Grid grid) {
    g = grid;
    run = g.new Run();
    stop();
    refresh();
    stats.setText(g.summary());
    note.setText(noteFor(g));
    updateTerrainInfo();
    renderChecks();
  }

  String noteFor(Grid grid) {
    if (grid.stopAndShoot)
      return "Stop & shoot what-if · 5 s dwell per photo · not exposed for Air 2S";
    if (grid.speed > grid.maxTimedSpeed + 1e-6)
      return fmt("Cadence: lower speed to %.1f m/s (%.1f s per photo, %.1f s cadence)",
          grid.maxTimedSpeed, grid.gap / grid.speed, grid.writeSec);
    if (grid.terrainUsed)
      return fmt("Terrain aware · takeoff %.1f m MSL · relative altitude %.1f–%.1f m",
          grid.takeoffGround, grid.minRelAlt, grid.maxRelAlt);
    return fmt("%.1f s between photos · cadence %.1f s · speed limit %.1f m/s",
        grid.gap / grid.speed, grid.writeSec, grid.maxTimedSpeed);
  }

  void updateTerrainInfo() {
    if (terrain == null)
      terrainInfo.setText("Terrain: none loaded (flat-ground model).");
    else if (g != null && g.terrainUsed)
      terrainInfo.setText("Terrain: on · " + terrain.summary());
    else
      terrainInfo.setText("Terrain: loaded · " + terrain.summary() + " · tick Terrain aware to use.");
  }

  void renderChecks() {
    SpannableStringBuilder sb = new SpannableStringBuilder();
    for (Grid.Check c : g.checks) {
      int start = sb.length();
      sb.append('[').append(c.tag()).append("] ").append(c.text).append('\n');
      int color = c.level == Grid.Check.WARN ? GOLD : c.level == Grid.Check.OK ? MINT : MUTED;
      sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    checklist.setText(sb);
  }

  // -------------------------------------------------------------------------
  // Settings handling

  double parseNumber(EditText e) {
    return Double.parseDouble(e.getText().toString().trim().replace(',', '.'));
  }

  int parseIntNumber(EditText e) {
    String s = e.getText().toString().trim();
    double v = Double.parseDouble(s.replace(',', '.'));
    if (Math.abs(v - Math.rint(v)) > 1e-9)
      throw new NumberFormatException();
    return (int) Math.round(v);
  }

  Grid.Config readConfig() {
    Grid.Config c = new Grid.Config();
    int mi = missionSpinner.getSelectedItemPosition();
    int ci = cameraSpinner.getSelectedItemPosition();
    int ti = triggerSpinner.getSelectedItemPosition();
    int wi = cadenceSpinner.getSelectedItemPosition();
    c.mode = MODES[Math.max(0, mi)];
    c.camera = CameraSpec.PRESETS[Math.max(0, Math.min(CameraSpec.PRESETS.length - 1, ci))];
    c.trigger = ti == 1 ? Grid.Trigger.STOP_AND_SHOOT : Grid.Trigger.DISTANCE;
    c.writeSec = CADENCES[Math.max(0, Math.min(CADENCES.length - 1, wi))];
    c.batteryMinutes = batteryMinutes;
    double[] d = new double[9];
    for (int i = 0; i < 9; i++)
      d[i] = parseNumber(fields[i]);
    c.width = d[0];
    c.length = d[1];
    c.alt = d[2];
    c.speed = d[3];
    c.frontOverlap = d[4];
    c.sideOverlap = d[5];
    c.heading = d[6];
    c.lat = d[7];
    c.lon = d[8];
    c.victoryLap = victoryCheck.isChecked();
    c.terrainAware = terrainCheck.isChecked() && terrain != null;
    if (c.mode == Grid.Mode.LINEAR)
      c.passes = parseIntNumber(extras[0]);
    else if (c.mode == Grid.Mode.ORBIT) {
      c.imagesPerOrbit = parseIntNumber(extras[0]);
      c.orbitPlanes = parseIntNumber(extras[1]);
    } else if (c.mode == Grid.Mode.VERTICAL)
      c.surfaceDistance = parseNumber(extras[0]);
    return c;
  }

  boolean applySettings(boolean announce) {
    try {
      Grid next = new Grid(readConfig(), terrain);
      set(next);
      return true;
    } catch (NumberFormatException e) {
      toast("Enter a number in every field.");
    } catch (IllegalArgumentException e) {
      toast(e.getMessage() == null ? "Check the settings." : e.getMessage());
    }
    return false;
  }

  void updateModeUi() {
    int pos = missionSpinner.getSelectedItemPosition();
    if (pos < 0 || pos >= MODES.length)
      pos = 0;
    Grid.Mode m = MODES[pos];
    String[] names, hints;
    if (m == Grid.Mode.LINEAR) {
      names = new String[] {"Corridor width · m", "Corridor length · m", "Height AGL · m", "Speed · m/s",
          "Front overlap %", "Side overlap %", "Bearing °", "Start latitude", "Start longitude"};
      hints = new String[] {"10–2000", "10–2000", "10–120", "0.5–12", "50–95", "50–95", "0 to <360",
          "−80 to 80", "−179 to 179"};
      helper.setText("Corridor extends to the right of the start edge along the bearing. Passes 0 = auto; one pass is centred in the corridor.");
    } else if (m == Grid.Mode.ORBIT) {
      names = new String[] {"Orbit radius · m", "Plane spacing · m", "Base altitude AGL · m", "Speed · m/s",
          "Front % (unused)", "Side % (unused)", "Start angle °", "Centre latitude", "Centre longitude"};
      hints = new String[] {"10–500", "0–100", "10–500", "0.5–12", "ignored", "ignored", "0 to <360",
          "−80 to 80", "−179 to 179"};
      helper.setText("Centre is the start point. Bearing is the first photo's azimuth clockwise from north. The orbit closes a full circle before climbing to the next plane.");
    } else if (m == Grid.Mode.VERTICAL) {
      names = new String[] {"Facade length · m", "Lower altitude AGL · m", "Upper altitude AGL · m",
          "Speed · m/s", "Front overlap %", "Side overlap %", "Facade bearing °", "Left end latitude",
          "Left end longitude"};
      hints = new String[] {"5–1000", "1–499", "5–500, above lower", "0.5–12", "50–95", "50–95",
          "0 to <360", "−80 to 80", "−179 to 179"};
      helper.setText("Facade starts at its left end and runs along the bearing. The drone flies parallel on the right at the stand-off distance, scanning columns between lower and upper altitude.");
    } else {
      names = new String[] {"Width · m", "Length · m", "Height AGL · m", "Speed · m/s", "Front overlap %",
          "Side overlap %", "First bearing °", "Start latitude", "Start longitude"};
      hints = new String[] {"10–2000", "10–2000", "10–120", "0.5–12", "50–95", "50–95", "0 to <360",
          "−80 to 80", "−179 to 179"};
      helper.setText("Rectangle lawnmower over the area to the right of the start edge. Start is the lower-left corner; bearing sets the first pass.");
    }
    for (int j = 0; j < 9; j++) {
      fieldLabels[j].setText(names[j]);
      fieldHints[j].setText(hints[j]);
    }
    extraRow.setVisibility(m == Grid.Mode.GRID ? View.GONE : View.VISIBLE);
    if (m == Grid.Mode.LINEAR) {
      extraCells[0].setVisibility(View.VISIBLE);
      extraCells[1].setVisibility(View.GONE);
      extraLabels[0].setText("Passes · 0 = auto");
      extraHints[0].setText("0–50");
    } else if (m == Grid.Mode.ORBIT) {
      extraCells[0].setVisibility(View.VISIBLE);
      extraCells[1].setVisibility(View.VISIBLE);
      extraLabels[0].setText("Images per orbit");
      extraHints[0].setText("3–120");
      extraLabels[1].setText("Orbit planes");
      extraHints[1].setText("1–20, top ≤ 500 m");
    } else if (m == Grid.Mode.VERTICAL) {
      extraCells[0].setVisibility(View.VISIBLE);
      extraCells[1].setVisibility(View.GONE);
      extraLabels[0].setText("Surface distance · m");
      extraHints[0].setText("5–200 (stand-off)");
    }
    victoryCheck.setVisibility((m == Grid.Mode.GRID || m == Grid.Mode.LINEAR) ? View.VISIBLE : View.GONE);
  }

  void applyModeDefaults(Grid.Mode mode) {
    Grid.Config c = new Grid.Config(mode);
    double[] d = {c.width, c.length, c.alt, c.speed, c.frontOverlap, c.sideOverlap, c.heading, c.lat,
        c.lon};
    suppress = true;
    for (int i = 0; i < 9; i++)
      fields[i].setText(numText(d[i]));
    if (mode == Grid.Mode.LINEAR) {
      extras[0].setText(numText(c.passes));
      extras[1].setText("1");
    } else if (mode == Grid.Mode.ORBIT) {
      extras[0].setText(numText(c.imagesPerOrbit));
      extras[1].setText(numText(c.orbitPlanes));
    } else if (mode == Grid.Mode.VERTICAL) {
      extras[0].setText(numText(c.surfaceDistance));
      extras[1].setText("1");
    }
    victoryCheck.setChecked(false);
    suppress = false;
    updateModeUi();
    applySettings(false);
  }

  int cameraIndex(CameraSpec cam) {
    for (int i = 0; i < CameraSpec.PRESETS.length; i++)
      if (CameraSpec.PRESETS[i] == cam)
        return i;
    return 0;
  }

  int cadenceIndex(double seconds) {
    int best = 0;
    double diff = Double.POSITIVE_INFINITY;
    for (int i = 0; i < CADENCES.length; i++) {
      double d = Math.abs(CADENCES[i] - seconds);
      if (d < diff) {
        diff = d;
        best = i;
      }
    }
    return best;
  }

  void loadConfig(Grid.Config c, boolean announce) {
    suppress = true;
    currentModeIdx = c.mode.ordinal();
    batteryMinutes = c.batteryMinutes;
    missionSpinner.setSelection(currentModeIdx);
    cameraSpinner.setSelection(cameraIndex(c.camera));
    triggerSpinner.setSelection(c.trigger == Grid.Trigger.STOP_AND_SHOOT ? 1 : 0);
    cadenceSpinner.setSelection(cadenceIndex(c.writeSec));
    double[] d = {c.width, c.length, c.alt, c.speed, c.frontOverlap, c.sideOverlap, c.heading, c.lat,
        c.lon};
    for (int i = 0; i < 9; i++)
      fields[i].setText(numText(d[i]));
    if (c.mode == Grid.Mode.LINEAR)
      extras[0].setText(numText(c.passes));
    else if (c.mode == Grid.Mode.ORBIT) {
      extras[0].setText(numText(c.imagesPerOrbit));
      extras[1].setText(numText(c.orbitPlanes));
    } else if (c.mode == Grid.Mode.VERTICAL)
      extras[0].setText(numText(c.surfaceDistance));
    else {
      extras[0].setText("0");
      extras[1].setText("1");
    }
    victoryCheck.setChecked(c.victoryLap && (c.mode == Grid.Mode.GRID || c.mode == Grid.Mode.LINEAR));
    terrainCheck.setChecked(c.terrainAware && terrain != null);
    suppress = false;
    updateModeUi();
    applySettings(announce);
  }

  // -------------------------------------------------------------------------
  // Presets

  List<String> presetNames() {
    String raw = getSharedPreferences("bmac_planner", MODE_PRIVATE).getString("names", "");
    List<String> list = new ArrayList<>();
    for (String s : raw.split("\\n"))
      if (!s.trim().isEmpty())
        list.add(s.trim());
    return list;
  }

  void promptSavePreset() {
    Grid.Config c;
    try {
      c = readConfig();
    } catch (NumberFormatException e) {
      toast("Enter a number in every field.");
      return;
    } catch (IllegalArgumentException e) {
      toast(e.getMessage() == null ? "Check the settings." : e.getMessage());
      return;
    }
    EditText input = new EditText(this);
    input.setTextColor(WHITE);
    input.setHintTextColor(MUTED);
    input.setBackground(box(CARD));
    input.setPadding(dp(10), dp(10), dp(10), dp(10));
    input.setSingleLine();
    input.setHint("Preset name");
    FrameLayout wrap = new FrameLayout(this);
    wrap.setPadding(dp(20), dp(8), dp(20), dp(8));
    wrap.addView(input, new FrameLayout.LayoutParams(-1, -2));
    final Grid.Config toSave = c;
    new AlertDialog.Builder(this).setTitle("Save preset").setView(wrap)
        .setPositiveButton("Save", (d, w) -> {
          String name = input.getText().toString().trim().replace('\n', ' ').replace('|', ' ');
          if (name.isEmpty()) {
            toast("Enter a preset name.");
            return;
          }
          SharedPreferences prefs = getSharedPreferences("bmac_planner", MODE_PRIVATE);
          List<String> names = presetNames();
          names.remove(name);
          names.add(name);
          while (names.size() > 8)
            names.remove(0);
          prefs.edit().putString("preset_" + name, toSave.encode())
              .putString("names", String.join("\n", names)).apply();
          toast("Preset saved: " + name);
        }).setNegativeButton("Cancel", null).show();
  }

  void promptLoadPreset() {
    final List<String> names = presetNames();
    if (names.isEmpty()) {
      toast("No saved presets yet.");
      return;
    }
    new AlertDialog.Builder(this).setTitle("Load preset")
        .setItems(names.toArray(new String[0]), (d, which) -> {
          String raw = getSharedPreferences("bmac_planner", MODE_PRIVATE)
              .getString("preset_" + names.get(which), null);
          if (raw == null) {
            toast("Preset could not be read.");
            return;
          }
          try {
            loadConfig(Grid.Config.decode(raw), true);
          } catch (RuntimeException e) {
            toast("Preset could not be read.");
          }
        }).setNegativeButton("Cancel", null).show();
  }

  // -------------------------------------------------------------------------
  // Terrain import and exports

  void promptImportTerrain() {
    stop();
    try {
      startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
          .setType("*/*"), TERRAIN_REQUEST);
    } catch (ActivityNotFoundException e) {
      toast("No file picker available.");
    }
  }

  void clearTerrain() {
    terrain = null;
    terrainCsv = null;
    terrainCheck.setEnabled(false);
    terrainCheck.setChecked(false);
    applySettings(false);
    toast("Terrain cleared.");
  }

  void promptExport() {
    stop();
    new AlertDialog.Builder(this).setTitle("Export preview")
        .setItems(new String[] {"GeoJSON (.geojson)", "KML (.kml)"}, (d, which) -> {
          exportFormat = which;
          exporting = g;
          openExportPicker(which);
        }).setNegativeButton("Cancel", null).show();
  }

  void openExportPicker(int fmt) {
    try {
      startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
          .setType(fmt == 1 ? "application/vnd.google-earth.kml+xml" : "application/geo+json")
          .addCategory(Intent.CATEGORY_OPENABLE)
          .putExtra(Intent.EXTRA_TITLE, fmt == 1 ? "bmac-MavicFlightControl.kml" : "bmac-MavicFlightControl.geojson"),
          EXPORT_REQUEST);
    } catch (ActivityNotFoundException e) {
      exporting = null;
      toast("No file picker available.");
    }
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == EXPORT_REQUEST) {
      if (result != RESULT_OK || data == null || data.getData() == null || exporting == null) {
        exporting = null;
        return;
      }
      final Grid snapshot = exporting;
      final int fmt = exportFormat;
      exporting = null;
      new Thread(() -> {
        try (OutputStream s = getContentResolver().openOutputStream(data.getData())) {
          if (s == null)
            throw new IOException();
          s.write((fmt == 1 ? snapshot.kml() : snapshot.geo()).getBytes("UTF-8"));
        } catch (Exception e) {
          runOnUiThread(() -> toast("Could not save file."));
          return;
        }
        runOnUiThread(() -> toast(fmt == 1 ? "KML saved." : "GeoJSON saved."));
      }).start();
    } else if (request == TERRAIN_REQUEST) {
      if (result != RESULT_OK || data == null || data.getData() == null)
        return;
      try (InputStream in = getContentResolver().openInputStream(data.getData())) {
        if (in == null)
          throw new IOException();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0, n;
        while ((n = in.read(buf)) > 0) {
          total += n;
          if (total > 2500000)
            throw new IllegalArgumentException("Terrain CSV is larger than 2.5 MB.");
          bo.write(buf, 0, n);
        }
        String text = bo.toString("UTF-8");
        Terrain parsed = Terrain.parse(text);
        terrain = parsed;
        terrainCsv = text;
        terrainCheck.setEnabled(true);
        suppress = true;
        terrainCheck.setChecked(true);
        suppress = false;
        applySettings(true);
        toast("Terrain loaded: " + parsed.sampleCount + " samples.");
      } catch (Exception e) {
        toast(e.getMessage() == null ? "Could not read terrain CSV." : e.getMessage());
      }
    }
  }

  // -------------------------------------------------------------------------
  // Plot

  class Plot extends View {
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    float k, ox, oy;

    Plot() {
      super(Main.this);
      setContentDescription("Survey preview with route, planned photo points and simulated progress");
    }

    float sx(double x) {
      return ox + (float) x * k;
    }

    float sy(double y) {
      return oy - (float) y * k;
    }

    @Override protected void onDraw(Canvas c) {
      if (g == null || run == null)
        return;
      float w = getWidth(), h = getHeight();
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(dp(1));
      p.setColor(0xff203c44);
      for (int i = 0; i < w; i += dp(24)) c.drawLine(i, 0, i, h, p);
      for (int i = 0; i < h; i += dp(24)) c.drawLine(0, i, w, i, p);
      p.setStyle(Paint.Style.FILL);
      p.setColor(MUTED);
      p.setTextSize(dp(12));
      c.drawText(g.caption(), dp(12), dp(22), p);

      double spanX = Math.max(1e-6, g.plotMaxX - g.plotMinX);
      double spanY = Math.max(1e-6, g.plotMaxY - g.plotMinY);
      float padX = dp(22), top = dp(34), bottom = dp(18);
      k = (float) Math.min((w - 2 * padX) / spanX, (h - top - bottom) / spanY);
      float midX = (float) ((g.plotMinX + g.plotMaxX) / 2d);
      float midY = (float) ((g.plotMinY + g.plotMaxY) / 2d);
      float cxScreen = w / 2f;
      float cyScreen = top + (h - top - bottom) / 2f;
      ox = cxScreen - midX * k;
      oy = cyScreen + midY * k;

      // Plot frame.
      p.setStyle(Paint.Style.STROKE);
      p.setColor(LINE);
      p.setStrokeWidth(dp(1));
      c.drawRect(sx(g.plotMinX), sy(g.plotMaxY), sx(g.plotMaxX), sy(g.plotMinY), p);

      // Route polyline.
      List<double[]> pts = g.routeXY();
      if (pts.size() > 1) {
        Path path = new Path();
        path.moveTo(sx(pts.get(0)[0]), sy(pts.get(0)[1]));
        for (int i = 1; i < pts.size(); i++)
          path.lineTo(sx(pts.get(i)[0]), sy(pts.get(i)[1]));
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xff4f7e88);
        p.setStrokeWidth(Math.max(dp(1), dp(2)));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, p);
      }

      // Planned photo points.
      p.setStyle(Paint.Style.FILL);
      float dot = dp(g.photos.size() > 600 ? 1 : 2);
      int idx = 0;
      for (Grid.Point q : g.photos) {
        p.setColor(idx++ < run.taken ? MINT : 0xffbfdbdf);
        c.drawCircle(sx(q.x), sy(q.y), dot, p);
      }

      // Current simulated position.
      Grid.Point q = g.at(run.distance);
      if (q != null) {
        p.setColor(GOLD);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(sx(q.x), sy(q.y), dp(6), p);
        p.setColor(BG);
        c.drawCircle(sx(q.x), sy(q.y), dp(2), p);
      }
    }
  }
}
