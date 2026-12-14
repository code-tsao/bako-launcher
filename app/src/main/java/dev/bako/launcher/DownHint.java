package dev.bako.launcher;

import static dev.bako.launcher.Ink.*;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import android.view.animation.PathInterpolator;

/** A single directional cue. It never takes focus or starts another animation while idle. */
final class DownHint extends View {
  static final int WIDTH = 86, HEIGHT = 86;
  static final PathInterpolator EASE = new PathInterpolator(.20f, .76f, .23f, 1f);
  static final PathInterpolator DIM = new PathInterpolator(.32f, .10f, .20f, 1f);
  private final Ink ink = new Ink();
  private FocusPalette palette = FocusPalette.SILVER;
  private ValueAnimator arrow;
  private float fraction = 1;
  private boolean visible, zh = true;

  DownHint(Context context) {
    super(context);
    setFocusable(false);
    setClickable(false);
    setVisibility(INVISIBLE);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
  }

  boolean shown() {
    return visible;
  }

  void colors(FocusPalette p) {
    if (palette != p) {
      palette = p;
      invalidate();
    }
  }

  private void stop() {
    animate().cancel();
    if (arrow != null) {
      arrow.cancel();
      arrow = null;
    }
    fraction = 1;
  }

  void settle() {
    stop();
    setVisibility(visible ? VISIBLE : INVISIBLE);
    setTranslationY(0);
    setAlpha(1);
    invalidate();
  }

  void update(boolean show, boolean chinese, boolean animate, boolean sliding) {
    if (visible == show && zh == chinese) return;
    zh = chinese;
    visible = show;
    stop();
    setContentDescription(show ? (zh ? "再按下方向键查看全部应用" : "Press Down again for all apps") : null);
    if (!animate
        || !isAttachedToWindow()
        || !ValueAnimator.areAnimatorsEnabled()
        || (!show && sliding)) {
      settle();
      return;
    }
    if (!show) {
      animate()
          .alpha(0)
          .translationY(6)
          .setStartDelay(0)
          .setDuration(108)
          .setInterpolator(EASE)
          .withEndAction(
              () -> {
                if (!visible) setVisibility(INVISIBLE);
              })
          .start();
      return;
    }
    setVisibility(VISIBLE);
    setAlpha(0);
    setTranslationY(10);
    int delay = sliding ? 156 : 0;
    animate()
        .alpha(1)
        .translationY(0)
        .setStartDelay(delay)
        .setInterpolator(EASE)
        .setDuration(180)
        .start();
    fraction = 0;
    arrow = ValueAnimator.ofFloat(0, 1);
    arrow.setStartDelay(delay);
    arrow.setDuration(280);
    arrow.setInterpolator(null);
    arrow.addUpdateListener(
        v -> {
          fraction = v.getAnimatedFraction();
          invalidate();
        });
    arrow.start();
  }

  @Override
  protected void onDetachedFromWindow() {
    stop();
    super.onDetachedFromWindow();
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    float x = WIDTH / 2f, y = HEIGHT / 2f;
    ink.fill(palette.chip);
    c.drawCircle(x, y, 33, ink.pen);
    ink.stroke(palette.accent, 2);
    c.drawCircle(x, y, 32, ink.pen);
    for (int i = 0; i < 2; i++) {
      float f = EASE.getInterpolation(Math.max(0, Math.min(1, (fraction - i * .25f) / .75f)));
      float cy = y - 5 + i * 10 - (1 - f) * 8;
      int color = (((int) (255 * f)) << 24) | (palette.accent & 0xffffff);
      ink.glyph(c, Ink.DOWN, x, cy, 32, color);
    }
  }
}
