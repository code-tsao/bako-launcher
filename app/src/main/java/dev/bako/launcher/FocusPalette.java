package dev.bako.launcher;

/**
 * An immutable pair of focus gradients. Operates only on a small sRGB sample, never on a full-size
 * image. The Oklab transforms use Björn Ottosson's 2021 D65 matrices.
 */
final class FocusPalette {
  static final class Band {
    final int edge, start, end;

    Band(int edge, int start, int end) {
      this.edge = edge;
      this.start = start;
      this.end = end;
    }
  }

  private static final double[] LINEAR = new double[256];
  private static final int BINS = 36;
  private static final double STEP = 2 * Math.PI / BINS;

  static {
    for (int i = 0; i < 256; i++) {
      double x = i / 255.0;
      LINEAR[i] = x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4);
    }
  }

  static final FocusPalette SILVER = new FocusPalette(0, 0, 0, 0);
  final Band onLight, onDark;
  final int accent, chip;
  final double hue, chroma;

  private FocusPalette(double h, double c, double high, double low) {
    hue = h;
    chroma = c;
    // Give quiet photographs a little more colour. Preserve neutrals as neutrals.
    double vivid = c == 0 ? 0 : Math.min(.225, .112 + .64 * c);
    double tint = Math.min(.036, vivid * .22);
    onLight =
        new Band(rgb(.975, tint * .5, h), rgb(.521, vivid, high), rgb(.393, vivid * .92, low));
    onDark = new Band(rgb(.169, tint, h), rgb(.904, vivid * .66, high), rgb(.742, vivid, low));
    accent = rgb(.852, vivid * .73, h);
    chip = rgb(.297, tint * 1.3, h);
  }

  /** Weighted circular mode, rather than averaging unrelated colours into grey. */
  static FocusPalette from(int[] samples) {
    double[] weight = new double[BINS], aSum = new double[BINS], bSum = new double[BINS];
    double[] light = new double[BINS], colour = new double[BINS];
    int[] count = new int[BINS];
    int visible = 0;
    double sum = 0;
    for (int pixel : samples)
      if ((pixel >>> 24) >= 128) {
        sum += luminance(pixel);
        visible++;
      }
    if (visible < 2) return SILVER;
    double backdrop = Math.cbrt(sum / visible);
    for (int pixel : samples) {
      int alpha = pixel >>> 24;
      if (alpha < 128) continue;
      double r = LINEAR[pixel >> 16 & 255], g = LINEAR[pixel >> 8 & 255], b = LINEAR[pixel & 255];
      double l = Math.cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b);
      double m = Math.cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b);
      double s = Math.cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b);
      double y = .2104542553 * l + .7936177850 * m - .0040720468 * s;
      double u = 1.9779984951 * l - 2.4285922050 * m + .4505937099 * s;
      double v = .0259040371 * l + .7827717662 * m - .8086757660 * s;
      double c = Math.sqrt(u * u + v * v);
      if (c < .024 || y < .115 || y > .97) continue;
      double h = Math.atan2(v, u);
      int k = ((int) Math.round(h / STEP) + BINS) % BINS;
      // Limit both the influence of a tiny saturated logo and that of dark shadows.
      double sat = Math.min(1, (c - .02) / .115), d = (y - .68) / .48;
      // A sunset or a small coloured silhouette can stand out from a large,
      // nearly uniform field. Reward tonal separation in either direction.
      double delta = y - backdrop;
      double w =
          sat
              * sat
              * (.12 + .88 * Math.max(0, 1 - d * d))
              * (alpha / 255.)
              * (.10 + 3 * delta * delta);
      count[k]++;
      weight[k] += w;
      aSum[k] += w * u / c;
      bSum[k] += w * v / c;
      light[k] += w * y;
      colour[k] += w * c;
    }
    int peak = -1;
    double best = 0;
    for (int k = 0; k < BINS; k++) {
      double score = 0;
      int support = 0;
      for (int off = -2; off <= 2; off++) {
        int j = (k + off + BINS) % BINS;
        score += (3 - Math.abs(off)) * weight[j];
        support += count[j];
      }
      if (support >= Math.max(2, (visible + 199) / 200) && score > best) {
        peak = k;
        best = score;
      }
    }
    if (peak < 0) return SILVER;
    // The two ends favour the lighter and darker parts of the same hue family.
    // Include neighbours across the red wrap-around without admitting an opposite hue.
    double a = 0, b = 0, c = 0, w = 0, ha = 0, hb = 0, la = 0, lb = 0;
    for (int off = -4; off <= 4; off++) {
      int k = (peak + off + BINS) % BINS;
      if (weight[k] == 0) continue;
      double f = 5 - Math.abs(off), y = light[k] / weight[k];
      double x = f * aSum[k], z = f * bSum[k];
      a += x;
      b += z;
      c += f * colour[k];
      w += f * weight[k];
      ha += x * y * y;
      hb += z * y * y;
      la += x * (1 - y) * (1 - y);
      lb += z * (1 - y) * (1 - y);
    }
    return new FocusPalette(Math.atan2(b, a), c / w, Math.atan2(hb, ha), Math.atan2(lb, la));
  }

  static double luminance(int pixel) {
    return .2126 * LINEAR[pixel >> 16 & 255]
        + .7152 * LINEAR[pixel >> 8 & 255]
        + .0722 * LINEAR[pixel & 255];
  }

  static double contrast(int a, int b) {
    double x = luminance(a) + .05, y = luminance(b) + .05;
    return Math.max(x, y) / Math.min(x, y);
  }

  private static double cube(double x) {
    return x * x * x;
  }

  private static int encode(double x) {
    return (int)
        Math.round(255 * (x <= .0031308 ? 12.92 * x : 1.055 * Math.pow(x, 1 / 2.4) - .055));
  }

  /** Map OKLCH to displayable sRGB by reducing chroma at fixed hue and lightness. */
  private static int rgb(double y, double c, double h) {
    double cos = Math.cos(h), sin = Math.sin(h);
    double lo = 0, hi = c, r = 0, g = 0, b = 0;
    for (int step = 0; step < 12; step++) {
      double t = step == 0 ? hi : (lo + hi) * .5, u = t * cos, v = t * sin;
      double l = cube(y + .3963377774 * u + .2158037573 * v);
      double m = cube(y - .1055613458 * u - .0638541728 * v);
      double s = cube(y - .0894841775 * u - 1.2914855480 * v);
      double red = 4.0767416621 * l - 3.3077115913 * m + .2309699292 * s;
      double green = -1.2684380046 * l + 2.6097574011 * m - .3413193965 * s;
      double blue = -.0041960863 * l - .7034186147 * m + 1.707614701 * s;
      if (red < 0 || red > 1 || green < 0 || green > 1 || blue < 0 || blue > 1) {
        hi = t;
        continue;
      }
      lo = t;
      r = red;
      g = green;
      b = blue;
      if (step == 0) break;
    }
    return 0xff000000 | encode(r) << 16 | encode(g) << 8 | encode(b);
  }
}
