package dev.bako.launcher;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;

/** Small original vector glyphs and consistent typography, in 1920 x 1080 design coordinates. */
final class Ink {
  static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL),
      MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL),
      LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
  static final int WHITE = 0xFFF9FBFF, SECOND = 0xFFCED9E9, MUTED = 0xFF9DACBE, DARK = 0xFF0D1728;
  static final int GRID = 1,
      PORT = 2,
      GEAR = 3,
      PLUS = 4,
      CHECK = 5,
      RIGHT = 6,
      LEFT = 7,
      STAR = 8,
      MOVE = 9,
      TV = 10,
      BACK = 11,
      UP = 13,
      DOWN = 14,
      PENCIL = 15,
      EXIT = 16,
      DOT = 17;
  final TextPaint pen =
      new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.FILTER_BITMAP_FLAG);
  final RectF r = new RectF();
  final Path path = new Path();

  void fill(int color) {
    pen.setShader(null);
    pen.setColor(color);
    pen.setStyle(Paint.Style.FILL);
  }

  void stroke(int color, float width) {
    pen.setShader(null);
    pen.setColor(color);
    pen.setStyle(Paint.Style.STROKE);
    pen.setStrokeWidth(width);
    pen.setStrokeCap(Paint.Cap.ROUND);
    pen.setStrokeJoin(Paint.Join.ROUND);
  }

  void rect(Canvas c, float x, float y, float w, float h, float rad, int color) {
    fill(color);
    c.drawRoundRect(x, y, x + w, y + h, rad, rad, pen);
  }

  void line(Canvas c, float x, float y, float x1, float y1, float w, int col) {
    stroke(col, w);
    c.drawLine(x, y, x1, y1, pen);
  }

  void font(Typeface face, float px, int color, Paint.Align align) {
    fill(color);
    pen.setTypeface(face);
    pen.setTextSize(px);
    pen.setTextAlign(align);
  }

  float width(String txt, float sz, Typeface face) {
    font(face, sz, WHITE, Paint.Align.LEFT);
    return pen.measureText(txt);
  }

  void text(Canvas c, String txt, float x, float baseline, float sz, int color, Typeface face) {
    font(face, sz, color, Paint.Align.LEFT);
    c.drawText(txt, x, baseline, pen);
  }

  void mid(
      Canvas c,
      String txt,
      float x,
      float y,
      float sz,
      int color,
      Typeface face,
      Paint.Align align,
      float max) {
    font(face, sz, color, align);
    if (max > 0 && pen.measureText(txt) > max)
      txt = TextUtils.ellipsize(txt, pen, max, TextUtils.TruncateAt.END).toString();
    c.drawText(txt, x, y - (pen.descent() + pen.ascent()) * .5f, pen);
  }

  void glyph(Canvas c, int kind, float cx, float cy, float size, int color) {
    c.save();
    c.translate(cx, cy);
    c.scale(size / 32f, size / 32f);
    stroke(color, 2.45f);
    path.reset();
    switch (kind) {
      case GRID:
        for (int i = 0; i < 4; i++) {
          float x = (i % 2) * 15 - 12.5f, y = (i / 2) * 15 - 12.5f;
          c.drawRoundRect(x, y, x + 10, y + 10, 2.6f, 2.6f, pen);
        }
        break;
      case GEAR:
        for (int i = 0; i < 48; i++) {
          double a = (i - .5) * Math.PI / 24.;
          double rr = i % 6 < 2 ? 14.1 : i % 6 < 3 || i % 6 == 5 ? 11 : 10.8;
          float x = (float) (rr * Math.cos(a)), y = (float) (rr * Math.sin(a));
          if (i == 0) path.moveTo(x, y);
          else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, pen);
        c.drawCircle(0, 0, 4.6f, pen);
        break;
      case PORT:
        path.moveTo(-8, -7);
        path.lineTo(-8, -10);
        path.quadTo(-8, -12, -5, -12);
        path.lineTo(10, -12);
        path.quadTo(13, -12, 13, -9);
        path.lineTo(13, 9);
        path.quadTo(13, 12, 10, 12);
        path.lineTo(-5, 12);
        path.quadTo(-8, 12, -8, 9);
        path.lineTo(-8, 7);
        c.drawPath(path, pen);
        c.drawLine(-14, 0, 5, 0, pen);
        c.drawLine(-1, -6, 5, 0, pen);
        c.drawLine(-1, 6, 5, 0, pen);
        break;
      case CHECK:
        path.moveTo(-10, 0);
        path.lineTo(-3, 7);
        path.lineTo(11, -8);
        c.drawPath(path, pen);
        break;
      case PLUS:
        c.drawLine(-10, 0, 10, 0, pen);
        c.drawLine(0, -10, 0, 10, pen);
        break;
      case MOVE:
        for (int j = 0; j < 4; j++) {
          c.drawLine(0, 0, 0, -13, pen);
          c.drawLine(0, -13, -5, -8, pen);
          c.drawLine(0, -13, 5, -8, pen);
          c.rotate(90);
        }
        break;
      case BACK:
        path.moveTo(-12, -4);
        path.lineTo(4, -4);
        path.cubicTo(15, -4, 15, 11, 4, 11);
        path.lineTo(-3, 11);
        path.moveTo(-6, -11);
        path.lineTo(-13, -4);
        path.lineTo(-6, 3);
        c.drawPath(path, pen);
        break;
      case TV:
        c.drawRoundRect(-14, -11, 14, 8, 3, 3, pen);
        c.drawLine(-6, 13, 6, 13, pen);
        break;
      case RIGHT:
      case LEFT:
      case UP:
      case DOWN:
        c.rotate(kind == LEFT ? 180 : kind == UP ? 270 : kind == DOWN ? 90 : 0);
        path.moveTo(-4, -9);
        path.lineTo(5, 0);
        path.lineTo(-4, 9);
        c.drawPath(path, pen);
        break;
      case STAR:
        fill(color);
        for (int i = 0; i < 10; i++) {
          double a = i * Math.PI / 5;
          float z = i % 2 == 0 ? 14 : 7.4f;
          if (i == 0) path.moveTo(0, -14);
          else path.lineTo((float) (z * Math.sin(a)), (float) (-z * Math.cos(a)));
        }
        path.close();
        c.drawPath(path, pen);
        break;
      case PENCIL:
        path.moveTo(-11, 5);
        path.lineTo(6, -12);
        path.lineTo(12, -6);
        path.lineTo(-5, 11);
        path.lineTo(-12, 12);
        path.close();
        c.drawPath(path, pen);
        c.drawLine(3, -9, 9, -3, pen);
        break;
      case EXIT:
        path.moveTo(-10, -2);
        path.lineTo(-10, 10);
        path.lineTo(3, 10);
        path.moveTo(-4, 4);
        path.lineTo(10, -10);
        path.lineTo(0, -10);
        path.moveTo(10, -10);
        path.lineTo(10, 0);
        c.drawPath(path, pen);
        break;
      case DOT:
        fill(color);
        c.drawCircle(0, 0, 4, pen);
        break;
    }
    c.restore();
  }
}
