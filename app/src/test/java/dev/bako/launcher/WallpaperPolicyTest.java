package dev.bako.launcher;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import org.junit.Test;

public final class WallpaperPolicyTest {
  private static final int SAMPLE_W = 96;
  private static final int SAMPLE_H = 54;

  @Test
  public void freshInstallLocaleDefaults() {
    assertTrue(WallpaperPolicy.preferChinese(Locale.SIMPLIFIED_CHINESE));
    assertTrue(WallpaperPolicy.preferChinese(Locale.TRADITIONAL_CHINESE));
    assertTrue(WallpaperPolicy.preferChinese(Locale.forLanguageTag("zh-Hans-CN")));
    assertFalse(WallpaperPolicy.preferChinese(Locale.US));
    assertFalse(WallpaperPolicy.preferChinese(Locale.UK));
    assertFalse(WallpaperPolicy.preferChinese(Locale.JAPAN));
    assertFalse(WallpaperPolicy.preferChinese((Locale[]) null));
    assertFalse(WallpaperPolicy.preferChinese(Collections.emptyList()));

    assertFalse(WallpaperPolicy.preferChinese(Arrays.asList(Locale.US, Locale.SIMPLIFIED_CHINESE)));
    assertTrue(WallpaperPolicy.preferChinese(Arrays.asList(Locale.SIMPLIFIED_CHINESE, Locale.US)));
    assertTrue(
        WallpaperPolicy.preferChinese(Arrays.asList(Locale.JAPAN, Locale.TRADITIONAL_CHINESE)));
    assertFalse(
        WallpaperPolicy.preferChinese(Arrays.asList(Locale.FRANCE, Locale.UK, Locale.CHINA)));
  }

  @Test
  public void sceneResolutionAndUpgradeFallback() {
    assertEquals(WallpaperPolicy.DUSK, WallpaperPolicy.resolveScene(WallpaperPolicy.CUSTOM, false));
    assertEquals(
        WallpaperPolicy.CUSTOM, WallpaperPolicy.resolveScene(WallpaperPolicy.CUSTOM, true));
    assertEquals(WallpaperPolicy.DUSK, WallpaperPolicy.resolveScene(WallpaperPolicy.DUSK, false));
    assertEquals(WallpaperPolicy.NIGHT, WallpaperPolicy.resolveScene(WallpaperPolicy.NIGHT, false));
    assertEquals(WallpaperPolicy.PLAIN, WallpaperPolicy.resolveScene(WallpaperPolicy.PLAIN, false));
    assertEquals(WallpaperPolicy.DUSK, WallpaperPolicy.resolveScene(-1, true));
    assertEquals(WallpaperPolicy.DUSK, WallpaperPolicy.resolveScene(99, true));
  }

  @Test
  public void tvStubPickerDetection() {
    assertTrue(WallpaperPolicy.isStubPicker(null));
    assertTrue(WallpaperPolicy.isStubPicker(""));
    assertTrue(WallpaperPolicy.isStubPicker("com.android.tv.frameworkpackagestubs"));
    assertTrue(WallpaperPolicy.isStubPicker("com.google.android.tv.frameworkpackagestubs"));
    assertFalse(WallpaperPolicy.isStubPicker("com.android.documentsui"));
    assertFalse(WallpaperPolicy.isStubPicker("com.google.android.documentsui"));
    assertFalse(WallpaperPolicy.isStubPicker("android"));
  }

  @Test
  public void sameSlotReplacementInvalidatesCacheStamp() {
    String first = WallpaperPolicy.cacheStamp(1L, 320_000L, 1_700_000_000L);
    String same = WallpaperPolicy.cacheStamp(1L, 320_000L, 1_700_000_000L);
    String replacedSameMetadata = WallpaperPolicy.cacheStamp(2L, 320_000L, 1_700_000_000L);
    String changedSize = WallpaperPolicy.cacheStamp(1L, 320_001L, 1_700_000_000L);
    String changedTime = WallpaperPolicy.cacheStamp(1L, 320_000L, 1_700_000_001L);

    assertEquals(first, same);
    assertNotEquals(first, replacedSameMetadata);
    assertNotEquals(first, changedSize);
    assertNotEquals(first, changedTime);
  }

  @Test
  public void boundedDecodeSizePreservesAspectAndCapsMemory() {
    assertArrayEquals(
        new int[] {1920, 1080},
        WallpaperPolicy.decodeSize(3840, 2160, 1920, 1080, 3840, 6_000_000L));
    assertArrayEquals(
        new int[] {1920, 1440},
        WallpaperPolicy.decodeSize(4000, 3000, 1920, 1080, 3840, 6_000_000L));
    assertArrayEquals(
        new int[] {1920, 2560},
        WallpaperPolicy.decodeSize(3000, 4000, 1920, 1080, 3840, 6_000_000L));
    // Never upscales small sources during decode.
    assertArrayEquals(
        new int[] {800, 600}, WallpaperPolicy.decodeSize(800, 600, 1920, 1080, 3840, 6_000_000L));

    int[][] extremes = {
      {16000, 1000},
      {1000, 16000},
      {20000, 20000},
      {50000, 500}
    };
    for (int[] dim : extremes) {
      int[] out =
          WallpaperPolicy.decodeSize(
              dim[0],
              dim[1],
              1920,
              1080,
              WallpaperPolicy.MAX_DECODE_SIDE,
              WallpaperPolicy.MAX_DECODE_PIXELS);
      assertTrue(out[0] >= 1 && out[0] <= WallpaperPolicy.MAX_DECODE_SIDE);
      assertTrue(out[1] >= 1 && out[1] <= WallpaperPolicy.MAX_DECODE_SIDE);
      assertTrue((long) out[0] * out[1] <= WallpaperPolicy.MAX_DECODE_PIXELS);
    }

    assertNull(WallpaperPolicy.decodeSize(0, 1080, 1920, 1080, 3840, 6_000_000L));
    assertNull(WallpaperPolicy.decodeSize(1920, -1, 1920, 1080, 3840, 6_000_000L));
  }

  @Test
  public void sampleSizeRespectsPowerOfTwoOrientationAndBounds() {
    assertEquals(
        2,
        WallpaperPolicy.sampleSize(
            3840, 2160, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        2,
        WallpaperPolicy.sampleSize(
            4000, 3000, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        2,
        WallpaperPolicy.sampleSize(
            4000, 3000, WallpaperPolicy.EXIF_ROTATE_90, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        1,
        WallpaperPolicy.sampleSize(
            800, 600, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        8,
        WallpaperPolicy.sampleSize(
            1000, 16000, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        16,
        WallpaperPolicy.sampleSize(
            20000, 20000, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));
    assertEquals(
        1,
        WallpaperPolicy.sampleSize(
            0, 0, WallpaperPolicy.EXIF_NORMAL, 1920, 1080, 3840, 6_000_000L));

    int[][] cases = {{4000, 3000}, {3000, 4000}, {12000, 8000}, {800, 14000}, {24000, 24000}};
    for (int[] dim : cases) {
      for (int orientation = WallpaperPolicy.EXIF_NORMAL;
          orientation <= WallpaperPolicy.EXIF_ROTATE_270;
          orientation++) {
        int s =
            WallpaperPolicy.sampleSize(
                dim[0],
                dim[1],
                orientation,
                1920,
                1080,
                WallpaperPolicy.MAX_DECODE_SIDE,
                WallpaperPolicy.MAX_DECODE_PIXELS);
        assertTrue(s >= 1 && (s & (s - 1)) == 0);
        long w = ((long) dim[0] + s - 1) / s;
        long h = ((long) dim[1] + s - 1) / s;
        assertTrue(w <= WallpaperPolicy.MAX_DECODE_SIDE);
        assertTrue(h <= WallpaperPolicy.MAX_DECODE_SIDE);
        assertTrue(w * h <= WallpaperPolicy.MAX_DECODE_PIXELS);
      }
    }
  }

  @Test
  public void exifOrientationAndCenterCropBakorViewport() {
    int[][] sources = {{4000, 3000}, {3000, 4000}, {1920, 1080}, {2560, 900}, {600, 600}};
    for (int[] src : sources) {
      int srcW = src[0], srcH = src[1];
      for (int orientation = WallpaperPolicy.EXIF_NORMAL;
          orientation <= WallpaperPolicy.EXIF_ROTATE_270;
          orientation++) {
        boolean swapped = WallpaperPolicy.swapsAxes(orientation);
        int orientedW = swapped ? srcH : srcW;
        int orientedH = swapped ? srcW : srcH;
        float scale = WallpaperPolicy.coverScale(orientedW, orientedH, 1920, 1080);

        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double[][] corners = {{0, 0}, {srcW, 0}, {0, srcH}, {srcW, srcH}};
        for (double[] corner : corners) {
          double[] p = transformPoint(corner[0], corner[1], srcW, srcH, orientation, scale);
          minX = Math.min(minX, p[0]);
          maxX = Math.max(maxX, p[0]);
          minY = Math.min(minY, p[1]);
          maxY = Math.max(maxY, p[1]);
        }
        assertTrue(minX <= 0.01 && maxX >= 1919.99);
        assertTrue(minY <= 0.01 && maxY >= 1079.99);
        assertEquals(1920.0, minX + maxX, 0.05);
        assertEquals(1080.0, minY + maxY, 0.05);
        boolean flushX = Math.abs((maxX - minX) - 1920.0) < 0.05;
        boolean flushY = Math.abs((maxY - minY) - 1080.0) < 0.05;
        assertTrue(flushX || flushY);
      }
    }

    // Verify EXIF corner mapping for a non-square 100x200 raw image.
    // Origin (0,0) and top-right (w,0) distinguish all eight EXIF orientations.
    int w = 100, h = 200;
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_NORMAL, -1, -1);
    assertCornerSign(w, 0, w, h, WallpaperPolicy.EXIF_NORMAL, +1, -1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_FLIP_HORIZONTAL, +1, -1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_ROTATE_180, +1, +1);
    assertCornerSign(w, 0, w, h, WallpaperPolicy.EXIF_ROTATE_180, -1, +1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_FLIP_VERTICAL, -1, +1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_TRANSPOSE, -1, -1);
    assertCornerSign(w, 0, w, h, WallpaperPolicy.EXIF_TRANSPOSE, -1, +1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_ROTATE_90, +1, -1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_TRANSVERSE, +1, +1);
    assertCornerSign(w, 0, w, h, WallpaperPolicy.EXIF_TRANSVERSE, +1, -1);
    assertCornerSign(0, 0, w, h, WallpaperPolicy.EXIF_ROTATE_270, -1, +1);
  }

  @Test
  public void contrastRulesChooseReadableHeaderAndFooterScrim() {
    int[] dark = solid(0xFF0E1624);
    assertEquals(
        WallpaperPolicy.HEADER_LIGHT, WallpaperPolicy.headerStyle(dark, SAMPLE_W, SAMPLE_H));
    assertFalse(WallpaperPolicy.needsFooterScrim(dark, SAMPLE_W, SAMPLE_H));

    int[] bright = solid(0xFFE6EEF6);
    assertEquals(
        WallpaperPolicy.HEADER_DARK, WallpaperPolicy.headerStyle(bright, SAMPLE_W, SAMPLE_H));
    assertTrue(WallpaperPolicy.needsFooterScrim(bright, SAMPLE_W, SAMPLE_H));

    int[] midtone = solid(0xFF7B8794);
    assertEquals(
        WallpaperPolicy.HEADER_SCRIM, WallpaperPolicy.headerStyle(midtone, SAMPLE_W, SAMPLE_H));
    assertTrue(WallpaperPolicy.needsFooterScrim(midtone, SAMPLE_W, SAMPLE_H));

    // Mixed top-left (high contrast busy area) requires a scrim.
    int[] busy = solid(0xFF101826);
    for (int row = 0; row < SAMPLE_H / 2; row++) {
      for (int col = 0; col < SAMPLE_W / 2; col++) {
        if ((row + col) % 2 == 0) busy[row * SAMPLE_W + col] = 0xFFFFFFFF;
      }
    }
    assertEquals(
        WallpaperPolicy.HEADER_SCRIM, WallpaperPolicy.headerStyle(busy, SAMPLE_W, SAMPLE_H));
    assertFalse(WallpaperPolicy.needsFooterScrim(busy, SAMPLE_W, SAMPLE_H));

    // Bright sky above dark lower landscape: dark header text, no footer scrim needed.
    int[] brightTopDarkBottom = new int[SAMPLE_W * SAMPLE_H];
    for (int row = 0; row < SAMPLE_H; row++) {
      int color = row < SAMPLE_H / 2 ? 0xFFE6EEF6 : 0xFF0F1828;
      Arrays.fill(brightTopDarkBottom, row * SAMPLE_W, (row + 1) * SAMPLE_W, color);
    }
    assertEquals(
        WallpaperPolicy.HEADER_DARK,
        WallpaperPolicy.headerStyle(brightTopDarkBottom, SAMPLE_W, SAMPLE_H));
    assertFalse(WallpaperPolicy.needsFooterScrim(brightTopDarkBottom, SAMPLE_W, SAMPLE_H));

    // Safe defaults for null or undersized buffers.
    assertEquals(
        WallpaperPolicy.HEADER_LIGHT, WallpaperPolicy.headerStyle(null, SAMPLE_W, SAMPLE_H));
    assertFalse(WallpaperPolicy.needsFooterScrim(new int[10], SAMPLE_W, SAMPLE_H));
  }

  private static int[] solid(int argb) {
    int[] pixels = new int[SAMPLE_W * SAMPLE_H];
    Arrays.fill(pixels, argb);
    return pixels;
  }

  private static void assertCornerSign(
      double x, double y, int srcW, int srcH, int orientation, int signX, int signY) {
    double[] p = transformPoint(x, y, srcW, srcH, orientation, 1f);
    double dx = p[0] - 960.0;
    double dy = p[1] - 540.0;
    assertTrue(signX < 0 ? dx < 0 : dx > 0);
    assertTrue(signY < 0 ? dy < 0 : dy > 0);
  }

  private static double[] transformPoint(
      double x, double y, int srcW, int srcH, int orientation, float scale) {
    double px = x - srcW * 0.5;
    double py = y - srcH * 0.5;
    int deg = WallpaperPolicy.rotationDegrees(orientation);
    if (deg == 90) {
      double nx = -py;
      py = px;
      px = nx;
    } else if (deg == 180) {
      px = -px;
      py = -py;
    } else if (deg == 270) {
      double nx = py;
      py = -px;
      px = nx;
    }
    if (WallpaperPolicy.flipHorizontal(orientation)) px = -px;
    if (WallpaperPolicy.flipVertical(orientation)) py = -py;
    px = px * scale + 960.0;
    py = py * scale + 540.0;
    return new double[] {px, py};
  }
}
