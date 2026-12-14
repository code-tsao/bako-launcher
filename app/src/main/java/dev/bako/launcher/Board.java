package dev.bako.launcher;

import static dev.bako.launcher.Ink.*;
import static dev.bako.launcher.Nav.ALL;
import static dev.bako.launcher.Nav.INPUTS;
import static dev.bako.launcher.Nav.LIBRARY_COLS;
import static dev.bako.launcher.Nav.PAGE;
import static dev.bako.launcher.Nav.SETTINGS;
import static dev.bako.launcher.Nav.SLOT_COUNT;
import static dev.bako.launcher.Nav.allowRepeat;
import static dev.bako.launcher.Nav.bound;
import static dev.bako.launcher.Nav.digit;
import static dev.bako.launcher.Nav.step;

import android.animation.ValueAnimator;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.LocaleList;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.SparseArray;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import java.text.SimpleDateFormat;
import java.util.*;

/** Render only the current page. The native hierarchy is scaled from 1920 by 1080. */
final class Board extends FrameLayout {
  interface Host {
    void start(Intent intent);

    void leavePreview();

    void decode(Board target, int theme, long version, int request);

    void analyze(Board target, Catalog.Entry entry, Bitmap artwork);

    void pickWallpaper(Board target);

    void importWallpaper(Board target, Uri uri, long nextVersion, int request);

    void removeCustomWallpaper(Board target);

    void toast(String message);
  }

  static final int HOME = 0, LIB = 1, PICK = 2, PLACE = 3, EDIT = 4;
  static final int[] TOP_WIDTH = {220, 196, 178};
  static final int[] TOP_X = {1238, 1458, 1654};
  static final int SCREEN_W = 1920, SCREEN_H = 1080;
  static final int TILE_W = 320, TILE_H = 180;
  static final int SHELF_SHIFT = 324, LOWER_SHIFT = 394;
  static final PathInterpolator SLIDE = new PathInterpolator(.22f, .65f, .20f, 1f);

  static int tileX(int i) {
    return 80 + (i % Nav.COLUMNS) * 360;
  }

  static int tileY(int i) {
    return i < Nav.COLUMNS ? 352 : 660;
  }

  static Glass shelfGlass() {
    return new Glass(40, tileY(0) - 38, 1840, TILE_H + 76, 78, false);
  }

  final Glass topBar = new Glass(1230, 60, 610, 84, 42, true);
  final Ink ink = new Ink();
  final Host host;
  final Context ctx;
  final AccessibilityManager access;
  final SharedPreferences pref;
  Page surface, outgoing;
  final View shade;
  final Backdrop backdrop = new Backdrop();
  private ShortcutMove move;
  private final Cell.Pose[] positions = new Cell.Pose[SLOT_COUNT];
  final DownHint hint;
  final SparseArray<Cell> cells = new SparseArray<>();
  final List<String> shortcuts = new ArrayList<>();
  final LinkedHashMap<String, Catalog.Entry> apps = new LinkedHashMap<>();
  final List<Catalog.Entry> library = new ArrayList<>();
  List<Inputs.Source> ports = Collections.emptyList();
  int section = HOME, focus = 0, lastCol = 0, appIndex = 0, libCol = 0;
  int origin = -1, theme, pressedKey = -1, libraryOrigin = ALL, blockRepeat = -1;
  int sceneRequest, sceneChoice, importRequest, importSceneSnapshot, displayTheme;
  int loadingTheme = -1, failedTheme = -1;
  long customVersion, displayVersion, loadingVersion, failedVersion;
  boolean chinese, motion, ready, longTriggered, building, appColors, panorama;
  boolean customAvailable, loading, failedLoad, importing, inBackgroundMenu;
  long lastArrow = -1000;
  String pending = "";
  Cell pressed;
  Bitmap sky;
  Backdrop.Tones tones;
  Sheet sheet;

  Board(Context context, Host host) {
    super(context);
    this.ctx = context;
    this.host = host;
    access = (AccessibilityManager) ctx.getSystemService(Context.ACCESSIBILITY_SERVICE);
    pref = context.getSharedPreferences("bako", Context.MODE_PRIVATE);
    boolean defaultZh = WallpaperPolicy.preferChinese(deviceLocales(context));
    chinese = pref.contains("zh") ? pref.getBoolean("zh", defaultZh) : defaultZh;
    motion = pref.getBoolean("motion", true);
    appColors = pref.getBoolean("appColors", false);
    panorama = pref.getBoolean("panorama", true);
    customAvailable = CustomWallpaper.exists(context);
    customVersion = pref.getLong("customVersion", customAvailable ? 1L : 0L);
    theme = WallpaperPolicy.resolveScene(pref.getInt("scene", Backdrop.DUSK), customAvailable);
    displayTheme = theme;
    displayVersion = customVersion;
    tones = Backdrop.fallback(theme);
    setFocusable(false);
    setWillNotDraw(false);
    setClipChildren(false);
    setClipToPadding(false);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);
    shade =
        new View(context) {
          final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
          final Rect bounds = new Rect(0, 0, SCREEN_W, SCREEN_H);

          @Override
          protected void onDraw(Canvas c) {
            if (tones.frost != null) c.drawBitmap(tones.frost, null, bounds, filter);
            c.drawColor(0xDC071120);
          }
        };
    shade.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    shade.setAlpha(0);
    addView(shade, new LayoutParams(SCREEN_W, SCREEN_H));
    surface = new Page(false);
    addView(surface, new LayoutParams(SCREEN_W, SCREEN_H));
    hint = new DownHint(context);
    place(
        this,
        hint,
        (SCREEN_W - DownHint.WIDTH) / 2,
        988 - DownHint.HEIGHT / 2,
        DownHint.WIDTH,
        DownHint.HEIGHT);
    refreshBackground();
  }

  private static List<Locale> deviceLocales(Context context) {
    LocaleList list = context.getResources().getConfiguration().getLocales();
    List<Locale> result = new ArrayList<>(list.size());
    for (int i = 0; i < list.size(); i++) result.add(list.get(i));
    if (result.isEmpty()) result.add(Locale.getDefault());
    return result;
  }

  String s(String zh, String en) {
    return chinese ? zh : en;
  }

  boolean libraryPage() {
    return section == LIB || section == PICK;
  }

  boolean picking() {
    return section == PLACE || section == EDIT;
  }

  boolean motionEnabled() {
    return motion && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled();
  }

  void tick() {
    surface.invalidate();
  }

  void refreshBackground() {
    if (theme == Backdrop.CUSTOM && !customAvailable) {
      theme = Backdrop.DUSK;
      pref.edit().putInt("scene", theme).apply();
    }
    if (theme == Backdrop.PLAIN) {
      if (sky != null || displayTheme != Backdrop.PLAIN) {
        loading = false;
        failedLoad = false;
        displayTheme = Backdrop.PLAIN;
        sky = null;
        tones = Backdrop.fallback(Backdrop.PLAIN);
        recolor();
        shade.invalidate();
        if (surface.first != null) surface.first.invalidate();
        if (sheet != null) sheet.invalidate();
      }
      invalidate();
      tick();
      return;
    }
    boolean shown =
        sky != null
            && displayTheme == theme
            && (theme != Backdrop.CUSTOM || displayVersion == customVersion);
    boolean inFlight =
        loading
            && loadingTheme == theme
            && (theme != Backdrop.CUSTOM || loadingVersion == customVersion);
    boolean failed =
        failedLoad
            && failedTheme == theme
            && (theme != Backdrop.CUSTOM || failedVersion == customVersion);
    if (!shown && !inFlight && !failed) {
      loading = true;
      loadingTheme = theme;
      loadingVersion = customVersion;
      host.decode(this, theme, customVersion, ++sceneRequest);
    }
    invalidate();
    tick();
  }

  void decoded(int which, long version, int request, Backdrop.Frame frame) {
    if (request != sceneRequest
        || theme != which
        || (which == Backdrop.CUSTOM && version != customVersion)) return;
    loading = false;
    if (which != Backdrop.PLAIN && (frame == null || frame.image == null)) {
      failedLoad = true;
      failedTheme = which;
      failedVersion = version;
      if (which == Backdrop.CUSTOM) {
        customAvailable = CustomWallpaper.exists(ctx);
        if (sky != null && displayTheme != Backdrop.CUSTOM) {
          theme = displayTheme;
          pref.edit().putInt("scene", theme).apply();
          host.toast(s("无法加载自定义照片", "Couldn't load custom photo"));
          if (inBackgroundMenu) backgrounds(backgroundRowFor(theme));
          return;
        }
        theme = Backdrop.DUSK;
        pref.edit().putInt("scene", theme).apply();
        if (inBackgroundMenu) backgrounds(backgroundRowFor(theme));
        refreshBackground();
        return;
      }
      if (sky == null) {
        displayTheme = which;
        displayVersion = version;
        tones = Backdrop.fallback(which);
        recolor();
        invalidate();
        shade.invalidate();
      }
      return;
    }
    failedLoad = false;
    displayTheme = which;
    displayVersion = version;
    sky = frame == null ? null : frame.image;
    tones = frame == null || frame.tones == null ? Backdrop.fallback(which) : frame.tones;
    recolor();
    invalidate();
    shade.invalidate();
    if (surface.first != null) surface.first.invalidate();
    if (sheet != null) sheet.invalidate();
  }

  private void setScene(int next) {
    if (next == Backdrop.CUSTOM && !customAvailable) return;
    sceneChoice++;
    sceneRequest++;
    loading = false;
    failedLoad = false;
    theme = next;
    pref.edit().putInt("scene", theme).apply();
    // Keep the previous image and its outline together until both replacements are ready.
    if (theme == Backdrop.PLAIN)
      decoded(
          theme, customVersion, sceneRequest, new Backdrop.Frame(null, Backdrop.fallback(theme)));
    else refreshBackground();
  }

  void pickerUnavailable() {
    host.toast(s("请安装支持选择图片的文件管理器", "Install a file manager that can pick images"));
    if (ready) backgrounds(pickRowIndex());
  }

  void pickerCancelled() {
    if (ready) backgrounds(pickRowIndex());
  }

  void startWallpaperImport(Uri uri) {
    if (uri == null) {
      if (ready) backgrounds(pickRowIndex());
      return;
    }
    int request = ++importRequest;
    importSceneSnapshot = sceneChoice;
    importing = true;
    long nextVersion = customVersion + 1;
    if (ready) backgrounds(pickRowIndex());
    host.importWallpaper(this, uri, nextVersion, request);
  }

  void wallpaperImported(int request, long version, Backdrop.Frame frame) {
    if (request != importRequest) return;
    importing = false;
    if (frame == null || frame.image == null) {
      host.toast(s("无法使用所选图片", "Couldn't use this photo"));
      if (ready && inBackgroundMenu) backgrounds(pickRowIndex());
      return;
    }
    customAvailable = true;
    customVersion = version;
    failedLoad = false;
    pref.edit().putLong("customVersion", customVersion).apply();
    if (sceneChoice == importSceneSnapshot) {
      theme = Backdrop.CUSTOM;
      pref.edit().putInt("scene", theme).apply();
      sceneRequest++;
      loading = false;
      decoded(Backdrop.CUSTOM, customVersion, sceneRequest, frame);
      if (ready && inBackgroundMenu) backgrounds(0);
    } else if (ready && inBackgroundMenu) {
      backgrounds(backgroundRowFor(theme));
    }
  }

  private FocusPalette palette(Catalog.Entry e) {
    return appColors && e != null && e.palette != null && e.palette != FocusPalette.SILVER
        ? e.palette
        : tones.palette;
  }

  private void style(Cell cell) {
    cell.colors(
        palette(cell.app), cell.kind == Cell.TILE && tones.lightAt(cell.index, surface.raisedArt));
    if (cell.kind == Cell.TILE) cell.caption(tones.captionAt(cell.index, surface.raisedArt));
    if (cell.preview != null) preview(cell);
  }

  private void preview(Cell row) {
    // Show a scaled version of the border on the last visited favourite.
    FocusPalette p = palette(apps.get(shortcuts.get(lastCol)));
    row.sample(tones.lightAt(lastCol, surface.raisedArt) ? p.onLight : p.onDark);
  }

  private void analyze(Catalog.Entry entry) {
    if (!appColors || entry.art == null || entry.palette != null || entry.analyzing) return;
    entry.analyzing = true;
    host.analyze(this, entry, entry.art);
  }

  void analyzed(Catalog.Entry entry, FocusPalette p) {
    if (apps.get(entry.pkg) != entry) return;
    entry.analyzing = false;
    entry.palette = p;
    if (!appColors) return;
    refreshEntry(entry);
    if (sheet != null && entry.pkg.equals(shortcuts.get(lastCol))) {
      for (int i = 0; i < sheet.getChildCount(); i++) {
        Cell row = (Cell) sheet.getChildAt(i);
        if (row.preview != null) preview(row);
      }
    }
  }

  private void recolor() {
    for (int i = 0; i < cells.size(); i++) style(cells.valueAt(i));
    if (sheet != null)
      for (int i = 0; i < sheet.getChildCount(); i++) style((Cell) sheet.getChildAt(i));
    updateHint();
    tick();
  }

  void trim() {
    sceneRequest++;
    loading = false;
    sky = null;
    for (Catalog.Entry e : library) if (!shortcuts.contains(e.pkg)) e.art = null;
  }

  private void loadSlots(boolean reset) {
    shortcuts.clear();
    for (int i = 0; i < SLOT_COUNT; i++) {
      // Catalog puts available favorites first. Missing apps leave no holes on a fresh install.
      String initial = i < library.size() ? library.get(i).pkg : "";
      String id = reset ? initial : pref.getString("slot" + i, initial);
      if (shortcuts.contains(id)) id = "";
      shortcuts.add(id);
    }
  }

  private void saveSlots() {
    SharedPreferences.Editor edit = pref.edit();
    for (int i = 0; i < SLOT_COUNT; i++) edit.putString("slot" + i, shortcuts.get(i));
    edit.apply();
  }

  void install(List<Catalog.Entry> entries, List<Inputs.Source> inputs) {
    boolean same = ready && entries.size() == library.size();
    for (int i = 0; i < entries.size(); i++) {
      Catalog.Entry e = entries.get(i), old = apps.get(e.pkg);
      boolean equivalent =
          old != null
              && old.name.equals(e.name)
              && old.component.equals(e.component)
              && old.info.activityInfo.applicationInfo.sourceDir.equals(
                  e.info.activityInfo.applicationInfo.sourceDir);
      if (equivalent) {
        e.art = old.art;
        e.banner = old.banner;
        e.palette = old.palette;
      }
      if (same && (!equivalent || !library.get(i).pkg.equals(e.pkg))) same = false;
    }
    ports = inputs;
    if (same) {
      restoreFocus();
      return;
    }
    if (move != null) {
      focus = move.origin;
      move = null;
    }
    boolean first = !ready;
    String oldId = appIndex < library.size() ? library.get(appIndex).pkg : "";
    apps.clear();
    library.clear();
    for (Catalog.Entry e : entries) {
      apps.put(e.pkg, e);
      library.add(e);
    }
    if (first) {
      loadSlots(false);
      ready = true;
    }
    if (!apps.containsKey(pending) && section == PLACE) section = HOME;
    if (libraryPage() && library.isEmpty()) section = HOME;
    if (!library.isEmpty()) {
      appIndex =
          apps.containsKey(oldId)
              ? library.indexOf(apps.get(oldId))
              : bound(appIndex, library.size() - 1);
      libCol = appIndex % LIBRARY_COLS;
    }
    closeSheet();
    render(libraryPage() ? appIndex : first ? 0 : focus);
    if (appColors) for (Catalog.Entry e : library) analyze(e);
  }

  void emptyFallback() {
    if (!ready) install(Collections.emptyList(), Collections.emptyList());
  }

  List<Catalog.Entry> missingArt() {
    List<Catalog.Entry> todo = new ArrayList<>();
    for (String pkg : shortcuts) {
      Catalog.Entry e = apps.get(pkg);
      if (e != null && e.art == null && !todo.contains(e)) todo.add(e);
    }
    for (Catalog.Entry e : library) if (e.art == null && !todo.contains(e)) todo.add(e);
    return todo;
  }

  void artReady(Catalog.Entry entry, Catalog.Artwork art) {
    if (apps.get(entry.pkg) != entry || art.bitmap == null) return;
    entry.attach(art);
    refreshEntry(entry);
    analyze(entry);
  }

  private void refreshEntry(Catalog.Entry entry) {
    for (int i = 0; i < cells.size(); i++) {
      Cell v = cells.valueAt(i);
      if (v.app != entry) continue;
      style(v);
      v.invalidate();
      if (v.selected) updateHint();
    }
  }

  static void place(FrameLayout parent, View child, int x, int y, int w, int h) {
    LayoutParams lp = new LayoutParams(w, h);
    lp.leftMargin = x;
    lp.topMargin = y;
    parent.addView(child, lp);
  }

  void addCell(
      int type, int index, int glyph, String label, Catalog.Entry app, int x, int y, int w, int h) {
    Cell cell = new Cell(ctx, type, index, glyph, label, "", app);
    cell.setBounds(w, h);
    cell.motion = motion && ValueAnimator.areAnimatorsEnabled();
    style(cell);
    cell.pinned = app != null && shortcuts.contains(app.pkg);
    cell.setOnClickListener(
        v -> {
          if (sheet == null && cells.get(index) == v) {
            if (move != null) {
              if (type != Cell.TILE) return;
              moveTo(index);
            } else select(index, false);
            activate(false);
          }
        });
    if (type != Cell.BUTTON)
      cell.setOnLongClickListener(
          v -> {
            if (sheet == null && move == null && cells.get(index) == v) {
              select(index, false);
              activate(true);
            }
            return true;
          });
    cell.setOnFocusChangeListener(
        (v, on) -> {
          if (on && !building && sheet == null && cells.get(index) == v) {
            if (move == null) noteFocus(index, false);
            else if (type == Cell.TILE) moveTo(index);
            else cells.get(move.slot).requestFocus();
          }
        });
    cells.put(index, cell);
    FrameLayout parent =
        type != Cell.TILE ? surface : Nav.bottom(index) ? surface.lower : surface.first;
    if (type == Cell.TILE) y -= ((Strip) parent).base;
    int caption = type == Cell.TILE ? 50 : type == Cell.LIBRARY ? 35 : 0;
    place(parent, cell, x - Cell.PAD, y - Cell.PAD, w + 2 * Cell.PAD, h + 2 * Cell.PAD + caption);
  }

  /** Keep focus transforms separate from row motion. Horizontal changes never restart a slide. */
  final class Strip extends FrameLayout {
    final Glass shelf;
    final int base;

    Strip(boolean primary) {
      super(ctx);
      shelf = primary ? shelfGlass() : null;
      base = tileY(primary ? 0 : Nav.COLUMNS) - 48;
      setClipChildren(false);
      setClipToPadding(false);
      setWillNotDraw(!primary);
      setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas c) {
      if (shelf != null) {
        c.save();
        c.translate(0, -base);
        shelf.draw(c, tones.frost, getTranslationY());
        c.restore();
      }
    }
  }

  /** Only the two adjacent pages exist during a transition. The backdrop is never moved. */
  final class Page extends FrameLayout {
    final boolean drawer;
    Strip first, lower;
    boolean raisedArt;
    ValueAnimator slide;

    Page(boolean drawer) {
      super(ctx);
      this.drawer = drawer;
      setWillNotDraw(false);
      setClipChildren(false);
      setClipToPadding(false);
    }

    void addRows(int dest) {
      first = new Strip(true);
      lower = new Strip(false);
      // Accessibility services sort groups by their on-screen bounds. Each strip
      // occupies its own row below the controls, including the space for captions.
      for (Strip row : new Strip[] {first, lower})
        place(this, row, 0, row.base, SCREEN_W, TILE_H + 128);
      position(dest, true);
    }

    void stopRows() {
      if (slide != null) {
        slide.cancel();
        slide = null;
      }
    }

    void setOffset(float travel) {
      first.setTranslationY(travel * SHELF_SHIFT);
      first.invalidate();
      lower.setTranslationY(travel * LOWER_SHIFT);
    }

    void position(int dest, boolean now) {
      if (drawer || first == null) return;
      boolean showArt =
          section == HOME
              && move == null
              && panorama
              && !Nav.bottom(dest)
              && (access == null || !access.isTouchExplorationEnabled());
      if (!now && raisedArt == showArt) return;
      boolean changed = raisedArt != showArt;
      raisedArt = showArt;
      float from = first.getTranslationY() / SHELF_SHIFT, goal = showArt ? 1f : 0;
      stopRows();
      if (!now && motionEnabled() && from != goal) {
        // A single clock keeps both strips in phase, even after a rapid reversal.
        slide = ValueAnimator.ofFloat(from, goal);
        slide.setDuration(270);
        slide.setInterpolator(SLIDE);
        slide.addUpdateListener(
            a -> {
              float value = (float) a.getAnimatedValue();
              setOffset(value);
            });
        slide.start();
      } else setOffset(goal);
      if (changed)
        for (int i = 0; i < Nav.SLOT_COUNT; i++) {
          Cell cell = cells.get(i);
          if (cell != null) style(cell);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
      super.onDraw(c);
      drawHeading(c, drawer);
    }

    @Override
    public boolean hasOverlappingRendering() {
      return false;
    }
  }

  private void finishTurn() {
    surface.stopRows();
    if (outgoing != null) {
      Page old = outgoing;
      outgoing = null;
      old.animate().cancel();
      removeView(old);
    }
    surface.animate().cancel();
    surface.setAlpha(1);
    surface.setTranslationY(0);
    shade.animate().cancel();
    shade.setAlpha(surface.drawer ? 1 : 0);
  }

  void pauseMotion() {
    cancelKey();
    if (move != null) finishMove(false, true);
    blockRepeat = -1;
    finishTurn();
    surface.position(focus, true);
    hint.settle();
    for (int i = 0; i < cells.size(); i++) cells.valueAt(i).settle();
  }

  private void newPage(int slide) {
    finishTurn();
    boolean drawer = libraryPage();
    if (surface.drawer == drawer) {
      surface.removeAllViews();
      surface.first = surface.lower = null;
      return;
    }
    Page old = surface;
    old.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    old.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
    for (int i = 0; i < cells.size(); i++) {
      View child = cells.valueAt(i);
      child.setClickable(false);
      child.setLongClickable(false);
    }
    surface = new Page(drawer);
    addView(surface, indexOfChild(hint), new LayoutParams(SCREEN_W, SCREEN_H));
    if (slide == 0 || !motionEnabled()) {
      removeView(old);
      shade.setAlpha(drawer ? 1 : 0);
      return;
    }
    outgoing = old;
    shade.animate().alpha(drawer ? 1 : 0).setDuration(210).setInterpolator(DownHint.DIM).start();
    // ViewPropertyAnimator retains a previous entrance delay. Clear it when reversing.
    old.animate()
        .alpha(0)
        .translationY(-slide * 20f)
        .setStartDelay(0)
        .setDuration(106)
        .setInterpolator(DownHint.EASE)
        .withEndAction(
            () -> {
              if (outgoing == old) {
                outgoing = null;
                removeView(old);
              }
            })
        .start();
    // Let the outgoing title fade before introducing the new, spatially overlapping label.
    surface.setTranslationY(slide * 34f);
    surface.setAlpha(0);
    surface
        .animate()
        .alpha(1)
        .translationY(0)
        .setStartDelay(74)
        .setDuration(190)
        .setInterpolator(DownHint.EASE)
        .start();
  }

  void render(int to) {
    render(to, 0);
  }

  void render(int to, int slide) {
    cancelKey();
    building = true;
    newPage(slide);
    cells.clear();
    if (libraryPage() && !library.isEmpty()) {
      to = bound(to, library.size() - 1);
      int start = (to / PAGE) * PAGE;
      for (int i = start; i < Math.min(start + PAGE, library.size()); i++) {
        Catalog.Entry e = library.get(i);
        addCell(
            Cell.LIBRARY,
            i,
            0,
            e.name,
            e,
            90 + (i % LIBRARY_COLS) * 298,
            148 + ((i - start) / LIBRARY_COLS) * 202,
            250,
            140);
      }
    } else {
      if (!picking()) {
        String[] labels = {s("全部应用", "All apps"), s("输入源", "Inputs"), s("设置", "Settings")};
        int[] icons = {GRID, PORT, GEAR};
        for (int k = 0; k < 3; k++)
          addCell(Cell.BUTTON, ALL + k, icons[k], labels[k], null, TOP_X[k], 68, TOP_WIDTH[k], 68);
      }
      surface.addRows(to);
      for (int i = 0; i < 10; i++) {
        Catalog.Entry app = apps.get(shortcuts.get(i));
        addCell(
            Cell.TILE,
            i,
            0,
            app == null ? s("添加应用", "Add app") : app.name,
            app,
            tileX(i),
            tileY(i),
            TILE_W,
            TILE_H);
      }
    }
    building = false;
    if (cells.get(to) == null) to = 0;
    select(to, true);
    tick();
  }

  void noteFocus(int dest, boolean now) {
    if (cells.get(dest) == null) return;
    int prev = focus;
    focus = dest;
    if (section == EDIT && prev != dest) tick();
    surface.position(dest, now);
    if (libraryPage()) appIndex = focus;
    else if (section == HOME && focus >= 0) lastCol = focus % Nav.COLUMNS;
    if (prev != dest && cells.get(prev) != null) cells.get(prev).highlight(false, now);
    cells.get(dest).highlight(true, now);
    updateHint();
  }

  boolean bottom() {
    return section == HOME && move == null && Nav.bottom(focus);
  }

  private void updateHint() {
    Cell selected = cells.get(focus);
    hint.colors(selected == null ? tones.palette : selected.palette);
    boolean sliding = surface.slide != null && surface.slide.isRunning();
    hint.update(
        bottom() && sheet == null && !library.isEmpty(),
        chinese,
        motionEnabled() && sheet == null,
        sliding);
  }

  void select(int index, boolean immediate) {
    Cell v = cells.get(index);
    if (v == null) return;
    noteFocus(index, immediate);
    if (!v.hasFocus()) v.requestFocus();
  }

  void restoreFocus() {
    if (sheet != null) sheet.choose(sheet.index);
    else if (ready) select(focus, true);
  }

  void goHome() {
    if (!ready) return;
    closeSheet();
    section = HOME;
    move = null;
    origin = -1;
    pending = "";
    appIndex = libCol = 0;
    render(0);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    backdrop.draw(canvas, sky, tones);
  }

  private void drawHeading(Canvas canvas, boolean drawer) {
    if (!ready) return;
    if (drawer) {
      String title = section == PICK ? s("选择应用", "Choose an app") : s("全部应用", "All apps");
      ink.text(canvas, title, 88, 97, 46, WHITE, MEDIUM);
      float x = ink.width(title, 46, MEDIUM) + 113;
      ink.text(canvas, String.valueOf(library.size()), x, 96, 32, SECOND, NORMAL);
      if (library.size() > PAGE) {
        String pages = (appIndex / PAGE + 1) + " / " + ((library.size() + PAGE - 1) / PAGE);
        ink.mid(canvas, pages, 1754, 82, 31, WHITE, MEDIUM, Paint.Align.CENTER, 124);
        if (appIndex >= PAGE) ink.glyph(canvas, UP, 1657, 82, 31, SECOND);
        if ((appIndex / PAGE + 1) * PAGE < library.size())
          ink.glyph(canvas, DOWN, 1821, 82, 31, SECOND);
      } else {
        String msg = s("已添加到主页", "On Home");
        ink.glyph(canvas, STAR, 1780 - ink.width(msg, 28, NORMAL), 82, 31, tones.palette.accent);
        ink.mid(canvas, msg, 1810, 82, 28, SECOND, NORMAL, Paint.Align.RIGHT, 500);
      }
    } else {
      Date time = new Date();
      String clock = DateFormat.getTimeFormat(ctx).format(time);
      String date =
          new SimpleDateFormat(
                  chinese ? "M月d日   EEEE" : "EEEE, MMMM d",
                  chinese ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH)
              .format(time);
      int fg =
          tones.headerStyle == WallpaperPolicy.HEADER_DARK
              ? WallpaperPolicy.HEADER_DARK_TEXT
              : WHITE;
      int muted =
          tones.headerStyle == WallpaperPolicy.HEADER_DARK
              ? WallpaperPolicy.HEADER_DARK_MUTED
              : SECOND;
      if (tones.headerStyle == WallpaperPolicy.HEADER_SCRIM)
        ink.pen.setShadowLayer(8, 0, 2, 0xB0040914);
      ink.text(canvas, clock, 75, 139, 94, fg, LIGHT);
      ink.text(canvas, date, 82, 193, 31, muted, NORMAL);
      ink.pen.clearShadowLayer();
      if (picking()) {
        String note = section == PLACE ? s("添加到主页", "Add to Home") : s("整理主页", "Edit Home");
        String sub =
            section == PLACE && apps.get(pending) != null
                ? apps.get(pending).name
                : cells.get(focus).label;
        float tw =
            Math.max(ink.width(note, 35, MEDIUM), Math.min(490, ink.width(sub, 29, NORMAL))) + 115;
        ink.rect(canvas, 1812 - tw, 65, tw, 126, 27, 0xD70A1529);
        ink.glyph(
            canvas, section == EDIT ? PENCIL : MOVE, 1855 - tw, 127, 39, tones.palette.accent);
        ink.mid(canvas, note, 1894 - tw, 106, 35, WHITE, MEDIUM, Paint.Align.LEFT, tw - 99);
        ink.mid(canvas, sub, 1894 - tw, 152, 29, SECOND, NORMAL, Paint.Align.LEFT, tw - 99);
      } else {
        topBar.draw(canvas, tones.frost, 0);
        ink.line(canvas, 1458, 86, 1458, 118, 1.5f, 0x48FFFFFF);
        ink.line(canvas, 1654, 86, 1654, 118, 1.5f, 0x48FFFFFF);
      }
    }
  }

  static final class Row {
    final String label, detail;
    final int icon;
    final Runnable run;

    Row(String label, String detail, int icon, Runnable run) {
      this.label = label;
      this.detail = detail;
      this.icon = icon;
      this.run = run;
    }
  }

  Row option(String name, int icon, Runnable action) {
    return new Row(name, "", icon, action);
  }

  Row path(String name, Runnable action) {
    return option(name, RIGHT, action);
  }

  Row setting(String name, String action) {
    return option(name, EXIT, () -> host.start(new Intent(action)));
  }

  final class Sheet extends FrameLayout {
    final Row[] rows;
    final int top, height;
    final Glass panel;
    final String title, subtitle;
    final Runnable parent;
    int index;
    boolean placing = true;

    Sheet(String heading, String note, int at, Runnable prior, Row... choices) {
      super(ctx);
      setWillNotDraw(false);
      title = heading;
      subtitle = note;
      rows = choices;
      parent = prior;
      height = 200 + rows.length * 89;
      top = (SCREEN_H - height) / 2;
      panel = new Glass(578, top, 764, height, 58, true);
      index = bound(at, rows.length - 1);
      setClickable(true);
      setFocusable(false);
      setClipChildren(false);
      setContentDescription(heading + "  " + note);
      if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityPaneTitle(heading);
      for (int i = 0; i < rows.length; i++) {
        Row r = rows[i];
        Cell view = new Cell(ctx, Cell.OPTION, i, r.icon, r.label, r.detail, null);
        view.setBounds(696, 79);
        view.motion = motionEnabled();
        style(view);
        final int j = i;
        view.setOnFocusChangeListener(
            (v, gained) -> {
              if (gained && !placing && sheet == this) mark(j);
            });
        view.setOnClickListener(
            v -> {
              if (sheet == this) {
                choose(j);
                enter();
              }
            });
        place(
            this,
            view,
            612 - Cell.PAD,
            top + 130 + i * 89 - Cell.PAD,
            696 + 2 * Cell.PAD,
            79 + 2 * Cell.PAD);
      }
    }

    @Override
    protected void onDraw(Canvas c) {
      super.onDraw(c);
      c.drawColor(0xA8040913);
      panel.draw(c, tones.frost, 0);
      ink.mid(c, title, 636, top + 54, 40, WHITE, MEDIUM, Paint.Align.LEFT, 648);
      ink.mid(c, subtitle, 637, top + 98, 27, SECOND, NORMAL, Paint.Align.LEFT, 650);
      for (int i = 1; i < rows.length; i++)
        ink.line(c, 638, top + 125 + i * 89, 1282, top + 125 + i * 89, 1.3f, 0x22D8E4F1);
      ink.glyph(c, BACK, 651, top + height - 42, 28, SECOND);
      ink.mid(
          c, s("返回", "Back"), 681, top + height - 42, 26, SECOND, NORMAL, Paint.Align.LEFT, 230);
    }

    void mark(int dest) {
      if (index != dest) ((Cell) getChildAt(index)).highlight(false, placing);
      index = dest;
      ((Cell) getChildAt(index)).highlight(true, placing);
    }

    void choose(int idx) {
      mark(bound(idx, rows.length - 1));
      getChildAt(index).requestFocus();
      placing = false;
    }

    void enter() {
      Row r = rows[index];
      closeSheet();
      r.run.run();
    }
  }

  void menu(String title, String subtitle, int at, Runnable parent, Row... choices) {
    closeSheet();
    cancelKey();
    if (choices.length == 0) return;
    surface.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    surface.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
    sheet = new Sheet(title, subtitle, at, parent, choices);
    updateHint();
    addView(sheet, new LayoutParams(SCREEN_W, SCREEN_H));
    sheet.choose(sheet.index);
    if (android.os.Build.VERSION.SDK_INT < 28)
      sheet.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
  }

  void closeSheet() {
    inBackgroundMenu = false;
    if (sheet == null) return;
    cancelKey();
    Sheet old = sheet;
    int current = focus;
    removeView(old);
    sheet = null;
    surface.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
    surface.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    select(current, true);
  }

  void openLibrary(boolean choose, int previous) {
    if (library.isEmpty()) {
      settings(0);
      return;
    }
    boolean fromHome = !choose && section == HOME;
    if (fromHome) libraryOrigin = bottom() ? focus : ALL;
    section = choose ? PICK : LIB;
    appIndex = bound(previous, library.size() - 1);
    libCol = appIndex % LIBRARY_COLS;
    render(appIndex, fromHome ? 1 : 0);
  }

  void closeLibrary() {
    section = HOME;
    render(libraryOrigin, -1);
  }

  private void beginMove(int slot) {
    if (move != null || !apps.containsKey(shortcuts.get(slot))) return;
    if (section == LIB) {
      section = HOME;
      render(slot, -1);
    }
    move = new ShortcutMove(slot);
    captureTiles(null);
    arrangeTiles(slot, false, false);
    playSoundEffect(SoundEffectConstants.CLICK);
  }

  private void moveTo(int dest) {
    if (move.slot == dest) return;
    captureTiles(move);
    if (move.moveTo(dest)) arrangeTiles(dest, true, false);
  }

  private void finishMove(boolean commit, boolean now) {
    ShortcutMove preview = move;
    if (preview == null) return;
    // On cancellation, capture by original slot so every displaced tile slides back.
    captureTiles(commit ? null : preview);
    if (commit) {
      preview.commit(shortcuts);
      saveSlots();
    }
    move = null;
    arrangeTiles(commit ? preview.slot : preview.origin, false, now);
  }

  private float rowY(int i) {
    return tileY(i) + (Nav.bottom(i) ? surface.lower : surface.first).getTranslationY();
  }

  private void captureTiles(ShortcutMove order) {
    // Track artwork by its original slot, even for multiple empty slots.
    for (int i = 0; i < SLOT_COUNT; i++) {
      int source = order == null ? i : order.sourceAt(i);
      if (positions[source] == null) positions[source] = new Cell.Pose();
      positions[source].capture(cells.get(i), tileX(i), rowY(i));
    }
  }

  private void arrangeTiles(int dest, boolean step, boolean now) {
    boolean moving = move != null;
    surface.first.setTranslationZ(Nav.bottom(dest) ? 0 : 1);
    surface.lower.setTranslationZ(Nav.bottom(dest) ? 1 : 0);
    for (int i = 0; i < SLOT_COUNT; i++) {
      if (step && i != focus && i != dest) continue;
      int source = moving ? move.sourceAt(i) : i;
      Cell cell = cells.get(i);
      Catalog.Entry app = apps.get(shortcuts.get(source));
      String title = app == null ? s("添加应用", "Add app") : app.name;
      String description =
          moving && dest == i
              ? s("正在移动", "Moving ") + title + ", " + (i + 1) + " / " + SLOT_COUNT
              : title;
      cell.motion = motionEnabled();
      cell.arrange(app, title, description, dest == i, moving, positions[source], rowY(i), now);
      style(cell);
    }
    select(dest, now);
  }

  void chooseFor(int slot) {
    origin = slot;
    int prev = library.indexOf(apps.get(shortcuts.get(slot)));
    openLibrary(true, Math.max(0, prev));
  }

  void apply(int slot, String pkg) {
    Nav.put(shortcuts, slot, pkg);
    saveSlots();
    pending = "";
    origin = -1;
    section = HOME;
    render(slot);
  }

  void details(Catalog.Entry e) {
    host.start(
        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + e.pkg)));
  }

  void options() {
    if (!ready || sheet != null) return;
    Cell cell = cells.get(focus);
    if (cell == null) return;
    if (section == PICK || section == PLACE || move != null) return;
    if (focus < 0) {
      settings(4);
      return;
    }
    final int at = focus;
    Catalog.Entry target = cell.app;
    if (target == null) {
      chooseFor(at);
      return;
    }
    if (section != LIB) {
      menu(
          target.name,
          s("主页快捷方式", "Home shortcut"),
          0,
          null,
          path(s("移动", "Move"), () -> beginMove(at)),
          path(s("替换应用", "Replace app"), () -> chooseFor(at)),
          option(s("从主页移除", "Remove from Home"), LEFT, () -> apply(at, "")),
          option(s("应用信息", "App info"), EXIT, () -> details(target)));
    } else {
      final int pinned = shortcuts.indexOf(target.pkg);
      Row link =
          pinned >= 0
              ? path(s("移动主页位置", "Move on Home"), () -> beginMove(pinned))
              : path(
                  s("添加到主页", "Add to Home"),
                  () -> {
                    section = PLACE;
                    pending = target.pkg;
                    int i = 0;
                    while (i < SLOT_COUNT && apps.containsKey(shortcuts.get(i))) i++;
                    render(i == SLOT_COUNT ? 5 : i);
                  });
      menu(
          target.name,
          target.isTv ? s("电视应用", "TV app") : s("手机应用可能需要鼠标", "This app may need a pointer"),
          0,
          null,
          link,
          option(s("应用信息", "App info"), EXIT, () -> details(target)));
    }
  }

  void inputs() {
    List<Row> list = new ArrayList<>();
    Catalog.Entry tv = apps.get(Catalog.TV);
    if (tv != null) list.add(option(s("电视直播", "Live TV"), TV, () -> host.start(tv.launchIntent())));
    for (Inputs.Source port : ports)
      list.add(option("HDMI " + port.port, PORT, () -> host.start(new Intent(port.intent))));
    if (list.isEmpty()) list.add(setting(s("电视设置", "TV settings"), Settings.ACTION_SETTINGS));
    menu(
        s("输入源", "Inputs"),
        ports.isEmpty()
            ? s("也可以按遥控器上的输入源键", "You can also use the Input key")
            : s("选择要观看的信号源", "Select a source"),
        0,
        null,
        list.toArray(new Row[0]));
  }

  void settings(int at) {
    menu(
        s("设置", "Settings"),
        s("电视与桌面", "TV and Home"),
        at,
        null,
        setting(s("电视设置", "TV settings"), Settings.ACTION_SETTINGS),
        setting(s("网络", "Network"), Settings.ACTION_WIFI_SETTINGS),
        setting(s("画面", "Picture"), Settings.ACTION_DISPLAY_SETTINGS),
        setting(s("声音", "Sound"), Settings.ACTION_SOUND_SETTINGS),
        path(s("桌面偏好设置", "Bako preferences"), () -> preferences(0)));
  }

  private String sceneName(int scene) {
    if (scene == Backdrop.CUSTOM) return s("自定义照片", "Custom photo");
    if (scene == Backdrop.DUSK) return s("暮色", "Dusk");
    if (scene == Backdrop.NIGHT) return s("月夜", "Moonlight");
    return s("纯色", "Solid");
  }

  private int backgroundRowFor(int scene) {
    if (customAvailable) {
      if (scene == Backdrop.CUSTOM) return 0;
      if (scene == Backdrop.DUSK) return 1;
      if (scene == Backdrop.NIGHT) return 2;
      return 3;
    }
    if (scene == Backdrop.DUSK) return 0;
    if (scene == Backdrop.NIGHT) return 1;
    return 2;
  }

  private int pickRowIndex() {
    return customAvailable ? 4 : 3;
  }

  private Row backgroundChoice(int scene, int rowIndex) {
    boolean active = theme == scene;
    return new Row(
        sceneName(scene),
        active ? s("当前", "Active") : "",
        active ? CHECK : 0,
        () -> {
          setScene(scene);
          backgrounds(rowIndex);
        });
  }

  private void chooseCustomPhoto() {
    if (importing) {
      backgrounds(pickRowIndex());
      return;
    }
    host.pickWallpaper(this);
  }

  void backgrounds(int at) {
    List<Row> rows = new ArrayList<>();
    if (customAvailable) rows.add(backgroundChoice(Backdrop.CUSTOM, rows.size()));
    rows.add(backgroundChoice(Backdrop.DUSK, rows.size()));
    rows.add(backgroundChoice(Backdrop.NIGHT, rows.size()));
    rows.add(backgroundChoice(Backdrop.PLAIN, rows.size()));
    rows.add(
        new Row(
            customAvailable
                ? s("更换自定义照片", "Change custom photo")
                : s("选择自定义照片", "Choose custom photo"),
            importing ? s("导入中…", "Importing…") : "",
            EXIT,
            this::chooseCustomPhoto));
    if (customAvailable)
      rows.add(option(s("移除自定义照片", "Remove custom photo"), LEFT, this::confirmRemoveWallpaper));
    String subtitle =
        importing
            ? s("正在导入所选照片…", "Importing selected photo…")
            : customAvailable
                ? s("内置壁纸或已保存的照片", "Bundled themes or your saved photo")
                : s("内置壁纸或本地照片", "Bundled themes or a local photo");
    menu(s("背景", "Background"), subtitle, at, () -> preferences(1), rows.toArray(new Row[0]));
    inBackgroundMenu = true;
  }

  void confirmRemoveWallpaper() {
    if (!customAvailable) {
      backgrounds(backgroundRowFor(theme));
      return;
    }
    if (importing) {
      backgrounds(pickRowIndex());
      return;
    }
    menu(
        s("移除自定义照片？", "Remove custom photo?"),
        s("仅删除桌面保存的副本，原图不受影响", "The original photo will stay where it is"),
        0,
        () -> backgrounds(5),
        option(s("取消", "Cancel"), LEFT, () -> backgrounds(5)),
        option(s("移除", "Remove"), CHECK, this::removeCustomWallpaper));
  }

  private void removeCustomWallpaper() {
    importRequest++;
    importing = false;
    customAvailable = false;
    customVersion++;
    failedLoad = false;
    pref.edit().putLong("customVersion", customVersion).apply();
    Backdrop.invalidateCustom();
    host.removeCustomWallpaper(this);
    if (theme == Backdrop.CUSTOM) setScene(Backdrop.DUSK);
    backgrounds(backgroundRowFor(theme));
  }

  void preferences(int at) {
    menu(
        s("桌面偏好设置", "Bako preferences"),
        s("白箱", "Bako Launcher"),
        at,
        () -> settings(4),
        path(
            s("整理主页", "Edit Home"),
            () -> {
              section = EDIT;
              origin = -1;
              render(0);
            }),
        new Row(
            s("背景", "Background"),
            sceneName(theme),
            RIGHT,
            () -> backgrounds(backgroundRowFor(theme))),
        new Row(
            s("焦点配色", "Focus colors"),
            appColors ? s("跟随应用", "App artwork") : s("跟随壁纸", "Wallpaper"),
            RIGHT,
            () -> {
              appColors = !appColors;
              pref.edit().putBoolean("appColors", appColors).apply();
              if (appColors) for (Catalog.Entry entry : library) analyze(entry);
              recolor();
              preferences(2);
            }),
        new Row(
            s("语言  /  Language", "Language  /  语言"),
            s("中文", "English"),
            RIGHT,
            () -> {
              chinese = !chinese;
              pref.edit().putBoolean("zh", chinese).apply();
              render(focus);
              preferences(3);
            }),
        new Row(
            s("焦点动画", "Focus motion"),
            motion ? s("开", "On") : s("关", "Off"),
            RIGHT,
            () -> {
              motion = !motion;
              pref.edit().putBoolean("motion", motion).apply();
              render(focus);
              preferences(4);
            }),
        new Row(
            s("主页布局", "Home layout"),
            panorama ? s("全景", "Panorama") : s("双排常显", "Two rows"),
            RIGHT,
            () -> {
              panorama = !panorama;
              pref.edit().putBoolean("panorama", panorama).apply();
              render(focus);
              preferences(5);
            }),
        setting(s("选择默认桌面", "Choose Home app"), Settings.ACTION_HOME_SETTINGS),
        path(s("恢复默认排列", "Reset shortcuts"), this::confirmReset));
    preview((Cell) sheet.getChildAt(2));
  }

  void confirmReset() {
    menu(
        s("恢复默认排列？", "Reset shortcuts?"),
        s("仅调整主页上的十个位置", "Only the ten positions on Home will change"),
        0,
        () -> preferences(7),
        option(s("取消", "Cancel"), LEFT, () -> preferences(7)),
        option(
            s("确认恢复", "Reset"),
            CHECK,
            () -> {
              loadSlots(true);
              saveSlots();
              goHome();
            }));
  }

  void activate(boolean extended) {
    if (!ready) return;
    if (sheet != null) {
      if (!extended) sheet.enter();
      return;
    }
    Cell tile = cells.get(focus);
    if (tile == null) return;
    if (move != null) {
      if (!extended) finishMove(true, false);
      return;
    }
    if (section == PLACE) {
      if (!extended) apply(focus, pending);
      return;
    }
    if (section == PICK) {
      if (!extended && tile.app != null) apply(origin, tile.app.pkg);
      return;
    }
    if (extended && (section == HOME || section == EDIT) && tile.app != null) {
      beginMove(focus);
      return;
    }
    if (extended || section == EDIT) {
      options();
      return;
    }
    if (focus == ALL) {
      openLibrary(false, appIndex);
      return;
    }
    if (focus == INPUTS) {
      inputs();
      return;
    }
    if (focus == SETTINGS) {
      settings(0);
      return;
    }
    if (tile.app == null) {
      chooseFor(focus);
      return;
    }
    host.start(tile.app.launchIntent());
  }

  void back() {
    cancelKey();
    if (!ready) return;
    if (sheet != null) {
      Runnable parent = sheet.parent;
      closeSheet();
      if (parent != null) parent.run();
      return;
    }
    if (move != null) {
      finishMove(false, false);
      return;
    }
    if (section == PLACE) {
      pending = "";
      openLibrary(false, appIndex);
      return;
    }
    if (section == LIB) {
      closeLibrary();
      return;
    }
    if (section == PICK) {
      section = HOME;
      pending = "";
      render(Math.max(0, origin));
      origin = -1;
      return;
    }
    if (section == EDIT) {
      goHome();
      return;
    }
    if (focus != 0) select(0, false);
    else host.leavePreview();
  }

  void navigate(int direction, int repeat) {
    if (!ready) return;
    int was = sheet != null ? sheet.index : focus;
    if (sheet != null) {
      if (direction == Nav.UP || direction == Nav.DOWN)
        sheet.choose(was + (direction == Nav.UP ? -1 : 1));
      else if (direction == Nav.LEFT) back();
      else if (direction == Nav.RIGHT && sheet.rows[was].icon == Ink.RIGHT) sheet.enter();
    } else if (move != null) {
      int dest = Nav.home(focus, direction, lastCol, true);
      if (dest == focus) {
        if (repeat == 0 && motionEnabled()) cells.get(focus).nudge(direction);
      } else moveTo(dest);
    } else if (section == LIB && Nav.returnToShortcuts(libraryOrigin, focus, direction)) {
      if (repeat != 0) return;
      blockRepeat = direction;
      closeLibrary();
    } else if (libraryPage()) {
      int dest = Nav.grid(focus, direction, library.size(), libCol);
      if (direction == Nav.RIGHT || direction == Nav.LEFT) libCol = dest % LIBRARY_COLS;
      if (dest / PAGE != focus / PAGE) render(dest);
      else select(dest, false);
    } else if (bottom() && direction == Nav.DOWN && !library.isEmpty()) {
      if (repeat != 0) return;
      blockRepeat = direction;
      openLibrary(false, 0);
    } else {
      select(Nav.home(focus, direction, lastCol, picking()), false);
    }
    int now = sheet != null ? sheet.index : focus;
    if (was != now)
      playSoundEffect(
          new int[] {
                SoundEffectConstants.NAVIGATION_UP,
                SoundEffectConstants.NAVIGATION_DOWN,
                SoundEffectConstants.NAVIGATION_LEFT,
                SoundEffectConstants.NAVIGATION_RIGHT
              }
              [direction]);
  }

  void tab(boolean backward) {
    if (!ready) return;
    if (sheet != null) {
      sheet.choose(step(sheet.index, 0, sheet.rows.length, backward));
      return;
    }
    if (move != null) {
      moveTo(step(focus, 0, SLOT_COUNT, backward));
      return;
    }
    int min = (libraryPage() || picking()) ? 0 : ALL;
    int next = step(focus, min, cells.size(), backward);
    if (libraryPage()) {
      next = step(focus, 0, library.size(), backward);
      libCol = next % LIBRARY_COLS;
      if (next / PAGE != focus / PAGE) {
        render(next);
        return;
      }
    }
    select(next, false);
  }

  private boolean canHold() {
    return move == null
        && sheet == null
        && pressed != null
        && pressed.app != null
        && (section == HOME || section == EDIT || section == LIB);
  }

  private final Runnable hold =
      () -> {
        if (canHold() && !longTriggered && pressed.isLongClickable()) {
          longTriggered = true;
          pressed.setPressed(false);
          pressed.performLongClick();
        }
      };

  void cancelKey() {
    removeCallbacks(hold);
    if (pressed != null) pressed.setPressed(false);
    pressed = null;
    pressedKey = -1;
    longTriggered = false;
  }

  boolean handle(KeyEvent event) {
    int code = event.getKeyCode(), repeat = event.getRepeatCount();
    boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
    boolean up = event.getAction() == KeyEvent.ACTION_UP;
    if (!down && !up) return false;
    switch (code) {
      case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_NUMPAD_ENTER:
      case KeyEvent.KEYCODE_SPACE:
      case KeyEvent.KEYCODE_BUTTON_A:
        if (down && repeat == 0 && ready && pressed == null) {
          pressed = sheet == null ? cells.get(focus) : (Cell) sheet.getChildAt(sheet.index);
          if (pressed == null) return true;
          pressedKey = code;
          pressed.setPressed(true);
          if (canHold()) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
        } else if (down && pressedKey == code && event.isLongPress() && canHold()) {
          removeCallbacks(hold);
          hold.run();
        } else if (up && pressedKey == code) {
          if (!event.isCanceled()
              && !longTriggered
              && canHold()
              && event.getEventTime() - event.getDownTime()
                  >= ViewConfiguration.getLongPressTimeout()) hold.run();
          Cell source = pressed;
          boolean click = source != null && !event.isCanceled() && !longTriggered;
          cancelKey();
          if (click) source.performClick();
        }
        return true;
      case KeyEvent.KEYCODE_DPAD_UP:
      case KeyEvent.KEYCODE_DPAD_DOWN:
      case KeyEvent.KEYCODE_DPAD_LEFT:
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        int direction = code - KeyEvent.KEYCODE_DPAD_UP;
        if (up || repeat == 0) blockRepeat = -1;
        if (down
            && (!longTriggered || move != null)
            && allowRepeat(event.getEventTime(), lastArrow, repeat)) {
          if (repeat != 0 && direction == blockRepeat) return true;
          if (sheet != null && (direction == Nav.LEFT || direction == Nav.RIGHT) && repeat > 0)
            return true;
          cancelKey();
          lastArrow = event.getEventTime();
          navigate(direction, repeat);
        }
        return true;
      case KeyEvent.KEYCODE_BACK:
      case KeyEvent.KEYCODE_ESCAPE:
      case KeyEvent.KEYCODE_BUTTON_B:
        if (down && repeat == 0) back();
        return true;
      case KeyEvent.KEYCODE_TAB:
        if (down && repeat == 0) {
          cancelKey();
          tab(event.isShiftPressed());
        }
        return true;
      case KeyEvent.KEYCODE_MENU:
      case KeyEvent.KEYCODE_BUTTON_X:
        if (down && repeat == 0) {
          cancelKey();
          if (sheet == null) options();
          else back();
        }
        return true;
      case KeyEvent.KEYCODE_PAGE_UP:
      case KeyEvent.KEYCODE_PAGE_DOWN:
        if (!libraryPage() || sheet != null) return false;
        if (down && repeat == 0)
          render(
              bound(
                  focus + (code == KeyEvent.KEYCODE_PAGE_DOWN ? PAGE : -PAGE), library.size() - 1));
        return true;
      default:
        if (move != null && code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return true;
        if (code >= KeyEvent.KEYCODE_0
            && code <= KeyEvent.KEYCODE_9
            && section == HOME
            && sheet == null
            && ready) {
          if (down && repeat == 0) {
            cancelKey();
            select(digit(code - KeyEvent.KEYCODE_0), false);
            activate(false);
          }
          return true;
        }
        return false;
    }
  }
}
