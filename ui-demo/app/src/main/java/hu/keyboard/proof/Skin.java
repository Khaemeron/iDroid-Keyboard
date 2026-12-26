// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import android.graphics.*;
import java.io.IOException;
import java.util.Random;

/** The illustrated themes: cap colours, scenery behind the keys and the space bar emblem. */
final class Skin {
  final String id;
  final boolean dark;
  final int board, key, pressed, function, rim, ink, popup, glow, textGlow;

  private Skin(String id, boolean dark, int board, int key, int pressed, int function, int rim,
      int ink, int popup, int glow, int textGlow) {
    this.id = id;
    this.dark = dark;
    this.board = board;
    this.key = key;
    this.pressed = pressed;
    this.function = function;
    this.rim = rim;
    this.ink = ink;
    this.popup = popup;
    this.glow = glow;
    this.textGlow = textGlow;
  }

  private static final Skin[] ALL = {
    new Skin("duskwolfglass", true, 0x00000000, 0x33ffffff, 0x70ffffff, 0x1fffffff, 0x70ffffff,
        0xfff8faff, 0xf02c3444, 0x24ffb366, 0x50000000),
    new Skin("femboy", false, 0xffeed5e6, 0xdcfff1f0, 0xfff3c9da, 0xe6f8d0dc, 0xe6ffffff,
        0xff74325a, 0xfffff4f5, 0, 0),
    new Skin("kawaii", false, 0xfffbe4e4, 0xb8ffffff, 0xfffbd0da, 0xc8fff8f6, 0xf2ffffff,
        0xff6b4444, 0xfffffaf6, 0, 0),
    new Skin("duskwolf", true, 0xff121926, 0x8c4a5462, 0xc07b8798, 0x8c222b39, 0x66b9c4d4,
        0xfff6f8fc, 0xff3a4455, 0, 0x40000000),
    new Skin("crimson", true, 0xff160d10, 0x8c3a2a2e, 0xc0883440, 0x8c241417, 0x99c0707a,
        0xfffdecec, 0xff4a2228, 0x30ff4050, 0x66ff6070),
    new Skin("phosphor", true, 0xff05100c, 0x66103820, 0xb02a8050, 0x800a2416, 0xff4fc57a,
        0xffa6ffc4, 0xff0d2b1a, 0x3848ff88, 0x9948ff88),
    new Skin("graffiti", true, 0xff000000, 0xb8141018, 0xd03c2048, 0xc8100c14, 0xff25e62a,
        0xffffffff, 0xff241630, 0x3025e62a, 0x80c24df0),
    new Skin("obsidian", true, 0xff17191d, 0xff32353c, 0xff50545d, 0xff23252a, 0x80858b96,
        0xffe9ebef, 0xff3c4048, 0, 0x40000000),
    new Skin("deadsignal", true, 0xff262626, 0xd8484848, 0xf0808080, 0xf0181818, 0x99b4b4b4,
        0xfff4f4f4, 0xff505050, 0, 0x66ffffff),
  };

  static Skin of(String id) {
    for (Skin skin : ALL) if (skin.id.equals(id)) return skin;
    return null;
  }

  /** Rim colour of one cap; the graffiti theme alternates its two paints. */
  int rim(boolean functionKey) {
    return id.equals("graffiti") && functionKey ? 0xffb01cc0 : rim;
  }

  private Bitmap scenery;

  /** The background at the board's pixel size, painted once and then reused. */
  Bitmap scenery(Context context, int width, int height) {
    if (scenery == null || scenery.getWidth() != width || scenery.getHeight() != height)
      scenery = render(context, width, height);
    return scenery;
  }

  /** Paints a new background; previews use this so they do not disturb the keyboard's copy. */
  Bitmap render(Context context, int width, int height) {
    Bitmap picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(picture);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    c.drawColor(board);
    float w = width, h = height, u = w / 1179f;
    if (w > h * 2) u = h / 500f;
    Random random = new Random(11);
    switch (id) {
      case "duskwolfglass":
        gradient(c, p, 0, 0, w, h, 0x40ffffff, 0x0affffff, 0x30ffb366);
        wolf(c, p, w / 2, h * .47f, Math.min(w * .2f, h * .34f));
        break;
      case "femboy":
        gradient(c, p, 0, 0, 0, h, 0xffe6d2ee, 0xfff6d5da, 0xfffdeee2);
        stripe(c, p, w, h, u, 0x70f3a9c8, 0);
        stripe(c, p, w, h, u, 0x60b9c4ea, 26);
        clouds(c, p, w, h, u, 0xb0fff3ea);
        for (int i = 0; i < 14; i++)
          sparkle(c, p, random.nextFloat() * w, random.nextFloat() * h,
              (8 + random.nextFloat() * 14) * u, i % 3 == 0 ? 0xfffff0bd : 0xd0ffffff);
        break;
      case "kawaii":
        gradient(c, p, 0, 0, w, 0, 0xfff9d0da, 0xfffcebc4, 0xffd3ecdd, 0xffcfe4f5, 0xfff6d4e6);
        clouds(c, p, w, h, u, 0xd8fffaf4);
        for (int i = 0; i < 12; i++)
          sparkle(c, p, random.nextFloat() * w, random.nextFloat() * h,
              (8 + random.nextFloat() * 10) * u, 0xe0ffffff);
        bow(c, p, w - 34 * u, h * .46f, 30 * u);
        star(c, p, w * .27f, h - 40 * u, 26 * u, 0xfffcdc8c);
        flower(c, p, w * .76f, h - 48 * u, 22 * u);
        face(c, p, w * .18f, h - 40 * u, 30 * u);
        break;
      case "duskwolf":
        gradient(c, p, 0, 0, 0, h, 0xff0f1621, 0xff182231, 0xff101722);
        wolf(c, p, w / 2, h * .47f, Math.min(w * .2f, h * .34f));
        break;
      case "crimson":
        gradient(c, p, 0, 0, w, h, 0xff4a0f18, 0xff160c0f, 0xff100b0d, 0xff4a1019);
        p.setColor(0x14ff5060);
        for (int i = 0; i < 9; i++) {
          Path shard = new Path();
          float x = random.nextFloat() * w, y = random.nextFloat() * h;
          shard.moveTo(x, y);
          shard.lineTo(x + 260 * u, y + (random.nextFloat() - .5f) * 200 * u);
          shard.lineTo(x + 90 * u, y + 190 * u);
          shard.close();
          c.drawPath(shard, p);
        }
        break;
      case "phosphor":
        p.setShader(new RadialGradient(w / 2, h / 2, Math.max(w, h) * .6f, 0xff0e2a1c, board,
            Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0x14a6ffc4);
        for (float y = 0; y < h; y += Math.max(4, 8 * u)) c.drawRect(0, y, w, y + 1.5f, p);
        break;
      case "graffiti":
        graffiti(context, c, p, w, h);
        break;
      case "obsidian":
        gradient(c, p, 0, 0, 0, h, 0xff1c1e23, 0xff17191d, 0xff141519);
        break;
      case "deadsignal":
        for (int i = 0, n = width * height / 14; i < n; i++) {
          int grey = random.nextInt(150);
          p.setColor(0xff000000 | grey * 0x010101);
          float x = random.nextFloat() * w, y = random.nextFloat() * h;
          c.drawRect(x, y, x + 3 * u, y + 2 * u, p);
        }
        for (int i = 0; i < 9; i++) {
          p.setColor(0x20ffffff);
          float y = random.nextFloat() * h;
          c.drawRect(random.nextFloat() * w * .5f, y, w, y + (2 + random.nextFloat() * 8) * u, p);
        }
        break;
      default:
        break;
    }
    return picture;
  }

  /** Sides keep their proportions at any width; only the mostly black middle stretches. */
  private static void graffiti(Context context, Canvas c, Paint p, float w, float h) {
    try (var in = context.getAssets().open("themes/graffiti.jpg")) {
      Bitmap art = BitmapFactory.decodeStream(in);
      if (art == null) return;
      p.setFilterBitmap(true);
      int edge = 420, iw = art.getWidth(), ih = art.getHeight();
      float side = Math.min(w / 2, edge * h / ih);
      c.drawBitmap(art, new Rect(0, 0, edge, ih), new RectF(0, 0, side, h), p);
      c.drawBitmap(art, new Rect(iw - edge, 0, iw, ih), new RectF(w - side, 0, w, h), p);
      if (w - 2 * side > 0)
        c.drawBitmap(art, new Rect(edge, 0, iw - edge, ih), new RectF(side, 0, w - side, h), p);
      art.recycle();
    } catch (IOException missing) {
      android.util.Log.w("Keyboard", "Theme art unavailable");
    }
  }

  /** The space bar emblem, drawn around the origin on a bar of the given size. */
  void space(Canvas c, Paint p, float width, float height) {
    p.reset();
    p.setAntiAlias(true);
    p.setStrokeCap(Paint.Cap.ROUND);
    float u = height / 132f, half = Math.min(width * .4f, 250 * u);
    switch (id) {
      case "femboy":
        heart(c, p, width / 2 - 34 * u, -height / 2 + 30 * u, 16 * u, 0xfff29cb5);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * u);
        p.setColor(0xffc07a9c);
        float x = -width / 2 + 32 * u, y = height / 2 - 30 * u;
        c.drawCircle(x, y, 12 * u, p);
        c.drawLine(x + 9 * u, y - 9 * u, x + 26 * u, y - 26 * u, p);
        c.drawLine(x + 13 * u, y - 26 * u, x + 26 * u, y - 26 * u, p);
        c.drawLine(x + 26 * u, y - 26 * u, x + 26 * u, y - 13 * u, p);
        break;
      case "kawaii":
        face(c, p, 0, 6 * u, 44 * u);
        bow(c, p, 56 * u, -30 * u, 22 * u);
        break;
      case "duskwolfglass":
      case "duskwolf":
        wave(c, p, half, u, 0x005d9be0, 0xff5d9be0, 0xffffbd70, 0x00ffbd70);
        break;
      case "crimson":
        wave(c, p, half, u * .4f, 0x00e04a55, 0xffe04a55, 0xffe04a55, 0x00e04a55);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffe8535e);
        Path shard = new Path();
        shard.moveTo(-24 * u, 26 * u);
        shard.lineTo(20 * u, -30 * u);
        shard.lineTo(10 * u, -4 * u);
        shard.lineTo(28 * u, -8 * u);
        shard.close();
        c.drawPath(shard, p);
        break;
      case "phosphor":
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * u);
        p.setColor(0xff7dffaa);
        p.setShadowLayer(10 * u, 0, 0, 0xcc48ff88);
        Path pulse = new Path();
        pulse.moveTo(-half, 0);
        for (float[] at : new float[][] {
          {-70, 0}, {-56, -16}, {-42, 26}, {-28, -32}, {-14, 14}, {-4, 0}, {6, 0}})
          pulse.lineTo(at[0] * u, at[1] * u);
        pulse.moveTo(26 * u, -18 * u);
        pulse.lineTo(44 * u, 0);
        pulse.lineTo(26 * u, 18 * u);
        pulse.moveTo(52 * u, 20 * u);
        pulse.lineTo(74 * u, 20 * u);
        pulse.moveTo(96 * u, 0);
        pulse.lineTo(half, 0);
        c.drawPath(pulse, p);
        break;
      case "graffiti":
        star(c, p, -half * .55f, 0, 24 * u, 0xff25e62a);
        star(c, p, 0, 0, 32 * u, 0xffb01cc0);
        star(c, p, half * .55f, 0, 24 * u, 0xff25e62a);
        break;
      case "obsidian":
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * u);
        p.setColor(0xff8c919c);
        c.drawLine(-half, 4 * u, -8 * u, 4 * u, p);
        c.drawLine(-8 * u, 4 * u, 8 * u, -8 * u, p);
        c.drawLine(8 * u, -8 * u, half, -8 * u, p);
        break;
      case "deadsignal":
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        p.setTextSize(Math.min(36 * u, width / 10));
        p.setColor(0xffeeeeee);
        c.drawText("DEAD SIGNAL", 0, 13 * u, p);
        float text = p.measureText("DEAD SIGNAL") / 2 + 18 * u;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * u);
        p.setColor(0xaaeeeeee);
        if (width / 2 > text + 90 * u)
          for (int sign = -1; sign <= 1; sign += 2) {
            Path noise = new Path();
            noise.moveTo(sign * text, 0);
            for (int i = 1; i <= 10; i++)
              noise.lineTo(sign * (text + i * 7 * u),
                  (i % 2 == 0 ? 1 : -1) * (i < 6 ? i : 10 - i) * 3.2f * u);
            c.drawPath(noise, p);
          }
        break;
      default:
        break;
    }
    p.clearShadowLayer();
    p.setShader(null);
  }

  private static void gradient(
      Canvas c, Paint p, float x0, float y0, float x1, float y1, int... colors) {
    p.setShader(new LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP));
    c.drawRect(0, 0, c.getWidth(), c.getHeight(), p);
    p.setShader(null);
  }

  private static void wave(Canvas c, Paint p, float half, float u, int... colors) {
    Path wave = new Path();
    wave.moveTo(-half, -2 * u);
    wave.cubicTo(-half * .4f, 40 * u, half * .35f, -40 * u, half, 2 * u);
    p.setStyle(Paint.Style.STROKE);
    p.setShader(new LinearGradient(-half, 0, half, 0, colors, null, Shader.TileMode.CLAMP));
    p.setStrokeWidth(Math.max(4, 12 * u));
    p.setAlpha(80);
    c.drawPath(wave, p);
    p.setStrokeWidth(Math.max(2, 5 * u));
    p.setAlpha(255);
    c.drawPath(wave, p);
  }

  static void wolf(Canvas c, Paint p, float x, float y, float s) {
    float[][] lines = {
      // head outline, ears, brow and muzzle of one side, mirrored below
      {0, -.45f, -.35f, -.5f, -.8f, -1, -.72f, -.3f, -1, .15f, -.55f, .35f, 0, 1},
      {-.72f, -.3f, -.35f, -.5f},
      {-.72f, -.3f, -.3f, .05f, 0, -.45f},
      {-.55f, .35f, -.3f, .05f, -.14f, .62f, 0, 1},
      {-1, .15f, -.55f, .1f, -.3f, .05f},
    };
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setShader(new LinearGradient(x, y - s, x, y + s, 0xffaeb8c8, 0xffffb366,
        Shader.TileMode.CLAMP));
    for (int pass = 0; pass < 2; pass++) {
      p.setStrokeWidth(pass == 0 ? s * .11f : s * .032f);
      p.setAlpha(pass == 0 ? 55 : 230);
      for (float[] line : lines)
        for (int side = -1; side <= 1; side += 2) {
          Path path = new Path();
          path.moveTo(x + side * line[0] * s, y + line[1] * s);
          for (int i = 2; i < line.length; i += 2)
            path.lineTo(x + side * line[i] * s, y + line[i + 1] * s);
          c.drawPath(path, p);
        }
    }
    p.setShader(null);
    p.setAlpha(255);
    p.setStyle(Paint.Style.FILL);
  }

  private static void stripe(Canvas c, Paint p, float w, float h, float u, int color, float drop) {
    Path path = new Path();
    path.moveTo(w * .7f, h * .7f + drop * u);
    path.quadTo(w * .9f, h * .62f + drop * u, w, h * .4f + drop * u);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(18 * u);
    p.setColor(color);
    c.drawPath(path, p);
    p.setStyle(Paint.Style.FILL);
  }

  private static void clouds(Canvas c, Paint p, float w, float h, float u, int color) {
    p.setColor(color);
    for (float[] at : new float[][] {
      {0, .92f, 120}, {.11f, .99f, 90}, {.4f, 1.08f, 110}, {.62f, 1.04f, 130}, {.9f, .98f, 100},
      {1, .9f, 130}})
      c.drawCircle(at[0] * w, at[1] * h, at[2] * u, p);
  }

  private static void sparkle(Canvas c, Paint p, float x, float y, float r, int color) {
    Path path = new Path();
    path.moveTo(x, y - r);
    path.quadTo(x, y, x + r, y);
    path.quadTo(x, y, x, y + r);
    path.quadTo(x, y, x - r, y);
    path.quadTo(x, y, x, y - r);
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawPath(path, p);
  }

  private static void star(Canvas c, Paint p, float x, float y, float r, int color) {
    Path path = new Path();
    for (int i = 0; i < 10; i++) {
      double angle = Math.PI * i / 5 - Math.PI / 2;
      float radius = i % 2 == 0 ? r : r * .48f;
      float px = x + (float) Math.cos(angle) * radius, py = y + (float) Math.sin(angle) * radius;
      if (i == 0) path.moveTo(px, py);
      else path.lineTo(px, py);
    }
    path.close();
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawPath(path, p);
  }

  private static void heart(Canvas c, Paint p, float x, float y, float r, int color) {
    Path path = new Path();
    path.moveTo(x, y + r);
    path.cubicTo(x - 2 * r, y - r * .3f, x - r * .6f, y - r * 1.4f, x, y - r * .35f);
    path.cubicTo(x + r * .6f, y - r * 1.4f, x + 2 * r, y - r * .3f, x, y + r);
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawPath(path, p);
  }

  private static void bow(Canvas c, Paint p, float x, float y, float r) {
    Path path = new Path();
    for (int side = -1; side <= 1; side += 2) {
      path.moveTo(x, y);
      path.cubicTo(x + side * r * .6f, y - r, x + side * r * 1.3f, y - r * .7f, x + side * r, y);
      path.cubicTo(x + side * r * 1.3f, y + r * .7f, x + side * r * .6f, y + r * .8f, x, y);
    }
    p.setStyle(Paint.Style.FILL);
    p.setColor(0xfff4a9bd);
    c.drawPath(path, p);
    p.setColor(0xffe4849f);
    c.drawCircle(x, y, r * .25f, p);
  }

  private static void face(Canvas c, Paint p, float x, float y, float r) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(0x99f7a0a8);
    c.drawOval(x - r * 1.6f, y, x - r * .9f, y + r * .4f, p);
    c.drawOval(x + r * .9f, y, x + r * 1.6f, y + r * .4f, p);
    p.setColor(0xff5c3a3a);
    c.drawCircle(x - r * .75f, y - r * .15f, r * .2f, p);
    c.drawCircle(x + r * .75f, y - r * .15f, r * .2f, p);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(r * .11f);
    p.setStrokeCap(Paint.Cap.ROUND);
    c.drawArc(x - r * .3f, y - r * .2f, x + r * .3f, y + r * .35f, 20, 140, false, p);
    p.setStyle(Paint.Style.FILL);
  }

  private static void flower(Canvas c, Paint p, float x, float y, float r) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(0xff9dc79a);
    c.drawRect(x - r * .1f, y, x + r * .1f, y + r * 2, p);
    p.setColor(0xfffffdf6);
    for (int i = 0; i < 6; i++)
      c.drawCircle(x + (float) Math.cos(i * Math.PI / 3) * r * .75f,
          y + (float) Math.sin(i * Math.PI / 3) * r * .75f, r * .48f, p);
    p.setColor(0xfffbd873);
    c.drawCircle(x, y, r * .55f, p);
  }
}
