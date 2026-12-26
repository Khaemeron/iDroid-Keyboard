// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** A small live picture of a theme: its scenery and a row of caps, Q to Y and the wolf. */
final class ThemePreview extends View {
  private final KeyboardSettings look;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path clip = new Path();
  private Bitmap scenery;
  private boolean chosen;

  ThemePreview(Context context, String theme) {
    super(context);
    look = new KeyboardSettings(context, theme);
  }

  void choose(boolean value) {
    chosen = value;
  }

  @Override
  protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight();
    if (w == 0 || h == 0) return;
    float dp = getResources().getDisplayMetrics().density;
    clip.rewind();
    clip.addRoundRect(0, 0, w, h, 14 * dp, 14 * dp, Path.Direction.CW);
    c.save();
    c.clipPath(clip);
    c.drawColor(look.boardColor(false) | 0xff000000);
    Skin skin = look.skin();
    if (skin != null) {
      if (scenery == null || scenery.getWidth() != (int) w || scenery.getHeight() != (int) h)
        scenery = skin.render(getContext(), (int) w, (int) h);
      c.drawBitmap(scenery, 0, 0, null);
    }
    float gap = 3 * dp, side = 8 * dp;
    float key = Math.min((w - 2 * side - 6 * gap) / 7, h - 16 * dp);
    float left = (w - 7 * key - 6 * gap) / 2, top = (h - key * 1.15f) / 2;
    boolean dark = look.dark();
    int ink = skin != null ? skin.ink : dark ? 0xffffffff : 0xff17181c;
    int cap = look.keyColor(false) != 0 ? look.keyColor(false) : dark ? 0x40ffffff : 0xffffffff;
    int rim = look.rimColor();
    for (int i = 0; i < 7; i++) {
      float x = left + i * (key + gap), radius = key * .2f;
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(0x50000000);
      c.drawRoundRect(x, top + 2 * dp, x + key, top + key * 1.15f + 2 * dp, radius, radius, paint);
      paint.setColor(cap);
      c.drawRoundRect(x, top, x + key, top + key * 1.15f, radius, radius, paint);
      if (rim != 0) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(rim);
        c.drawRoundRect(x, top, x + key, top + key * 1.15f, radius, radius, paint);
      }
      paint.setStyle(Paint.Style.FILL);
      if (i < 6) {
        paint.setColor(ink);
        paint.setTextSize(key * .55f);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText("QWERTY".substring(i, i + 1), x + key / 2, top + key * .76f, paint);
      } else {
        Skin.wolf(c, paint, x + key / 2, top + key * .6f, key * .34f);
        paint.reset();
        paint.setAntiAlias(true);
      }
    }
    c.restore();
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(chosen ? 2.5f * dp : dp);
    paint.setColor(chosen ? 0xffff9466 : 0x2affffff);
    float inset = paint.getStrokeWidth() / 2;
    c.drawRoundRect(inset, inset, w - inset, h - inset, 14 * dp, 14 * dp, paint);
  }
}
