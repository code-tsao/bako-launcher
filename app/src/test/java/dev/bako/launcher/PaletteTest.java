package dev.bako.launcher;

import java.util.*;

/** JVM checks, independent of Android. Source images are read only. */
public final class PaletteTest {
  static double low = 21, lowText = 21;
  static int tested = 0;
  // Machado, Oliveira & Fernandes (2009), severity 100, linear sRGB.
  static final double[][][] DICHROMACY = {
    {{.152286, 1.052583, -.204868}, {.114503, .786281, .099216}, {-.003882, -.048116, 1.051998}},
    {{.367322, .860646, -.227968}, {.280085, .672501, .047413}, {-.011820, .042940, .968881}},
    {{1.255528, -.076749, -.178779}, {-.078411, .930809, .147602}, {.004733, .691367, .303900}}
  };
  static final double[] lowest = {21, 21, 21};
  static final double[] linear = new double[256];

  static {
    for (int c = 0; c < 256; c++) {
      double x = c / 255.;
      linear[c] = x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4);
    }
  }

  static double channel(double[] m, double r, double g, double b) {
    return Math.max(0, Math.min(1, m[0] * r + m[1] * g + m[2] * b));
  }

  static double simulated(int pixel, double[][] m) {
    double r = linear[pixel >> 16 & 255], g = linear[pixel >> 8 & 255], b = linear[pixel & 255];
    return .2126 * channel(m[0], r, g, b)
        + .7152 * channel(m[1], r, g, b)
        + .0722 * channel(m[2], r, g, b);
  }

  static void require(boolean condition, String failure) {
    if (!condition) throw new AssertionError(failure);
  }

  static int mix(int a, int b, int part) {
    int out = 0xff000000;
    for (int s = 0; s < 24; s += 8)
      out |= (((a >> s & 255) * (100 - part) + (b >> s & 255) * part + 50) / 100) << s;
    return out;
  }

  static String hex(int c) {
    return String.format(Locale.US, "#%06X", c & 0xffffff);
  }

  static double degrees(FocusPalette p) {
    return (Math.toDegrees(p.hue) + 360) % 360;
  }

  static void check(FocusPalette p) {
    tested++;
    double text = FocusPalette.contrast(p.accent, p.chip);
    lowText = Math.min(lowText, text);
    require(text >= 4.5, "Number/key cap contrast");
    require(FocusPalette.contrast(p.onLight.edge, p.chip) >= 4.5, "Preference text");
    require(FocusPalette.contrast(p.accent, 0xff23405a) >= 4.5, "Add gesture");
    require(FocusPalette.contrast(p.accent, 0xff1a2638) >= 4.5, "Library labels");
    for (FocusPalette.Band b : new FocusPalette.Band[] {p.onLight, p.onDark}) {
      require((b.start & b.end & b.edge) >>> 24 == 255, "Opacity");
      for (int i = 0; i <= 100; i++) {
        int stroke = mix(b.start, b.end, i);
        double ratio = FocusPalette.contrast(b.edge, stroke);
        low = Math.min(low, ratio);
        if (ratio < 4.5)
          throw new AssertionError(
              hex(b.start) + "→" + hex(b.end) + " vs " + hex(b.edge) + " " + ratio);
        for (int k = 0; k < DICHROMACY.length; k++) {
          double x = .05 + simulated(b.edge, DICHROMACY[k]),
              y = .05 + simulated(stroke, DICHROMACY[k]);
          double q = Math.max(x, y) / Math.min(x, y);
          lowest[k] = Math.min(lowest[k], q);
          require(q >= 3, "Simulated edge contrast");
        }
      }
    }
  }

  static FocusPalette tiles(int... pixels) {
    return FocusPalette.from(pixels);
  }

  static FocusPalette solid(int rgb) {
    int c = 0xff000000 | rgb;
    return tiles(c, c, c, c);
  }

  @org.junit.Test
  public void palettesMeetContrastTargets() {
    require(
        Math.abs(FocusPalette.contrast(0xff000000, 0xffffffff) - 21) < 1e-10,
        "Black/white reference");
    require(
        tiles() == FocusPalette.SILVER
            && solid(0) == FocusPalette.SILVER
            && solid(0xffffff) == FocusPalette.SILVER
            && solid(0xc0c0c0) == FocusPalette.SILVER,
        "Neutrals");
    require(
        tiles(0x00ff0000, 0x00ff0000, 0x7f00ff00, 0x550000ff) == FocusPalette.SILVER,
        "Transparency");
    require(
        Math.abs(degrees(solid(0xff0000)) - 29.234) < .01
            && Math.abs(degrees(solid(0x0000ff)) - 264.052) < .01,
        "sRGB hue references");
    int[] field = new int[5000];
    Arrays.fill(field, 0xffd8d8d8);
    field[11] = 0xffff0000;
    require(tiles(field) == FocusPalette.SILVER, "Spurious outlier");
    Arrays.fill(field, 0, 100, 0xff0088dd);
    field[57] = 0xffff6600;
    FocusPalette blue = tiles(field);
    require(degrees(blue) > 227 && degrees(blue) < 268, "Blue detail in neutral field");
    require(
        blue.onLight.start == tiles(field).onLight.start
            && blue.onDark.end == tiles(field).onDark.end,
        "Determinism");
    FocusPalette wrap = tiles(0xffd3448d, 0xffd3448d, 0xffd34475, 0xffd34475);
    require(degrees(wrap) < 10 || degrees(wrap) > 350, "Circular average at zero");
    System.out.println(
        "PASS neutral, transparent, sRGB references, outlier, faint detail, determinism and"
            + " circular hue.");
    for (int r = 0; r < 256; r += 17)
      for (int g = 0; g < 256; g += 17)
        for (int b = 0; b < 256; b += 17) check(solid(r << 16 | g << 8 | b));
    Random gen = new Random(631012);
    for (int i = 0; i < 1000; i++) {
      int[] colors = new int[128];
      for (int j = 0; j < colors.length; j++) colors[j] = gen.nextInt();
      check(tiles(colors));
    }
  }
}
