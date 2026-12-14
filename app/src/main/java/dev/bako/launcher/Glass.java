package dev.bako.launcher;

import android.graphics.*;

/** A small, prefiltered sample of the scene under two fixed materials. No live blur pass. */
final class Glass {
  private final Path shape = new Path();
  private final Matrix mapping = new Matrix();
  private Bitmap texture;
  private BitmapShader frost;
  private final Paint paint =
      new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final LinearGradient shine, tint, edge;

  Glass(float x, float y, float w, float h, float radius, boolean dark) {
    curve(shape, x, y, x + w, y + h, radius);
    // The two lighting stops suggest a curved edge. Neither tracks the clock nor the pointer.
    tint =
        new LinearGradient(
            0,
            y,
            0,
            y + h,
            dark ? 0xBF1B2537 : 0x42F4F8FF,
            dark ? 0xD60E1728 : 0x22273148,
            Shader.TileMode.CLAMP);
    shine =
        new LinearGradient(
            0,
            y,
            0,
            y + h,
            new int[] {0x3BFFFFFF, 0x04FFFFFF, 0x00FFFFFF, 0x15FFFFFF},
            new float[] {0, .12f, .82f, 1},
            Shader.TileMode.CLAMP);
    edge =
        new LinearGradient(
            x,
            y,
            x + .13f * w,
            y + h,
            new int[] {0xBEFFFFFF, 0x44FFFFFF, 0x1EFFFFFF, 0x65FFFFFF},
            new float[] {0, .32f, .73f, 1},
            Shader.TileMode.CLAMP);
  }

  void draw(Canvas c, Bitmap sample, float offset) {
    if (sample != null) {
      if (sample != texture) {
        texture = sample;
        frost = new BitmapShader(texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
      }
      // Keep the sampled wallpaper fixed in screen space while the shelf slides over it.
      mapping.setScale(
          Board.SCREEN_W / (float) sample.getWidth(), Board.SCREEN_H / (float) sample.getHeight());
      mapping.postTranslate(0, -offset);
      frost.setLocalMatrix(mapping);
      paint.setStyle(Paint.Style.FILL);
      paint.setShader(frost);
      c.drawPath(shape, paint);
    }
    paint.setStyle(Paint.Style.FILL);
    paint.setShader(tint);
    c.drawPath(shape, paint);
    paint.setShader(shine);
    c.drawPath(shape, paint);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.8f);
    paint.setShader(edge);
    c.drawPath(shape, paint);
  }

  // Slightly flatter shoulders than a circular corner. Reuse the path for art and rims.
  static void curve(Path p, float l, float t, float r, float b, float radius) {
    float a = Math.min(radius, Math.min((r - l) * .5f, (b - t) * .5f)), k = a * .325f;
    p.rewind();
    p.moveTo(l + a, t);
    p.lineTo(r - a, t);
    p.cubicTo(r - k, t, r, t + k, r, t + a);
    p.lineTo(r, b - a);
    p.cubicTo(r, b - k, r - k, b, r - a, b);
    p.lineTo(l + a, b);
    p.cubicTo(l + k, b, l, b - k, l, b - a);
    p.lineTo(l, t + a);
    p.cubicTo(l, t + k, l + k, t, l + a, t);
    p.close();
  }
}
