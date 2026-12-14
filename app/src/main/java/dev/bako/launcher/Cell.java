package dev.bako.launcher;

import static dev.bako.launcher.Ink.*;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;

/** Actual focusable Android views, including real click and long-click accessibility actions. */
final class Cell extends View {
  static final int TILE = 0, BUTTON = 1, OPTION = 2, LIBRARY = 3;
  static final int PAD = 30;
  static final int RING = 6;
  static final float ZOOM = 1.094f;
  private static final Bitmap[] shadows = new Bitmap[2];
  static final int[] COLORS = {0xFF244461, 0xFF235158, 0xFF3F466E, 0xFF334761, 0xFF52456A};
  static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.5f);
  final int kind, index, icon;
  final String detail;
  String label;
  Catalog.Entry app;
  final Ink ink = new Ink();
  final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
  final RectF area = new RectF(), shadeArea = new RectF(), iconArea = new RectF();
  final Path clip = new Path(), outline = new Path(), matte = new Path();
  private Bitmap shadow;
  private Shader rim;
  private int captionStyle;
  FocusPalette palette = FocusPalette.SILVER;
  FocusPalette.Band band;
  FocusPalette.Band preview;
  private LinearGradient ring;
  boolean lifted, arranging, pinned, motion, selected, initialized;
  int innerW, innerH;

  Cell(
      Context ctx,
      int k,
      int position,
      int symbol,
      String title,
      String trailing,
      Catalog.Entry data) {
    super(ctx);
    kind = k;
    index = position;
    icon = symbol;
    label = title;
    detail = trailing;
    app = data;
    setFocusable(true);
    setFocusableInTouchMode(true);
    setClickable(true);
    setDefaultFocusHighlightEnabled(false);
    setContentDescription(title + (trailing.isEmpty() ? "" : "  " + trailing));
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
  }

  @Override
  public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
    super.onInitializeAccessibilityNodeInfo(info);
    info.setClassName(Button.class.getName());
    info.setSelected(selected);
  }

  @Override
  public boolean performClick() {
    return super.performClick();
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    // Padding for focus rings and shadows can overlap. It must never intercept a
    // click meant for a neighboring menu item when a pointer remote is in use.
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN
        && !area.contains(event.getX() - PAD, event.getY() - PAD)) return false;
    return super.onTouchEvent(event);
  }

  void highlight(boolean active, boolean immediate) {
    if (initialized && selected == active) return;
    initialized = true;
    selected = active;
    setSelected(active);
    if (kind == TILE) setTranslationZ(active ? 2 : 0);
    invalidate();
    transform(immediate);
  }

  void settle() {
    transform(true);
  }

  static final class Pose {
    float x, y, scale, alpha;

    void capture(Cell cell, float left, float top) {
      x = left + cell.getTranslationX();
      y = top + cell.getTranslationY();
      scale = cell.getScaleX();
      alpha = cell.getAlpha();
    }
  }

  // Cells stay in their slots. Start each transition at the artwork's current screen position,
  // even if the remote reverses direction before the preceding transition has finished.
  void arrange(
      Catalog.Entry entry,
      String title,
      String description,
      boolean active,
      boolean moving,
      Pose from,
      float top,
      boolean now) {
    app = entry;
    label = title;
    setContentDescription(description);
    selected = active;
    setSelected(active);
    arranging = moving;
    lifted = moving && active;
    animate().cancel();
    setTranslationX(from.x - Board.tileX(index));
    setTranslationY(from.y - top);
    setScaleX(from.scale);
    setScaleY(from.scale);
    setAlpha(from.alpha);
    setTranslationZ(active ? 2 : 0);
    invalidate();
    transform(now);
  }

  private static final float HELD_SCALE = 1.135f, REST_SCALE = .948f, REST_ALPHA = .78f;
  private static final float HELD_LIFT = -21;

  void nudge(int direction) {
    if (!lifted || !motion || !isAttachedToWindow()) return;
    float dx = direction == Nav.LEFT ? -10 : direction == Nav.RIGHT ? 10 : 0;
    float dy = direction == Nav.UP ? -8 : direction == Nav.DOWN ? 8 : 0;
    animate().cancel();
    animate()
        .translationX(dx)
        .translationY(HELD_LIFT + dy)
        .setDuration(65)
        .setInterpolator(EASE)
        .withEndAction(() -> transform(false))
        .start();
  }

  @Override
  public void setPressed(boolean pressed) {
    if (pressed == isPressed()) return;
    super.setPressed(pressed);
    invalidate();
    if (kind == TILE && selected && motion && isAttachedToWindow()) {
      // Compress while OK is down without interrupting any remaining travel.
      float scale = targetScale() - (pressed ? .046f : 0f);
      animate()
          .scaleX(scale)
          .scaleY(scale)
          .setDuration(pressed ? 92 : 130)
          .setInterpolator(EASE)
          .start();
    }
  }

  private float targetScale() {
    if (arranging) return lifted ? HELD_SCALE : REST_SCALE;
    if (!selected) return 1f;
    if (kind == TILE) return ZOOM;
    if (kind == LIBRARY) return 1.052f;
    return kind == BUTTON ? 1.035f : 1.02f;
  }

  private void transform(boolean immediate) {
    float scale = targetScale();
    float lift = lifted ? HELD_LIFT : !selected ? 0 : kind == TILE ? -5 : kind == LIBRARY ? -3 : 0;
    float opacity = arranging && !selected ? REST_ALPHA : 1f;
    animate().cancel();
    if (motion && !immediate && isAttachedToWindow())
      animate()
          .scaleX(scale)
          .scaleY(scale)
          .translationX(0)
          .translationY(lift)
          .alpha(opacity)
          .setDuration(arranging ? (lifted ? 174 : 195) : selected ? 158 : 112)
          .setInterpolator(arranging ? Board.SLIDE : EASE)
          .start();
    else {
      setScaleX(scale);
      setScaleY(scale);
      setTranslationX(0);
      setTranslationY(lift);
      setAlpha(opacity);
    }
  }

  void setBounds(int w, int h) {
    innerW = w;
    innerH = h;
    setPivotX(PAD + w * .5f);
    setPivotY(PAD + h * .5f);
    area.set(0, 0, w, h);
    if (kind != TILE && kind != LIBRARY) return;
    int r = kind == TILE ? 40 : 31;
    Glass.curve(clip, 0, 0, w, h, r);
    Glass.curve(outline, -RING, -RING, w + RING, h + RING, r + RING);
    Glass.curve(matte, -12, -12, w + 12, h + 12, r + 12);
    rim = new LinearGradient(0, 0, 0, h, 0x58FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP);
    // Two small software masks, reused across pages. The moving views only composite them.
    int index = kind == TILE ? 0 : 1;
    if (shadows[index] == null) {
      Bitmap mask =
          Bitmap.createBitmap(
              (w + 2 * PAD + 3) / 4, (h + 2 * PAD + 3) / 4, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(mask);
      canvas.scale(mask.getWidth() / (w + 2f * PAD), mask.getHeight() / (h + 2f * PAD));
      canvas.translate(PAD, PAD);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      p.setColor(0xFF040815);
      p.setShadowLayer(19, 0, 9, 0xBC03081A);
      canvas.drawPath(clip, p);
      shadows[index] = mask;
    }
    shadow = shadows[index];
    shadeArea.set(-PAD, -PAD, w + PAD, h + PAD);
  }

  void colors(FocusPalette colors, boolean light) {
    FocusPalette.Band next = light ? colors.onLight : colors.onDark;
    if (band == next) return;
    palette = colors;
    band = next;
    if (kind == TILE || kind == LIBRARY)
      ring = new LinearGradient(0, 0, innerW, innerH, band.start, band.end, Shader.TileMode.CLAMP);
    invalidate();
  }

  void caption(int style) {
    if (captionStyle != style) {
      captionStyle = style;
      invalidate();
    }
  }

  void sample(FocusPalette.Band colors) {
    if (preview == colors) return;
    preview = colors;
    ring = new LinearGradient(0, 0, 62, 32, colors.start, colors.end, Shader.TileMode.CLAMP);
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c) {
    int w = innerW, h = innerH;
    c.save();
    c.translate(PAD, PAD);
    if (kind == TILE || kind == LIBRARY) {
      imagePaint.setAlpha(selected ? 230 : 108);
      c.drawBitmap(shadow, null, shadeArea, imagePaint);
      imagePaint.setAlpha(255);
      if (selected) {
        // Both edges remain continuous, even across a white or black banner.
        ink.fill(band.edge);
        c.drawPath(matte, ink.pen);
        ink.stroke(WHITE, 6);
        ink.pen.setShader(ring);
        c.drawPath(outline, ink.pen);
        ink.pen.setShader(null);
      }
      c.save();
      c.clipPath(clip);
      if (app == null) {
        c.drawColor(selected ? 0xFF23405A : 0xF01E3047);
        ink.glyph(c, PLUS, w * .5f, h * .40f, 47, selected ? palette.accent : SECOND);
        ink.mid(c, label, w * .5f, h * .71f, 27, WHITE, MEDIUM, Paint.Align.CENTER, w - 28);
      } else if (app.art != null && app.banner) {
        c.drawBitmap(app.art, null, area, imagePaint);
      } else {
        int color = COLORS[Math.floorMod(app.pkg.hashCode(), COLORS.length)];
        c.drawColor(color);
        boolean caption = kind == TILE;
        int sz = (int) (h * (caption ? .49 : .65)),
            x = (w - sz) / 2,
            y = (int) (h * (caption ? .39 : .5) - sz * .5f);
        iconArea.set(x, y, x + sz, y + sz);
        if (app.art != null) c.drawBitmap(app.art, null, iconArea, imagePaint);
        else
          ink.mid(
              c,
              label.substring(0, Math.min(label.length(), label.offsetByCodePoints(0, 1))),
              w / 2f,
              y + sz / 2f,
              52,
              WHITE,
              MEDIUM,
              Paint.Align.CENTER,
              sz);
        if (caption)
          ink.mid(c, label, w / 2f, h * .81f, 28, WHITE, MEDIUM, Paint.Align.CENTER, w - 36);
      }
      if (pinned && kind == LIBRARY) {
        ink.rect(c, w - 48, 8, 40, 40, 20, 0xDF091222);
        ink.glyph(c, STAR, w - 28, 28, 25, palette.accent);
      }
      if (isPressed()) c.drawColor(0x36000000);
      ink.stroke(WHITE, 2.8f);
      ink.pen.setShader(rim);
      c.drawPath(clip, ink.pen);
      ink.pen.setShader(null);
      c.restore();
      if (kind == LIBRARY)
        ink.mid(
            c,
            label,
            w / 2f,
            h + (selected ? 36 : 28),
            25,
            selected ? WHITE : SECOND,
            selected ? MEDIUM : NORMAL,
            Paint.Align.CENTER,
            w + 8);
      else if (lifted) {
        // Keep the destination number on the tile while it crosses another row.
        float mid = w / 2f;
        int fg = palette.onDark.edge;
        ink.rect(c, mid - 47, -29, 94, 46, 23, band.edge);
        ink.rect(c, mid - 44, -26, 88, 40, 20, palette.accent);
        ink.glyph(c, isPressed() ? CHECK : MOVE, mid - 18, -6, 28, fg);
        ink.mid(
            c,
            String.valueOf((index + 1) % 10),
            mid + 19,
            -6,
            25,
            fg,
            MEDIUM,
            Paint.Align.CENTER,
            24);
      } else if (selected) {
        float textWidth = Math.min(w - 48, ink.width(label, 27, MEDIUM));
        float x = (w - textWidth - 46) * .5f, y = h + (Nav.bottom(index) ? 49 : 64);
        boolean light = captionStyle == 1;
        if (captionStyle == 2) ink.rect(c, x - 11, y - 22, textWidth + 70, 45, 22, 0xE7132035);
        ink.rect(c, x, y - 16, 33, 33, 10, palette.chip);
        ink.mid(
            c,
            String.valueOf((index + 1) % 10),
            x + 16.5f,
            y,
            23,
            palette.accent,
            MEDIUM,
            Paint.Align.CENTER,
            33);
        if (!light) ink.pen.setShadowLayer(6, 0, 2, 0xF0040914);
        ink.mid(c, label, x + 46, y, 27, light ? DARK : WHITE, MEDIUM, Paint.Align.LEFT, w - 48);
        ink.pen.clearShadowLayer();
      }
    } else if (kind == BUTTON) {
      int fg = selected ? DARK : WHITE;
      if (selected)
        ink.rect(c, 0, 0, w, h, h * .5f, isPressed() ? palette.accent : palette.onLight.edge);
      float tw = ink.width(label, 28, MEDIUM);
      float x = (w - tw - 46) / 2;
      ink.glyph(c, icon, x + 16, h * .5f, 32, fg);
      ink.mid(c, label, x + 46, h * .5f, 28, fg, MEDIUM, Paint.Align.LEFT, w - 56);
    } else {
      int fg = selected ? DARK : WHITE;
      if (selected)
        ink.rect(c, 0, 0, w, h, 28, isPressed() ? palette.accent : palette.onLight.edge);
      float trailing = detail.isEmpty() ? 0 : ink.width(detail, 27, NORMAL);
      float max = w - 96 - (detail.isEmpty() ? 0 : trailing + 34);
      if (preview != null) {
        max -= 82;
        c.save();
        c.translate(w - 63 - trailing - 82, h * .5f - 16);
        ink.rect(c, -3, -3, 68, 38, 12, preview.edge);
        ink.stroke(WHITE, 6);
        ink.pen.setShader(ring);
        c.drawRoundRect(3, 3, 59, 29, 7, 7, ink.pen);
        ink.pen.setShader(null);
        c.restore();
      }
      ink.mid(c, label, 29, h * .5f, 31, fg, MEDIUM, Paint.Align.LEFT, max);
      if (!detail.isEmpty())
        ink.mid(
            c,
            detail,
            w - 63,
            h * .5f,
            27,
            selected ? palette.chip : SECOND,
            NORMAL,
            Paint.Align.RIGHT,
            w * .47f);
      ink.glyph(c, icon, w - 31, h * .5f, 28, selected ? DARK : SECOND);
    }
    c.restore();
  }
}
