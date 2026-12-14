package dev.bako.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;

/** Decode once, at the actual UI resolution. */
final class Backdrop {
  static final int CUSTOM = WallpaperPolicy.CUSTOM;
  static final int DUSK = WallpaperPolicy.DUSK;
  static final int NIGHT = WallpaperPolicy.NIGHT;
  static final int PLAIN = WallpaperPolicy.PLAIN;

  private static final int SAMPLE_W = 96, SAMPLE_H = 54;

  static final class Tones {
    final FocusPalette palette;
    final Bitmap frost;
    final int lightMask, panoramaMask, captions, headerStyle;
    final boolean footerScrim;

    Tones(
        FocusPalette palette,
        int lightMask,
        int panoramaMask,
        Bitmap sample,
        int captions,
        int headerStyle,
        boolean footerScrim) {
      this.palette = palette;
      this.lightMask = lightMask;
      this.panoramaMask = panoramaMask;
      this.frost = sample;
      this.captions = captions;
      this.headerStyle = headerStyle;
      this.footerScrim = footerScrim;
    }

    boolean lightAt(int slot, boolean panorama) {
      return ((panorama ? panoramaMask : lightMask) & (1 << slot)) != 0;
    }

    int captionAt(int slot, boolean panorama) {
      return (captions >>> (2 * (slot + (panorama ? Nav.SLOT_COUNT : 0)))) & 3;
    }
  }

  static final class Frame {
    final Bitmap image;
    final Tones tones;

    Frame(Bitmap bitmap, Tones style) {
      image = bitmap;
      tones = style;
    }
  }

  // Only the palette, masks, contrast flags, and a 48 x 27 sample survive a trim.
  // Never retain a full wallpaper bitmap in static state.
  private static final Object CACHE_LOCK = new Object();
  private static Tones duskCache, nightCache, customCache;
  private static String customStamp;

  private static final Tones DARK =
      new Tones(FocusPalette.SILVER, 0, 0, null, 0, WallpaperPolicy.HEADER_LIGHT, false);

  static Tones fallback(int scene) {
    return DARK;
  }

  private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
  private final Paint topScrim = new Paint(Paint.DITHER_FLAG);
  private final Paint footer = new Paint(Paint.DITHER_FLAG);
  private final Rect area = new Rect(0, 0, Board.SCREEN_W, Board.SCREEN_H);

  Backdrop() {
    topScrim.setShader(
        new LinearGradient(
            0,
            0,
            0,
            340,
            new int[] {0xD0061326, 0xC4061326, 0xAE061326, 0x52061326, 0x00061326},
            new float[] {0f, 0.45f, 0.65f, 0.84f, 1f},
            Shader.TileMode.CLAMP));
    footer.setShader(
        new LinearGradient(
            0,
            410,
            0,
            Board.SCREEN_H,
            new int[] {0x00061326, 0x14061326, 0x48061326, 0x9B061326, 0xDA061326, 0xED061326},
            new float[] {0f, 0.26f, 0.42f, 0.6f, 0.79f, 1f},
            Shader.TileMode.CLAMP));
  }

  static Frame load(Context context, int theme, long customVersion) {
    if (theme == PLAIN) return new Frame(null, DARK);
    Bitmap image =
        theme == CUSTOM
            ? CustomWallpaper.load(context)
            : decodeBundled(context.getResources(), theme);
    if (image == null) return new Frame(null, fallback(theme));
    Tones tones = fallback(theme);
    synchronized (CACHE_LOCK) {
      try {
        if (theme == CUSTOM) {
          String stamp = CustomWallpaper.stamp(context, customVersion);
          if (customCache == null || stamp == null || !stamp.equals(customStamp)) {
            customCache = survey(image, CUSTOM);
            customStamp = stamp;
          }
          tones = customCache;
        } else if (theme == DUSK) {
          if (duskCache == null) duskCache = survey(image, DUSK);
          tones = duskCache;
        } else if (theme == NIGHT) {
          if (nightCache == null) nightCache = survey(image, NIGHT);
          tones = nightCache;
        }
      } catch (RuntimeException | OutOfMemoryError ignored) {
        // Keep the decoded image with neutral fallback tones.
      }
    }
    return new Frame(image, tones);
  }

  /** Survey and cache a freshly imported custom bitmap without re-reading disk. */
  static Frame prepareCustom(Bitmap image, String stamp) {
    if (image == null) return new Frame(null, DARK);
    Tones tones = DARK;
    synchronized (CACHE_LOCK) {
      try {
        tones = survey(image, CUSTOM);
        customCache = tones;
        customStamp = stamp;
      } catch (RuntimeException | OutOfMemoryError ignored) {
        customCache = null;
        customStamp = null;
      }
    }
    return new Frame(image, tones);
  }

  static void invalidateCustom() {
    synchronized (CACHE_LOCK) {
      customCache = null;
      customStamp = null;
    }
  }

  private static Bitmap decodeBundled(Resources resources, int theme) {
    int resId = theme == DUSK ? R.drawable.dusk : theme == NIGHT ? R.drawable.blue : 0;
    if (resId == 0) return null;
    try {
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inScaled = false;
      return BitmapFactory.decodeResource(resources, resId, options);
    } catch (RuntimeException | OutOfMemoryError ignored) {
      return null;
    }
  }

  // The hue comes from unshaded art. Read the same tiny canvas again after any adaptive
  // scrims are applied to judge each actual outline, caption, and glass sample.
  private static Tones survey(Bitmap image, int theme) {
    Bitmap tiny = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
    try {
      Canvas c = new Canvas(tiny);
      c.scale(SAMPLE_W / (float) Board.SCREEN_W, SAMPLE_H / (float) Board.SCREEN_H);
      Backdrop paint = new Backdrop();
      c.drawBitmap(image, null, paint.area, paint.filter);
      int[] pixels = new int[SAMPLE_W * SAMPLE_H];
      tiny.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
      FocusPalette palette = FocusPalette.from(pixels);

      int headerStyle = WallpaperPolicy.HEADER_LIGHT;
      boolean footerScrim = false;
      if (theme == CUSTOM) {
        headerStyle = WallpaperPolicy.headerStyle(pixels, SAMPLE_W, SAMPLE_H);
        footerScrim = WallpaperPolicy.needsFooterScrim(pixels, SAMPLE_W, SAMPLE_H);
        if (headerStyle == WallpaperPolicy.HEADER_SCRIM || footerScrim) {
          if (headerStyle == WallpaperPolicy.HEADER_SCRIM) paint.drawTopScrim(c);
          if (footerScrim) paint.drawFooterScrim(c);
          tiny.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
        }
      }

      Bitmap sample = Bitmap.createScaledBitmap(tiny, 48, 27, true);
      int mask = 0, panorama = 0, captions = 0;
      for (int i = 0; i < Nav.SLOT_COUNT; i++) {
        captions |= captionAt(pixels, i, 0) << (2 * i);
        if (i < Nav.COLUMNS) {
          captions |= captionAt(pixels, i, Board.SHELF_SHIFT) << (2 * (i + Nav.SLOT_COUNT));
        }
      }
      Glass shelf = Board.shelfGlass();
      // Evaluate the real backing material at both of its resting positions.
      for (int y : new int[] {0, Board.SHELF_SHIFT}) {
        c.save();
        c.translate(0, y);
        shelf.draw(c, sample, y);
        c.restore();
        tiny.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
        if (y == 0) {
          for (int i = 0; i < Nav.SLOT_COUNT; i++) if (lightAt(pixels, i, 0)) mask |= 1 << i;
        } else {
          for (int i = 0; i < Nav.COLUMNS; i++) if (lightAt(pixels, i, y)) panorama |= 1 << i;
        }
      }
      return new Tones(palette, mask, panorama, sample, captions, headerStyle, footerScrim);
    } finally {
      tiny.recycle();
    }
  }

  // The label sits below the glass. Use its own worst-case sample, including both ends of
  // long titles. 0 = white, 1 = ink, 2 = white on a dark backing for mixed imagery.
  private static int captionAt(int[] pixels, int slot, int offset) {
    int left = Board.tileX(slot), top = Board.tileY(slot) + offset;
    int y = top + Board.TILE_H + (Nav.bottom(slot) ? 54 : 72);
    double white = 21, dark = 21;
    for (int row = 0; row < SAMPLE_H; row++) {
      if (Math.abs((2 * row + 1) * Board.SCREEN_H / (2 * SAMPLE_H) - y) > 21) continue;
      for (int col = 0; col < SAMPLE_W; col++) {
        int x = (2 * col + 1) * Board.SCREEN_W / (2 * SAMPLE_W);
        if (x < left - 10 || x > left + Board.TILE_W + 10) continue;
        int pixel = pixels[row * SAMPLE_W + col];
        white = Math.min(white, FocusPalette.contrast(pixel, Ink.WHITE));
        dark = Math.min(dark, FocusPalette.contrast(pixel, Ink.DARK));
      }
    }
    return white >= 4.5 ? 0 : dark >= 4.5 ? 1 : 2;
  }

  private static boolean lightAt(int[] pixels, int slot, int offset) {
    int left = Board.tileX(slot), top = Board.tileY(slot) + offset;
    int right = left + Board.TILE_W, bottom = top + Board.TILE_H;
    double vote = 0;
    for (int j = 0; j < SAMPLE_H; j++) {
      int y = (2 * j + 1) * Board.SCREEN_H / (2 * SAMPLE_H);
      if (y < top - 28 || y > bottom + 28) continue;
      for (int i = 0; i < SAMPLE_W; i++) {
        int x = (2 * i + 1) * Board.SCREEN_W / (2 * SAMPLE_W);
        if (x < left - 28 || x > right + 28 || (x > left && x < right && y > top && y < bottom))
          continue;
        double lum = FocusPalette.luminance(pixels[j * SAMPLE_W + i]);
        // Soft majority around the crossover between a deep and a bright stroke.
        vote += Math.max(-1, Math.min(1, (lum - 0.205) / 0.145));
      }
    }
    return vote > 0;
  }

  static FocusPalette artwork(Bitmap source) {
    if (source == null) return FocusPalette.SILVER;
    int width = source.getWidth() > source.getHeight() ? 32 : 24;
    int height = width == 32 ? 18 : 24;
    Bitmap small = null;
    try {
      small = Bitmap.createScaledBitmap(source, width, height, true);
      int[] pixels = new int[width * height];
      small.getPixels(pixels, 0, width, 0, 0, width, height);
      return FocusPalette.from(pixels);
    } catch (RuntimeException | OutOfMemoryError ignored) {
      return FocusPalette.SILVER;
    } finally {
      if (small != null && small != source) small.recycle();
    }
  }

  void draw(Canvas c, Bitmap sky, Tones tones) {
    if (sky == null) {
      c.drawColor(0xFF0B1322);
      return;
    }
    c.drawBitmap(sky, null, area, filter);
    if (tones != null) {
      if (tones.headerStyle == WallpaperPolicy.HEADER_SCRIM) drawTopScrim(c);
      if (tones.footerScrim) drawFooterScrim(c);
    }
  }

  private void drawTopScrim(Canvas c) {
    c.drawRect(0, 0, Board.SCREEN_W, 340, topScrim);
  }

  private void drawFooterScrim(Canvas c) {
    c.drawRect(0, 410, Board.SCREEN_W, Board.SCREEN_H, footer);
  }
}
