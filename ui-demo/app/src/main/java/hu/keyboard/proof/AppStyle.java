// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Colours and painted backdrops for the settings app. Keyboard themes are separate. */
final class AppStyle {
  static final String[] IDS = {"dusk", "twilightfox", "aurora", "silvermoon", "lofi"};

  final String id;
  final int ink, secondary, ground, accent, track, card, cardLow, edge, bar;

  private AppStyle(String id, int ink, int secondary, int ground, int accent, int track,
      int card, int cardLow, int edge, int bar) {
    this.id = id;
    this.ink = ink;
    this.secondary = secondary;
    this.ground = ground;
    this.accent = accent;
    this.track = track;
    this.card = card;
    this.cardLow = cardLow;
    this.edge = edge;
    this.bar = bar;
  }

  static AppStyle of(String id) {
    return switch (id) {
      case "twilightfox" -> new AppStyle(id, 0xfff3eefc, 0xffaca3c8, 0xff0b0a1a, 0xffffa25c,
          0xffd9702f, 0xb82c2550, 0x9c15122c, 0x309d8cff, 0xc0100d24);
      case "aurora" -> new AppStyle(id, 0xffeefaf7, 0xff93b0b4, 0xff040c14, 0xff5cf2b8,
          0xff1f9e78, 0xa8163040, 0x900a1a26, 0x3066ffd0, 0xc006121c);
      case "silvermoon" -> new AppStyle(id, 0xfff4f6fa, 0xffa3a7b0, 0xff050506, 0xffe6ecfa,
          0xff7f8798, 0xb0232428, 0x940e0f12, 0x55dfe6f5, 0xc80a0a0c);
      case "lofi" -> new AppStyle(id, 0xfff7ecdd, 0xffbfa991, 0xff1c130f, 0xffe3b887,
          0xffa8744c, 0xc03a2a21, 0xa82a1d17, 0x26ffe3c4, 0xd0231812);
      default -> new AppStyle("dusk", 0xfff2f3f7, 0xff9aa0ad, 0xff0d0e12, 0xffff9466,
          0xffe9784b, 0xb8303442, 0x9c1b1e27, 0x24ffffff, 0xb314161d);
    };
  }

  static String name(String id) {
    return switch (id) {
      case "twilightfox" -> "TwilightFox";
      case "aurora" -> "Aurora";
      case "silvermoon" -> "Silvermoon";
      case "lofi" -> "Lo-Fi";
      default -> "Duskwolf";
    };
  }

  /** A little see-through, so the wallpaper still tints it. */
  Drawable backdrop() {
    return new Drawable() {
      private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

      @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width(), h = b.height();
        c.save();
        c.clipRect(b);
        c.translate(b.left, b.top);
        paint(c, p, w, h);
        c.restore();
      }

      @Override public void setAlpha(int alpha) {}

      @Override public void setColorFilter(ColorFilter filter) {}

      @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
      }
    };
  }

  private void paint(Canvas c, Paint p, float w, float h) {
    c.drawColor(ground & 0x00ffffff | 0xec000000, PorterDuff.Mode.SRC);
    switch (id) {
      case "twilightfox" -> {
        glow(c, p, w * .5f, h * .92f, w * 1.1f, 0x55b0529a);
        glow(c, p, w * .15f, h * .78f, w * .7f, 0x38ff8a40);
        glow(c, p, w * .85f, h * .1f, w * .8f, 0x305a4fd0);
        stars(c, p, w, h * .65f, 90, 0xd8d8ff);
        hills(c, p, w, h, .80f, .05f, 0x801a1238);
        hills(c, p, w, h, .86f, .035f, 0xc00c0920);
      }
      case "aurora" -> {
        stars(c, p, w, h * .8f, 70, 0xcfefff);
        ribbon(c, p, w, h * .20f, h * .20f, 0x8838f0a8, 0f);
        ribbon(c, p, w, h * .34f, h * .24f, 0x6630c8ff, 2.1f);
        ribbon(c, p, w, h * .52f, h * .18f, 0x55a86cff, 4.2f);
      }
      case "silvermoon" -> {
        stars(c, p, w, h, 110, 0xe8edf8);
        float x = w * .78f, y = h * .15f, r = w * .13f;
        glow(c, p, x, y, r * 4.5f, 0x55dfe8ff);
        glow(c, p, x, y, r * 2f, 0x88f2f6ff);
        p.setColor(0xffe9edf6);
        c.drawCircle(x, y, r, p);
        p.setColor(0x38808aa0);
        c.drawCircle(x - r * .3f, y - r * .2f, r * .24f, p);
        c.drawCircle(x + r * .28f, y + r * .3f, r * .17f, p);
        c.drawCircle(x + r * .05f, y - r * .52f, r * .1f, p);
      }
      case "lofi" -> {
        glow(c, p, w * .9f, h * .12f, w * .9f, 0x50e8a860);
        glow(c, p, w * .1f, h * .55f, w * .8f, 0x30a06848);
        glow(c, p, w * .6f, h, w, 0x38d89058);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * .012f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x14ffe8cc);
        for (int i = 0; i < 3; i++) {
          float x = w * (.68f + i * .08f), y = h * .84f;
          Path steam = new Path();
          steam.moveTo(x, y);
          steam.cubicTo(x - w * .07f, y - h * .05f, x + w * .07f, y - h * .09f, x, y - h * .15f);
          c.drawPath(steam, p);
        }
        p.setStyle(Paint.Style.FILL);
      }
      default -> {
        glow(c, p, w * .95f, h * .16f, w * .8f, 0x38ff8a50);
        glow(c, p, 0, h * .42f, w * .75f, 0x26567cd6);
        glow(c, p, w * .7f, h, w * .9f, 0x1cff6a3d);
      }
    }
  }

  private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
    p.setColor(0xff000000);
    p.setShader(new RadialGradient(x, y, r, color, color & 0x00ffffff, Shader.TileMode.CLAMP));
    c.drawCircle(x, y, r, p);
    p.setShader(null);
  }

  /** The same sky on every redraw: a fixed seed rather than random twinkling. */
  private static void stars(Canvas c, Paint p, float w, float h, int count, int rgb) {
    java.util.Random random = new java.util.Random(7);
    for (int i = 0; i < count; i++) {
      float x = random.nextFloat() * w, y = random.nextFloat() * h;
      float size = w * (.0012f + .0028f * random.nextFloat());
      p.setColor((60 + random.nextInt(150)) << 24 | rgb);
      c.drawCircle(x, y, size, p);
    }
  }

  private static void hills(Canvas c, Paint p, float w, float h, float top, float rise, int color) {
    Path path = new Path();
    path.moveTo(0, h * top);
    path.cubicTo(w * .25f, h * (top - rise), w * .45f, h * (top + rise), w * .68f, h * top);
    path.cubicTo(w * .82f, h * (top - rise * .7f), w * .93f, h * (top - rise * .2f), w, h * (top + rise * .3f));
    path.lineTo(w, h);
    path.lineTo(0, h);
    path.close();
    p.setColor(color);
    c.drawPath(path, p);
  }

  /** A waving curtain of light, bright along its lower edge and fading upward. */
  private static void ribbon(Canvas c, Paint p, float w, float y, float height, int color, float phase) {
    float step = w / 48;
    p.setColor(0xff000000);
    for (int i = 0; i < 48; i++) {
      float x = i * step;
      float base = y + (float) Math.sin(x / w * 5.5f + phase) * height * .28f;
      p.setShader(new LinearGradient(0, base - height, 0, base + height * .12f,
          new int[] {color & 0x00ffffff, color, color & 0x00ffffff},
          new float[] {0, .86f, 1}, Shader.TileMode.CLAMP));
      c.drawRect(x, base - height, x + step + 1, base + height * .12f, p);
    }
    p.setShader(null);
  }
}
