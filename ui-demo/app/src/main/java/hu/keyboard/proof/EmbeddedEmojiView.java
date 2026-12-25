// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Emoji panel embedded in the IME window: no dialog tokens or nested system keyboard. */
public final class EmbeddedEmojiView extends LinearLayout {
  private final KeyboardSettings settings;
  private final EmojiCatalog catalog;
  private final Consumer<String> insert;
  private final Runnable erase, letters, search;
  private String query;
  private TextView findView;
  private final FrameLayout grid;
  private final LinearLayout categories;
  // The page on screen and its neighbours, keyed by category and page.
  private final Map<String, View> built = new HashMap<>();
  private final Map<Integer, List<EmojiCatalog.Entry>> lists = new HashMap<>();
  private float drag;
  private android.animation.ValueAnimator sliding;
  private int category, page;
  private int ink;
  private final boolean dark;
  private EmojiCatalog.Entry choosing;
  private final android.graphics.Typeface emojiFont;
  private final String[] names = {
    getContext().getString(R.string.emoji_recent),
    getContext().getString(R.string.emoji_people),
    getContext().getString(R.string.emoji_nature),
    getContext().getString(R.string.emoji_food),
    getContext().getString(R.string.emoji_activities),
    getContext().getString(R.string.emoji_travel),
    getContext().getString(R.string.emoji_objects),
    getContext().getString(R.string.emoji_symbols),
    getContext().getString(R.string.emoji_flags)
  };

  public EmbeddedEmojiView(
      Context context,
      KeyboardSettings prefs,
      String text,
      Consumer<String> commit,
      Runnable delete,
      Runnable back,
      Runnable find,
      Runnable dictate) {
    super(context);
    settings = prefs;
    catalog = EmojiCatalog.get(context);
    emojiFont = EmojiCatalog.font(context);
    query = text;
    insert = commit;
    erase = delete;
    letters = back;
    search = find;
    category = Math.max(0, Math.min(8, settings.number("emoji_category", 1)));
    setOrientation(VERTICAL);
    dark = settings.dark();
    ink = dark ? 0xfffafafa : 0xff575c65;
    setPadding(dp(8), dp(8), dp(8), dp(8));
    setWillNotDraw(false);
    findView = text(query.isEmpty() ? getContext().getString(R.string.search_emoji) : query, 16, ink);
    findView.setSingleLine();
    findView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    findView.setGravity(Gravity.CENTER_VERTICAL);
    findView.setPadding(0, 0, dp(12), 0);
    LinearLayout searchBar = new LinearLayout(context);
    searchBar.setGravity(Gravity.CENTER_VERTICAL);
    searchBar.setPadding(dp(7), 0, 0, 0);
    int hint = dark ? 0xffababab : 0xff65656b;
    findView.setTextColor(hint);
    searchBar.addView(new EmojiPanel.CategoryIcon(context, "search", hint),
        new LayoutParams(dp(28), dp(24)));
    searchBar.setBackground(shape(dark ? 0x1fffffff : 0xd9f3f3f5, 24));
    findView.setContentDescription(getContext().getString(R.string.search_emoji));
    findView.setOnClickListener(v -> search.run());
    searchBar.setOnClickListener(v -> search.run());
    searchBar.addView(findView, new LayoutParams(0, -1, 1));
    addView(searchBar, new LayoutParams(-1, dp(38)));
    grid = new FrameLayout(context) {
      private float startX, startY;
      private boolean swiping;
      private VelocityTracker velocity;

      @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
          if (velocity != null) velocity.recycle();
          velocity = VelocityTracker.obtain();
        }
        if (velocity != null) velocity.addMovement(event);
        return super.dispatchTouchEvent(event);
      }

      @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
          settle();
          startX = event.getX();
          startY = event.getY();
          swiping = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
          float dx = event.getX() - startX, dy = event.getY() - startY;
          if (Math.abs(dx) > dp(8) && Math.abs(dx) > Math.abs(dy)) {
            swiping = true;
            startX = event.getX();
            return true;
          }
        }
        return false;
      }

      @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) return true;
        if (!swiping) return true;
        float dx = event.getX() - startX;
        boolean none = neighbour(dx < 0 ? 1 : -1) == null;
        if (action == MotionEvent.ACTION_MOVE) {
          drag = none ? dx / 3 : dx;
          place();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
          float speed = 0;
          if (velocity != null) {
            velocity.computeCurrentVelocity(1000);
            speed = velocity.getXVelocity();
          }
          boolean turn = action == MotionEvent.ACTION_UP && !none
              && (Math.abs(dx) > getWidth() / 3f
                  || (Math.abs(speed) > dp(300) && speed * dx > 0));
          slideTo(turn ? (dx < 0 ? 1 : -1) : 0);
          swiping = false;
        }
        return true;
      }
    };
    LayoutParams gl = new LayoutParams(-1, 0, 1);
    gl.setMargins(0, dp(8), 0, 0);
    addView(grid, gl);
    categories = new LinearLayout(context);
    categories.setGravity(Gravity.CENTER_VERTICAL);
    addView(categories, new LayoutParams(-1, dp(44)));
    LinearLayout bottom = new LinearLayout(context);
    bottom.setGravity(Gravity.CENTER_VERTICAL);
    bottom.setPadding(dp(12), 0, dp(12), 0);
    addView(bottom, new LayoutParams(-1, dp(56)));
    TextView abc = text("ABC", 17, ink);
    abc.setGravity(Gravity.CENTER_VERTICAL);
    abc.setMinWidth(dp(56));
    abc.setMinHeight(dp(44));
    abc.setOnClickListener(v -> letters.run());
    bottom.addView(abc);
    TextView position = text("", 11, dark ? 0xffaaaaaa : ink);
    position.setGravity(Gravity.CENTER);
    bottom.addView(position, new LayoutParams(0, -2, 1));
    position.setTag("page");
    EmojiPanel.CategoryIcon microphone = new EmojiPanel.CategoryIcon(context, "mic", ink);
    microphone.setContentDescription(getContext().getString(R.string.dictation));
    microphone.setOnClickListener(v -> dictate.run());
    bottom.addView(microphone, new LayoutParams(dp(44), dp(44)));
    render();
  }

  @Override protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (getWidth() == 0) return;
    float scale = getWidth() / 1179f;
    canvas.save();
    canvas.scale(scale, scale);
    KeyboardProofView.drawSurface(canvas, 0, getHeight() / scale,
        settings.boardColor(true), dark, false);
    canvas.restore();
  }

  private int dp(float value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable shape(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private TextView text(String value, int size, int color) {
    TextView t = new TextView(getContext());
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setIncludeFontPadding(false);
    return t;
  }

  private void choose(EmojiCatalog.Entry entry) {
    insert.accept(entry.emoji);
    catalog.remember(settings, entry.emoji);
  }

  private List<EmojiCatalog.Entry> items(int set) {
    return lists.computeIfAbsent(set, c -> catalog.renderable(getContext(),
        choosing == null ? catalog.filter(settings, c, query, settings.language())
            : catalog.variants(choosing)));
  }

  private int pagesIn(int set) {
    return Math.max(1, (items(set).size() + 27) / 28);
  }

  /** The {category, page} one step away, running on into the next set; null at either end. */
  private int[] neighbour(int step) {
    int next = page + step;
    if (next >= 0 && next < pagesIn(category)) return new int[] {category, next};
    if (choosing != null || !query.isEmpty()) return null;
    int set = category + step;
    if (set < 0 || set >= names.length) return null;
    return new int[] {set, step > 0 ? 0 : pagesIn(set) - 1};
  }

  private View pageView(int set, int number) {
    String key = set + ":" + number;
    View ready = built.get(key);
    if (ready != null) return ready;
    List<EmojiCatalog.Entry> items = items(set);
    LinearLayout sheet = new LinearLayout(getContext());
    sheet.setOrientation(VERTICAL);
    if (items.isEmpty()) {
      TextView empty =
          text(query.isEmpty() ? getContext().getString(R.string.no_recent_emoji) : getContext().getString(R.string.no_results), 14, ink);
      empty.setGravity(Gravity.CENTER);
      sheet.addView(empty, new LayoutParams(-1, -1));
    } else
      for (int r = 0; r < 4; r++) {
        LinearLayout row = new LinearLayout(getContext());
        sheet.addView(row, new LayoutParams(-1, 0, 1));
        for (int col = 0; col < 7; col++) {
          int index = number * 28 + r * 7 + col;
          TextView cell = text("", 29, Color.BLACK);
          cell.setTypeface(emojiFont);
          cell.setSingleLine();
          cell.setAutoSizeTextTypeUniformWithConfiguration(10, 32, 1,
              android.util.TypedValue.COMPLEX_UNIT_DIP);
          cell.setGravity(Gravity.CENTER);
          row.addView(cell, new LayoutParams(0, -1, 1));
          cell.setClickable(true);
          if (index >= items.size()) continue;
          EmojiCatalog.Entry item = items.get(index);
          cell.setText(item.emoji);
          cell.setContentDescription(item.emoji + " " + item.keywords(settings.language()));
          cell.setOnClickListener(v -> choose(item));
          if (choosing == null && catalog.variants(item).size() > 1)
            cell.setOnLongClickListener(
                v -> {
                  choosing = item;
                  page = 0;
                  render();
                  return true;
                });
        }
      }
    built.put(key, sheet);
    grid.addView(sheet, new FrameLayout.LayoutParams(-1, -1));
    return sheet;
  }

  /** Puts each built page beside the current one, shifted by the finger. */
  private void place() {
    float width = grid.getWidth() > 0 ? grid.getWidth() : getResources().getDisplayMetrics().widthPixels;
    int[] before = neighbour(-1), after = neighbour(1);
    for (Map.Entry<String, View> entry : built.entrySet()) {
      String key = entry.getKey();
      int side = key.equals(category + ":" + page) ? 0
          : before != null && key.equals(before[0] + ":" + before[1]) ? -1
          : after != null && key.equals(after[0] + ":" + after[1]) ? 1 : 2;
      entry.getValue().setVisibility(side == 2 ? INVISIBLE : VISIBLE);
      if (side != 2) entry.getValue().setTranslationX(side * width + drag);
    }
  }

  /** Builds the neighbours ahead of time, so nothing is created while a page moves. */
  private void prepare() {
    Set<String> keep = new HashSet<>();
    keep.add(category + ":" + page);
    for (int step = -1; step <= 1; step += 2) {
      int[] at = neighbour(step);
      if (at == null) continue;
      keep.add(at[0] + ":" + at[1]);
      pageView(at[0], at[1]);
    }
    built.entrySet().removeIf(entry -> {
      if (keep.contains(entry.getKey())) return false;
      grid.removeView(entry.getValue());
      return true;
    });
    place();
  }

  private void settle() {
    if (sliding != null) sliding.end();
  }

  private void slideTo(int step) {
    int[] target = step == 0 ? null : neighbour(step);
    float end = target == null ? 0 : -step * grid.getWidth();
    sliding = android.animation.ValueAnimator.ofFloat(drag, end);
    sliding.setDuration(settings.animate() ? 240 : 0);
    sliding.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
    sliding.addUpdateListener(a -> {
      drag = (float) a.getAnimatedValue();
      place();
    });
    sliding.addListener(new android.animation.AnimatorListenerAdapter() {
      @Override public void onAnimationEnd(android.animation.Animator animation) {
        sliding = null;
        drag = 0;
        if (target == null) {
          place();
          return;
        }
        boolean changed = target[0] != category;
        category = target[0];
        page = target[1];
        if (changed) {
          settings.prefs.edit().putInt("emoji_category", category).apply();
          renderBar();
        }
        renderPosition();
        place();
        post(EmbeddedEmojiView.this::prepare);
      }
    });
    sliding.start();
  }

  private void renderPosition() {
    TextView position = findViewWithTag("page");
    if (position != null)
      position.setText(choosing != null ? getContext().getString(R.string.skin_variants) : (page + 1) + " / " + pagesIn(category));
  }

  private void render() {
    drag = 0;
    lists.clear();
    built.clear();
    grid.removeAllViews();
    page = Math.min(page, pagesIn(category) - 1);
    pageView(category, page);
    renderPosition();
    renderBar();
    prepare();
  }

  private void renderBar() {
    categories.removeAllViews();
    for (int i = 0; i < names.length; i++) {
      final int selected = i;
      EmojiPanel.CategoryIcon icon = new EmojiPanel.CategoryIcon(getContext(), "category" + i, ink);
      icon.setContentDescription(names[i]);
      icon.setSelected(category == i && query.isEmpty());
      if (category == i && query.isEmpty())
        icon.setBackground(new InsetDrawable(shape(dark ? 0x20ffffff : 0x20575c65, 22),
            dp(1), dp(7), dp(1), dp(7)));
      icon.setOnClickListener(
          v -> {
            category = selected;
            query = "";
            findView.setText(getContext().getString(R.string.search_emoji));
            choosing = null;
            page = 0;
            settings.prefs.edit().putInt("emoji_category", selected).apply();
            render();
          });
      categories.addView(icon, new LayoutParams(0, dp(44), 1));
    }
    EmojiPanel.CategoryIcon delete = new EmojiPanel.CategoryIcon(getContext(), "delete", ink);
    delete.setContentDescription(getContext().getString(R.string.delete));
    delete.setOnClickListener(v -> erase.run());
    categories.addView(delete, new LayoutParams(dp(40), dp(44)));
  }
}
