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
  private final LinearLayout grid, categories;
  private int category, page;
  private int pageCount = 1;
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
    grid = new LinearLayout(context) {
      private float startX, startY;
      private boolean swiping;

      @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
          startX = event.getX();
          startY = event.getY();
          swiping = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
          float dx = event.getX() - startX, dy = event.getY() - startY;
          if (Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy)) {
            swiping = true;
            return true;
          }
        }
        return false;
      }

      @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && swiping && settings.animate()) {
          setTranslationX(event.getX() + getTranslationX() - startX);
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && swiping) {
          float dx = event.getX() + getTranslationX() - startX;
          int next = Math.abs(dx) > dp(32)
              ? Math.max(0, Math.min(pageCount - 1, page + (dx < 0 ? 1 : -1))) : page;
          if (next != page) {
            page = next;
            render();
            setTranslationX(settings.animate() ? (dx < 0 ? getWidth() : -getWidth()) : 0);
          }
          animate().translationX(0).setDuration(settings.animate() ? 220 : 0)
              .setInterpolator(new android.view.animation.DecelerateInterpolator(2));
          swiping = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
          setTranslationX(0);
          swiping = false;
        }
        return true;
      }
    };
    grid.setOrientation(VERTICAL);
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

  private void render() {
    grid.removeAllViews();
    categories.removeAllViews();
    List<EmojiCatalog.Entry> items =
        choosing == null ? catalog.filter(settings, category, query, settings.language()) : catalog.variants(choosing);
    items = catalog.renderable(getContext(), items);
    int pages = Math.max(1, (items.size() + 27) / 28);
    pageCount = pages;
    page = Math.min(page, pages - 1);
    TextView position = findViewWithTag("page");
    if (position != null)
      position.setText(choosing != null ? getContext().getString(R.string.skin_variants) : (page + 1) + " / " + pages);
    for (int r = 0; r < 4; r++) {
      LinearLayout row = new LinearLayout(getContext());
      grid.addView(row, new LayoutParams(-1, 0, 1));
      for (int col = 0; col < 7; col++) {
        int index = page * 28 + r * 7 + col;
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
    if (items.isEmpty()) {
      grid.removeAllViews();
      TextView empty =
          text(query.isEmpty() ? getContext().getString(R.string.no_recent_emoji) : getContext().getString(R.string.no_results), 14, ink);
      empty.setGravity(Gravity.CENTER);
      grid.addView(empty, new LayoutParams(-1, -1));
    }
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
