package dev.bako.launcher;

import java.util.List;
import java.util.Locale;

/**
 * Pure policy and geometry rules for backgrounds, fresh-install locale defaults, bounded image
 * decoding, EXIF orientation, and contrast checks.
 */
final class WallpaperPolicy {
  static final int CUSTOM = 0, DUSK = 1, NIGHT = 2, PLAIN = 3;
  static final int HEADER_LIGHT = 0, HEADER_DARK = 1, HEADER_SCRIM = 2;

  static final int EXIF_NORMAL = 1;
  static final int EXIF_FLIP_HORIZONTAL = 2;
  static final int EXIF_ROTATE_180 = 3;
  static final int EXIF_FLIP_VERTICAL = 4;
  static final int EXIF_TRANSPOSE = 5;
  static final int EXIF_ROTATE_90 = 6;
  static final int EXIF_TRANSVERSE = 7;
  static final int EXIF_ROTATE_270 = 8;

  static final int MAX_DECODE_SIDE = 3840;
  static final long MAX_DECODE_PIXELS = 6_000_000L;

  static final int HEADER_DARK_TEXT = 0xFF10263B;
  static final int HEADER_DARK_MUTED = 0xFF233D55;
  private static final int LIGHT_MUTED_TEXT = 0xFFCED9E9;
  private static final double MIN_CONTRAST = 4.5;

  static boolean preferChinese(Locale... locales) {
    if (locales == null) return false;
    for (Locale locale : locales) {
      if (locale == null) continue;
      String language = locale.getLanguage();
      if ("zh".equalsIgnoreCase(language)) return true;
      if ("en".equalsIgnoreCase(language)) return false;
    }
    return false;
  }

  static boolean preferChinese(List<Locale> locales) {
    if (locales == null) return false;
    for (Locale locale : locales) {
      if (locale == null) continue;
      String language = locale.getLanguage();
      if ("zh".equalsIgnoreCase(language)) return true;
      if ("en".equalsIgnoreCase(language)) return false;
    }
    return false;
  }

  static int resolveScene(int savedScene, boolean hasCustom) {
    if (savedScene < CUSTOM || savedScene > PLAIN) return DUSK;
    if (savedScene == CUSTOM && !hasCustom) return DUSK;
    return savedScene;
  }

  static boolean isStubPicker(String packageName) {
    if (packageName == null || packageName.isEmpty()) return true;
    return packageName.endsWith(".frameworkpackagestubs")
        || "frameworkpackagestubs".equals(packageName);
  }

  static String cacheStamp(long version, long fileLength, long lastModified) {
    return version + ":" + fileLength + ":" + lastModified;
  }

  static boolean swapsAxes(int orientation) {
    return orientation == EXIF_TRANSPOSE
        || orientation == EXIF_ROTATE_90
        || orientation == EXIF_TRANSVERSE
        || orientation == EXIF_ROTATE_270;
  }

  static int rotationDegrees(int orientation) {
    switch (orientation) {
      case EXIF_ROTATE_180:
        return 180;
      case EXIF_TRANSPOSE:
      case EXIF_ROTATE_90:
        return 90;
      case EXIF_TRANSVERSE:
      case EXIF_ROTATE_270:
        return 270;
      default:
        return 0;
    }
  }

  static boolean flipHorizontal(int orientation) {
    return orientation == EXIF_FLIP_HORIZONTAL
        || orientation == EXIF_TRANSPOSE
        || orientation == EXIF_TRANSVERSE;
  }

  static boolean flipVertical(int orientation) {
    return orientation == EXIF_FLIP_VERTICAL;
  }

  static float coverScale(int orientedW, int orientedH, int targetW, int targetH) {
    if (orientedW <= 0 || orientedH <= 0 || targetW <= 0 || targetH <= 0) return 1f;
    return Math.max(targetW / (float) orientedW, targetH / (float) orientedH);
  }

  /**
   * Bounded target decode size for ImageDecoder (already oriented). Preserves aspect ratio, never
   * upscales above source, and caps side and pixel count.
   */
  static int[] decodeSize(
      int orientedW, int orientedH, int targetW, int targetH, int maxSide, long maxPixels) {
    if (orientedW <= 0
        || orientedH <= 0
        || targetW <= 0
        || targetH <= 0
        || maxSide <= 0
        || maxPixels <= 0) {
      return null;
    }
    double cover = Math.max(targetW / (double) orientedW, targetH / (double) orientedH);
    double scale = Math.min(1.0, cover);
    scale = Math.min(scale, maxSide / (double) Math.max(orientedW, orientedH));
    double scaledPixels = (orientedW * scale) * (orientedH * scale);
    if (scaledPixels > maxPixels) {
      scale *= Math.sqrt(maxPixels / scaledPixels);
    }
    int outW = Math.max(1, Math.min(maxSide, (int) Math.floor(orientedW * scale + 0.5)));
    int outH = Math.max(1, Math.min(maxSide, (int) Math.floor(orientedH * scale + 0.5)));
    while ((long) outW * outH > maxPixels && (outW > 1 || outH > 1)) {
      if (outW >= outH && outW > 1) outW--;
      else if (outH > 1) outH--;
    }
    return new int[] {outW, outH};
  }

  /**
   * Power-of-two BitmapFactory inSampleSize that preserves cover resolution when possible while
   * strictly respecting maximum side and pixel limits.
   */
  static int sampleSize(
      int rawW, int rawH, int orientation, int targetW, int targetH, int maxSide, long maxPixels) {
    if (rawW <= 0 || rawH <= 0 || targetW <= 0 || targetH <= 0 || maxSide <= 0 || maxPixels <= 0) {
      return 1;
    }
    boolean swapped = swapsAxes(orientation);
    int orientedW = swapped ? rawH : rawW;
    int orientedH = swapped ? rawW : rawH;
    int sample = 1;
    while ((orientedW / (sample * 2)) >= targetW
        && (orientedH / (sample * 2)) >= targetH
        && sample < (1 << 20)) {
      sample *= 2;
    }
    while (sample < (1 << 20)) {
      long w = ((long) rawW + sample - 1) / sample;
      long h = ((long) rawH + sample - 1) / sample;
      if (w <= maxSide && h <= maxSide && w * h <= maxPixels) break;
      sample *= 2;
    }
    return sample;
  }

  /** Evaluate top-left clock and date contrast on a 1920x1080-mapped sample grid. */
  static int headerStyle(int[] pixels, int sampleW, int sampleH) {
    if (pixels == null || sampleW <= 0 || sampleH <= 0 || pixels.length < sampleW * sampleH) {
      return HEADER_LIGHT;
    }
    double minLight = 21.0;
    double minDark = 21.0;
    boolean sampled = false;
    for (int row = 0; row < sampleH; row++) {
      int y = (2 * row + 1) * 1080 / (2 * sampleH);
      if (y < 48 || y > 212) continue;
      for (int col = 0; col < sampleW; col++) {
        int x = (2 * col + 1) * 1920 / (2 * sampleW);
        if (x < 64 || x > 560) continue;
        int pixel = pixels[row * sampleW + col];
        minLight = Math.min(minLight, FocusPalette.contrast(pixel, LIGHT_MUTED_TEXT));
        minDark = Math.min(minDark, FocusPalette.contrast(pixel, HEADER_DARK_MUTED));
        sampled = true;
      }
    }
    if (!sampled) return HEADER_LIGHT;
    if (minLight >= MIN_CONTRAST) return HEADER_LIGHT;
    if (minDark >= MIN_CONTRAST) return HEADER_DARK;
    return HEADER_SCRIM;
  }

  /** Evaluate bottom hint legend contrast on a 1920x1080-mapped sample grid. */
  static boolean needsFooterScrim(int[] pixels, int sampleW, int sampleH) {
    if (pixels == null || sampleW <= 0 || sampleH <= 0 || pixels.length < sampleW * sampleH) {
      return false;
    }
    for (int row = 0; row < sampleH; row++) {
      int y = (2 * row + 1) * 1080 / (2 * sampleH);
      if (y < 910 || y > 1050) continue;
      for (int col = 0; col < sampleW; col++) {
        int x = (2 * col + 1) * 1920 / (2 * sampleW);
        if (x < 64 || x > 1856) continue;
        int pixel = pixels[row * sampleW + col];
        if (FocusPalette.contrast(pixel, LIGHT_MUTED_TEXT) < MIN_CONTRAST) {
          return true;
        }
      }
    }
    return false;
  }

  private WallpaperPolicy() {}
}
