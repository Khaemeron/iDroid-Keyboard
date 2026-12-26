// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;

/** Native settings: one overview, focused detail screens and immediate persistent changes. */
public final class SettingsActivity extends Activity {
  // Palette, chosen per build() from the system light/dark mode.
  private int INK, SECONDARY, GROUND, RULE, ACCENT, CARD, RAISED, TRACK, RIPPLE;
  private boolean dark;
  private KeyboardSettings settings;
  private AppStyle style;
  private LinearLayout content, group;
  private Typeface regular, medium;
  private String screen = "test", tab = "test";
  private int scrollPosition;
  private ScrollView scroll;

  @Override
  protected void onResume() {
    super.onResume();
    if (settings != null && (screen.equals(tab) || screen.equals("setup"))) {
      if (scroll != null) scrollPosition = scroll.getScrollY();
      build();
    }
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getOnBackInvokedDispatcher()
        .registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
    settings = new KeyboardSettings(this);
    regular =
        new Typeface.Builder(getAssets(), "fonts/Inter.ttf")
            .setFontVariationSettings("'wght' 400")
            .build();
    medium =
        new Typeface.Builder(getAssets(), "fonts/Inter.ttf")
            .setFontVariationSettings("'wght' 500")
            .build();
    if (state != null) {
      screen = state.getString("screen", "test");
      tab = state.getString("tab", "test");
      scrollPosition = state.getInt("scroll", 0);
    }
    build();
  }

  @Override
  public void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    state.putString("screen", screen);
    state.putString("tab", tab);
    state.putInt("scroll", scroll.getScrollY());
  }

  private void navigateBack() {
    if (!screen.equals(tab)) open(tab);
    else if (!tab.equals("test")) show("test");
    else finish();
  }

  private int dp(float value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable shape(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    if (color == CARD) {
      // Frosted card: a soft highlight at the top and a faint one-pixel edge.
      d.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
      d.setColors(new int[] {style.card, style.cardLow});
      d.setStroke(Math.max(1, dp(1)), style.edge);
    } else d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private android.graphics.drawable.Drawable press(int color, int radius) {
    return new RippleDrawable(
        ColorStateList.valueOf(RIPPLE), shape(color, radius), shape(0xffffffff, radius));
  }

  private LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  private TextView text(String value, int size, int color, boolean strong) {
    TextView v = new TextView(this);
    v.setText(value);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setTypeface(strong ? medium : regular);
    v.setIncludeFontPadding(false);
    v.setLineSpacing(dp(3), 1);
    return v;
  }

  private void addText(
      LinearLayout parent, String value, int size, int color, boolean strong, int top, int bottom) {
    TextView v = text(value, size, color, strong);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, dp(top), 0, dp(bottom));
    parent.addView(v, lp);
  }

  private void open(String page) {
    screen = page;
    scrollPosition = 0;
    build();
  }

  private void palette() {
    style = AppStyle.of(settings.text("app_theme", "dusk"));
    dark = true;
    INK = style.ink;
    SECONDARY = style.secondary;
    GROUND = style.ground;
    RULE = 0x1affffff;
    ACCENT = style.accent;
    CARD = 0xff1a1c24;
    RAISED = 0x33ffffff;
    TRACK = style.track;
    RIPPLE = 0x2affffff;
  }

  /** The one place the version comes from is build.gradle. */
  private String versionName() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (android.content.pm.PackageManager.NameNotFoundException e) {
      return "";
    }
  }

  private void build() {
    palette();
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
    getWindow().setFormat(PixelFormat.TRANSLUCENT);
    getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    LinearLayout shell = column();
    shell.setBackground(style.backdrop());
    setContentView(shell);
    shell.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          android.graphics.Insets bars =
              insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                  | WindowInsets.Type.ime());
          shell.setPadding(bars.left, bars.top, bars.right, bars.bottom);
          return insets;
        });
    shell.requestApplyInsets();
    WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
    if (controller != null)
      controller.setSystemBarsAppearance(
          0,
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
              | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    LinearLayout toolbar = new LinearLayout(this);
    toolbar.setGravity(Gravity.CENTER_VERTICAL);
    toolbar.setPadding(dp(20), 0, dp(20), 0);
    shell.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(60)));
    if (!screen.equals(tab)) {
      Icon back = new Icon("back");
      back.setContentDescription(getString(R.string.back_settings));
      back.setBackground(press(0, 8));
      toolbar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(48)));
      back.setOnClickListener(v -> navigateBack());
    } else {
      Icon wolf = new Icon("wolf");
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
      lp.setMarginEnd(dp(12));
      toolbar.addView(wolf, lp);
    }
    TextView brand = text(getString(R.string.ime_name).toUpperCase(java.util.Locale.ROOT), 16, INK, true);
    brand.setLetterSpacing(.04f);
    moonGlow(brand);
    toolbar.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
    TextView version = text(versionName(), 12, SECONDARY, false);
    version.setPadding(dp(10), dp(5), dp(10), dp(5));
    version.setBackground(shape(CARD, 8));
    toolbar.addView(version);
    scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(false);
    scroll.setVerticalScrollBarEnabled(false);
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    content = column();
    content.setPadding(dp(16), dp(8), dp(16), dp(32));
    scroll.addView(content);
    navigation(shell);
    switch (screen) {
      case "look":
        look();
        break;
      case "keys":
        keys();
        break;
      case "system":
        system();
        break;
      case "setup":
        setup();
        break;
      case "language":
        language();
        break;
      case "timing":
        timings();
        break;
      case "correction":
        correction();
        break;
      case "typing":
        typing();
        break;
      case "dictation":
        dictation();
        break;
      case "appearance":
        appearance();
        break;
      case "emoji":
        emoji();
        break;
      case "pending":
        pending();
        break;
      case "maintenance":
        maintenance();
        break;
      default:
        test();
    }
    scroll.post(() -> scroll.scrollTo(0, scrollPosition));
  }

  private void heading(String title, String description) {
    addText(content, title, 28, INK, true, 4, 12);
    moonGlow((TextView) content.getChildAt(content.getChildCount() - 1));
    if (!description.isEmpty()) addText(content, description, 14, SECONDARY, false, 0, 24);
  }

  private void section(String title) {
    addText(content, title, 14, SECONDARY, true, 24, 12);
    group = column();
    group.setBackground(shape(CARD, 12));
    group.setPadding(dp(16), 0, dp(16), 0);
    content.addView(group);
  }

  private void divider() {
    if (group.getChildCount() > 0) {
      View line = new View(this);
      line.setBackgroundColor(RULE);
      group.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
    }
  }

  private void row(
      String title, String value, String description, Runnable action, boolean destructive) {
    divider();
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(16), 0, dp(16));
    row.setMinimumHeight(dp(64));
    row.setBackground(press(0, 6));
    group.addView(row);
    LinearLayout labels = column();
    row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    addText(labels, title, 16, destructive ? 0xffb4232b : INK, false, 0, 0);
    if (!description.isEmpty()) addText(labels, description, 13, SECONDARY, false, 6, 0);
    if (!value.isEmpty()) {
      TextView detail = text(value, 14, SECONDARY, false);
      detail.setPadding(dp(12), 0, dp(12), 0);
      detail.setGravity(Gravity.END);
      row.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
    }
    if (action != null) {
      Icon chevron = new Icon("chevron");
      row.addView(chevron, new LinearLayout.LayoutParams(dp(12), dp(20)));
      row.setOnClickListener(v -> action.run());
      row.setFocusable(true);
    }
  }

  private void note(String value) {
    addText(content, value, 13, SECONDARY, false, 12, 0);
  }

  private void show(String page) {
    tab = page;
    open(page);
  }

  private void navigation(LinearLayout shell) {
    LinearLayout bar = new LinearLayout(this);
    bar.setBackgroundColor(style.bar);
    bar.setPadding(dp(8), dp(6), dp(8), dp(6));
    String[] pages = {"test", "look", "keys", "system"};
    int[] labels = {R.string.tab_test, R.string.look, R.string.typing, R.string.tab_system};
    for (int i = 0; i < pages.length; i++) {
      String page = pages[i];
      boolean on = tab.equals(page);
      LinearLayout item = column();
      item.setGravity(Gravity.CENTER_HORIZONTAL);
      item.setPadding(0, dp(6), 0, dp(6));
      item.setBackground(press(on ? ACCENT & 0x00ffffff | 0x2e000000 : 0, 16));
      Icon icon = new Icon(page);
      icon.tint = on ? ACCENT : SECONDARY;
      item.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
      TextView label = text(getString(labels[i]), 11, on ? ACCENT : SECONDARY, on);
      label.setPadding(0, dp(4), 0, 0);
      item.addView(label, new LinearLayout.LayoutParams(-2, -2));
      item.setContentDescription(getString(labels[i]));
      item.setSelected(on);
      item.setFocusable(true);
      item.setOnClickListener(v -> show(page));
      bar.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }
    shell.addView(bar, new LinearLayout.LayoutParams(-1, -2));
  }

  private String themeName(String id) {
    int[] names = {R.string.follow_system, R.string.light, R.string.dark, R.string.theme_oled,
        R.string.theme_glass, R.string.theme_material, R.string.theme_eink,
        R.string.theme_duskwolf, R.string.theme_duskwolfglass, R.string.theme_femboy,
        R.string.theme_kawaii, R.string.theme_crimson, R.string.theme_phosphor,
        R.string.theme_graffiti, R.string.theme_obsidian, R.string.theme_deadsignal};
    int i = java.util.Arrays.asList(KeyboardSettings.THEMES).indexOf(id);
    return getString(names[Math.max(0, i)]);
  }

  private LinearLayout card(LinearLayout parent, int bottom) {
    LinearLayout card = column();
    card.setBackground(shape(CARD, 18));
    card.setPadding(dp(14), dp(14), dp(14), dp(14));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, 0, 0, dp(bottom));
    parent.addView(card, lp);
    return card;
  }

  private LinearLayout tile(LinearLayout pair, String title, String value, Runnable action) {
    LinearLayout tile = column();
    tile.setBackground(shape(CARD, 18));
    tile.setPadding(dp(14), dp(14), dp(14), dp(14));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
    lp.setMargins(dp(5), dp(5), dp(5), dp(5));
    pair.addView(tile, lp);
    addText(tile, title, 15, INK, true, 0, 4);
    addText(tile, value, 12, SECONDARY, false, 0, 10);
    if (action != null) {
      tile.setFocusable(true);
      tile.setOnClickListener(v -> action.run());
    }
    return tile;
  }

  private LinearLayout pair() {
    LinearLayout pair = new LinearLayout(this);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(132));
    lp.setMargins(-dp(5), 0, -dp(5), 0);
    content.addView(pair, lp);
    return pair;
  }

  private void test() {
    String theme = settings.text("theme", "system");
    LinearLayout sandbox = card(content, 6);
    addText(sandbox, getString(R.string.try_keyboard), 16, INK, true, 0, 10);
    ThemePreview preview = new ThemePreview(this, theme);
    preview.setContentDescription(themeName(theme));
    sandbox.addView(preview, new LinearLayout.LayoutParams(-1, dp(96)));
    EditText input = new EditText(this);
    input.setHint(R.string.type_to_test);
    input.setTextSize(15);
    input.setTextColor(INK);
    input.setHintTextColor(SECONDARY);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.setMinLines(2);
    input.setGravity(Gravity.TOP);
    input.setPadding(dp(14), dp(12), dp(14), dp(12));
    GradientDrawable field = shape(0x26ffffff, 12);
    field.setStroke(Math.max(1, dp(1)), 0x2effffff);
    input.setBackground(field);
    LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
    ip.setMargins(0, dp(12), 0, dp(10));
    sandbox.addView(input, ip);
    addText(sandbox, (selected() ? "\u2713 " + getString(R.string.active) + " \u00b7 " : "")
        + settings.current().name() + " \u00b7 " + settings.layout(), 12, SECONDARY, false, 0, 0);

    LinearLayout first = pair();
    LinearLayout themeTile = tile(first, getString(R.string.theme), themeName(theme), () -> show("look"));
    themeTile.addView(new ThemePreview(this, theme), new LinearLayout.LayoutParams(-1, dp(48)));
    LinearLayout layoutTile = tile(first, getString(R.string.layout),
        settings.current().name() + " \u00b7 " + settings.layout(), () -> open("language"));
    addText(layoutTile, settings.layout(), 20, ACCENT, true, 8, 0);
    LinearLayout second = pair();
    boolean haptic = settings.enabled("haptic", true);
    LinearLayout hapticTile = tile(second, getString(R.string.vibration),
        getString(R.string.feedback), () -> open("appearance"));
    Switch control = new Switch(this);
    control.setShowText(false);
    control.setChecked(haptic);
    control.setContentDescription(getString(R.string.vibration));
    control.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
    control.setTrackTintList(new ColorStateList(
        new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
        new int[] {TRACK, 0xff45474d}));
    control.setOnCheckedChangeListener(
        (button, value) -> settings.prefs.edit().putBoolean("haptic", value).apply());
    hapticTile.addView(control, new LinearLayout.LayoutParams(dp(52), dp(40)));
    int height = settings.number("height", 100);
    LinearLayout heightTile = tile(second, getString(R.string.height), height + "%", null);
    SeekBar slider = new SeekBar(this);
    slider.setMin(75);
    slider.setMax(115);
    slider.setProgress(height);
    slider.setContentDescription(getString(R.string.height));
    slider.setProgressTintList(ColorStateList.valueOf(ACCENT));
    slider.setThumbTintList(ColorStateList.valueOf(ACCENT));
    TextView shown = (TextView) heightTile.getChildAt(1);
    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onStartTrackingTouch(SeekBar s) {}

      public void onStopTrackingTouch(SeekBar s) {}

      public void onProgressChanged(SeekBar s, int value, boolean user) {
        shown.setText(value + "%");
        if (user) settings.prefs.edit().putInt("height", value).apply();
      }
    });
    heightTile.addView(slider, new LinearLayout.LayoutParams(-1, dp(40)));

    section(getString(R.string.usage));
    row(getString(R.string.enable_keyboard),
        selected() ? getString(R.string.active) : getString(R.string.setup), "",
        () -> open("setup"), false);
    note(selected() ? getString(R.string.keyboard_active) : getString(R.string.keyboard_activate));
  }

  private void themes(String title, String[] ids) {
    addText(content, title, 14, ACCENT, true, 16, 10);
    String current = settings.text("theme", "system");
    LinearLayout pair = null;
    for (int i = 0; i < ids.length; i++) {
      if (i % 2 == 0) {
        pair = new LinearLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(-dp(5), 0, -dp(5), 0);
        content.addView(pair, lp);
      }
      String id = ids[i];
      LinearLayout cell = column();
      cell.setPadding(dp(5), dp(5), dp(5), dp(5));
      ThemePreview preview = new ThemePreview(this, id);
      preview.choose(id.equals(current));
      cell.addView(preview, new LinearLayout.LayoutParams(-1, dp(72)));
      TextView name = text(themeName(id), 12, id.equals(current) ? ACCENT : INK, false);
      name.setPadding(dp(4), dp(6), 0, dp(4));
      cell.addView(name);
      cell.setContentDescription(themeName(id));
      cell.setSelected(id.equals(current));
      cell.setFocusable(true);
      cell.setOnClickListener(v -> {
        settings.prefs.edit().putString("theme", id).apply();
        scrollPosition = scroll.getScrollY();
        build();
      });
      pair.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }
    if (ids.length % 2 == 1) pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
  }

  /** Silvermoon's white text shines a little. */
  private void moonGlow(TextView view) {
    if (style.id.equals("silvermoon")) view.setShadowLayer(dp(8), 0, 0, 0xb0dfe8ff);
  }

  private void appThemes() {
    addText(content, getString(R.string.app_theme), 14, ACCENT, true, 4, 10);
    LinearLayout row = new LinearLayout(this);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(-dp(3), 0, -dp(3), 0);
    content.addView(row, lp);
    for (String id : AppStyle.IDS) {
      boolean on = id.equals(style.id);
      LinearLayout cell = column();
      cell.setGravity(Gravity.CENTER_HORIZONTAL);
      cell.setPadding(dp(3), 0, dp(3), 0);
      AppStyle option = AppStyle.of(id);
      View swatch = new View(this);
      swatch.setBackground(option.backdrop());
      GradientDrawable ring = new GradientDrawable();
      ring.setStroke(dp(on ? 2 : 1), on ? option.accent : 0x33ffffff);
      swatch.setForeground(ring);
      cell.addView(swatch, new LinearLayout.LayoutParams(-1, dp(96)));
      TextView name = text(AppStyle.name(id), 11, on ? ACCENT : INK, on);
      name.setGravity(Gravity.CENTER_HORIZONTAL);
      name.setPadding(0, dp(6), 0, dp(4));
      cell.addView(name, new LinearLayout.LayoutParams(-1, -2));
      cell.setContentDescription(AppStyle.name(id));
      cell.setSelected(on);
      cell.setFocusable(true);
      cell.setOnClickListener(v -> {
        settings.prefs.edit().putString("app_theme", id).apply();
        scrollPosition = scroll.getScrollY();
        build();
      });
      row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }
  }

  private void look() {
    heading(getString(R.string.look), "");
    appThemes();
    themes(getString(R.string.theme_basic), KeyboardSettings.BASIC_THEMES);
    themes(getString(R.string.theme_signature), KeyboardSettings.SIGNATURE_THEMES);
    section(getString(R.string.keyboard));
    row(getString(R.string.appearance_feedback), "", getString(R.string.appearance_summary),
        () -> open("appearance"), false);
    choice(getString(R.string.bottom_corners), "bottom_corners",
        new String[] {getString(R.string.corners_fit), getString(R.string.corners_slight),
            getString(R.string.corners_round)},
        new String[] {"fit", "slight", "round"}, "fit", true);
    toggle(getString(R.string.key_shadows), "shadows", true);
    toggle(getString(R.string.animations), "animations", true);
    toggle(getString(R.string.key_hints), "key_hints", false);
    toggle(getString(R.string.high_refresh), "high_refresh", true);
    row("Emoji", "", getString(R.string.emoji_summary), () -> open("emoji"), false);
  }

  private void keys() {
    heading(getString(R.string.typing), "");
    section(getString(R.string.typing));
    row(getString(R.string.languages_layout), settings.current().name(), "",
        () -> open("language"), false);
    row(getString(R.string.correction), getString(R.string.offline),
        getString(R.string.correction_summary), () -> open("correction"), false);
    row(getString(R.string.typing_comfort), "", getString(R.string.typing_summary),
        () -> open("typing"), false);
    row(getString(R.string.dictation),
        !settings.enabled("dictation", true) ? getString(R.string.off)
            : microphone() ? "Google" : getString(R.string.permission_needed),
        getString(R.string.dictation_summary), () -> open("dictation"), false);
    row(getString(R.string.timings), settings.number("long_press", 360) + " ms",
        getString(R.string.timing_summary), () -> open("timing"), false);
  }

  private void system() {
    heading(getString(R.string.tab_system), "");
    section(getString(R.string.application));
    row(getString(R.string.enable_keyboard),
        selected() ? getString(R.string.active) : getString(R.string.setup), "",
        () -> open("setup"), false);
    row(getString(R.string.privacy_title), "", getString(R.string.privacy_short),
        () -> startActivity(new Intent(this, PrivacyActivity.class)), false);
    row(getString(R.string.development), "", getString(R.string.development_summary),
        () -> open("pending"), false);
    row(getString(R.string.maintenance), "", getString(R.string.maintenance_summary),
        () -> open("maintenance"), false);
    note(getString(R.string.autosaved));
  }

  private void language() {
    heading(getString(R.string.languages_layout), getString(R.string.language_intro));
    section(getString(R.string.interface_language));
    interfaceLanguage();
    section(getString(R.string.language));
    choice(getString(R.string.active_language), "language", languageNames(), languageCodes(),
        settings.language(), true);
    row(getString(R.string.enabled_languages), enabledLanguageNames(), "", this::enabledLanguages, false);
    note(getString(R.string.language_cycle_note));
    java.util.List<String> names = new java.util.ArrayList<>(), codes = new java.util.ArrayList<>();
    names.add(getString(R.string.off));
    codes.add("");
    for (Languages.Language language : Languages.ALL)
      if (language.hasWordList()) {
        names.add(language.name());
        codes.add(language.code());
      }
    choice(getString(R.string.second_language), "second_language", names.toArray(new String[0]),
        codes.toArray(new String[0]), "", true);
    note(getString(R.string.second_language_note));
    section(settings.current().name());
    String[] layouts = settings.current().layouts().toArray(new String[0]);
    choice(getString(R.string.layout), "layout_" + settings.language(), layouts, layouts,
        settings.layout(), false);
    note(getString(R.string.dictionary_switch));
  }

  private String[] languageNames() {
    return Languages.ALL.stream().map(Languages.Language::name).toArray(String[]::new);
  }

  private String[] languageCodes() {
    return Languages.ALL.stream().map(Languages.Language::code).toArray(String[]::new);
  }

  private String enabledLanguageNames() {
    return String.join(", ", settings.languages().stream().map(code -> Languages.get(code).name()).collect(java.util.stream.Collectors.toList()));
  }

  private void enabledLanguages() {
    boolean[] checked = new boolean[Languages.ALL.size()];
    for (int i = 0; i < checked.length; i++) checked[i] = settings.languages().contains(Languages.ALL.get(i).code());
    AlertDialog dialog = new AlertDialog.Builder(this)
        .setTitle(R.string.enabled_languages)
        .setMultiChoiceItems(languageNames(), checked, (d, which, value) -> checked[which] = value)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(R.string.save, null).create();
    dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
      java.util.List<String> codes = new java.util.ArrayList<>();
      for (int i = 0; i < checked.length; i++) if (checked[i]) codes.add(Languages.ALL.get(i).code());
      if (codes.isEmpty()) {
        Toast.makeText(this, R.string.select_one_language, Toast.LENGTH_SHORT).show();
        return;
      }
      settings.setLanguages(codes);
      dialog.dismiss();
      build();
    }));
    dialog.show();
  }

  private void interfaceLanguage() {
    LocaleManager manager = getSystemService(LocaleManager.class);
    android.os.LocaleList selected = manager.getApplicationLocales();
    java.util.List<String> names = new java.util.ArrayList<>();
    names.add(getString(R.string.follow_system));
    names.addAll(Languages.INTERFACE.stream().map(Languages.Language::name).collect(java.util.stream.Collectors.toList()));
    int current = 0;
    if (!selected.isEmpty()) {
      Languages.Language language = Languages.forLocale(selected.get(0).toLanguageTag());
      if (Languages.INTERFACE.contains(language)) current = Languages.ALL.indexOf(language) + 1;
    }
    final int chosen = current;
    row(getString(R.string.interface_language), names.get(current), "", () ->
        new AlertDialog.Builder(this).setTitle(R.string.interface_language)
            .setSingleChoiceItems(names.toArray(new String[0]), chosen, (dialog, which) -> {
              dialog.dismiss();
              String tag = which == 0 ? "" : Languages.ALL.get(which - 1).speech();
              manager.setApplicationLocales(android.os.LocaleList.forLanguageTags(tag));
            }).setNegativeButton(R.string.cancel, null).show(), false);
  }

  private void correction() {
    heading(getString(R.string.correction), getString(R.string.correction_intro));
    section(getString(R.string.suggestion_strip));
    toggle(getString(R.string.show_suggestions), "suggestions", true);
    toggle(getString(R.string.offer_clipboard), "clipboard_suggest", false);
    note(
        getString(R.string.suggestions_note));
    section(getString(R.string.autocorrection));
    toggle(getString(R.string.conservative_correction), "autocorrect", true);
    note(
        getString(R.string.correction_note));
  }

  private void typing() {
    heading(getString(R.string.typing_comfort), getString(R.string.typing_intro));
    section(getString(R.string.text));
    toggle(getString(R.string.auto_caps), "auto_caps", true);
    toggle(getString(R.string.double_space), "double_space", true);
    toggle(getString(R.string.swipe_typing), "swipe", true);
    toggle(getString(R.string.key_shadows), "shadows", true);
    toggle(getString(R.string.animations), "animations", true);
    toggle(getString(R.string.number_row), "number_row", false);
    toggle(getString(R.string.split_keyboard), "split", false);
    toggle(getString(R.string.next_word), "predictions", true);
    toggle(getString(R.string.strong_correct), "strong_correct", true);
    toggle(getString(R.string.symbol_hold), "symbol_hold", true);
    toggle(getString(R.string.key_hints), "key_hints", false);
    toggle(getString(R.string.high_refresh), "high_refresh", true);
    row(getString(R.string.my_words), "", getString(R.string.my_words_hint), this::editWords, false);
    toggle(getString(R.string.learn_words), "learn_words", true);
    row(getString(R.string.forget_learned), "", "", this::forgetLearned, false);
    toggle(getString(R.string.clipboard_history), "clipboard_history", true);
    note(getString(R.string.clipboard_history_note));
    section(getString(R.string.text));
    toggle(getString(R.string.autocomplete), "autocomplete", true);
    toggle(getString(R.string.clear_sensitive), "clear_sensitive", true);
    toggle(getString(R.string.auto_replace), "auto_replace", true);
    row(getString(R.string.replacements), "", getString(R.string.replacements_hint), this::editReplacements, false);
    section(getString(R.string.keys));
    toggle(getString(R.string.key_preview), "key_preview", true);
    note(
        getString(R.string.typing_note));
  }

  private boolean microphone() {
    return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
        == android.content.pm.PackageManager.PERMISSION_GRANTED;
  }

  private void dictation() {
    heading(getString(R.string.dictation), getString(R.string.dictation_intro));
    section(getString(R.string.speech_recognition));
    toggle(getString(R.string.microphone_dictation), "dictation", true);
    if (android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
      toggle(getString(R.string.offline_dictation), "offline_dictation", false);
      note(getString(R.string.offline_dictation_note));
    }
    row(
        getString(R.string.microphone_permission),
        microphone() ? getString(R.string.granted) : getString(R.string.grant),
        "",
        microphone() ? null : () -> requestPermissions(
            new String[] {android.Manifest.permission.RECORD_AUDIO}, 31),
        false);
    row(getString(R.string.speech_approval),
        settings.enabled(MicPermissionActivity.CONSENT_KEY, false) ? getString(R.string.approved) : getString(R.string.unapproved),
        getString(R.string.revoke_approval),
        () -> {
          settings.prefs.edit().remove(MicPermissionActivity.CONSENT_KEY).apply();
          build();
        }, false);
    row(
        getString(R.string.recognizer),
        Dictation.available(this)
            ? Dictation.providerName(this)
            : getString(R.string.not_installed),
        getString(R.string.external_service),
        () -> Dictation.openSettings(this),
        false);
    note(
        getString(R.string.dictation_note));
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    build();
  }

  private void timings() {
    heading(getString(R.string.timings), getString(R.string.timing_intro));
    section(getString(R.string.hold));
    timing(
        getString(R.string.accent_picker),
        "long_press",
        360,
        150,
        1200,
        "ms",
        getString(R.string.accent_delay_note));
    timing(
        getString(R.string.delete_delay),
        "delete_delay",
        380,
        150,
        1500,
        "ms",
        getString(R.string.delete_delay_note));
    timing(
        getString(R.string.delete_repeat), "delete_repeat", 65, 30, 300, "ms", getString(R.string.delete_repeat_note));
    section("Shift");
    timing(
        getString(R.string.double_shift),
        "shift_double",
        330,
        150,
        800,
        "ms",
        getString(R.string.shift_delay_note));
    note(getString(R.string.instant_keys));
  }

  private void forgetLearned() {
    android.content.SharedPreferences.Editor edit = settings.prefs.edit();
    for (String key : settings.prefs.getAll().keySet())
      if (key.startsWith("learned_")) edit.remove(key);
    edit.apply();
    Toast.makeText(this, R.string.learned_forgotten, Toast.LENGTH_SHORT).show();
  }

  private void editWords() {
    editLines(R.string.my_words, R.string.my_words_hint, "my_words", "Khaemeron");
  }

  private void editReplacements() {
    editLines(R.string.replacements, R.string.replacements_hint, "replacements", "omw=On my way!");
  }

  private void editLines(int title, int message, String key, String example) {
    android.widget.EditText input = new android.widget.EditText(this);
    input.setMinLines(5);
    input.setGravity(Gravity.TOP);
    input.setHint(example);
    input.setText(settings.text(key, ""));
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setView(input)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok, (d, w) ->
            settings.prefs.edit().putString(key, input.getText().toString()).apply())
        .show();
  }

  private void appearance() {
    heading(getString(R.string.appearance), getString(R.string.appearance_intro));
    section(getString(R.string.keyboard));
    timing(getString(R.string.height), "height", 100, 75, 115, "%", getString(R.string.height_note));
    row(getString(R.string.theme), themeName(settings.text("theme", "system")), "",
        () -> show("look"), false);
    choice(getString(R.string.one_handed), "one_handed",
        new String[] {getString(R.string.off), getString(R.string.left), getString(R.string.right)},
        new String[] {"off", "left", "right"}, "off", false);
    section(getString(R.string.feedback));
    timing(getString(R.string.sound_volume), "sound_volume", 30, 1, 100, "%", getString(R.string.key_sound));
    toggle(getString(R.string.vibration), "haptic", true);
    choice(getString(R.string.haptic_strength), "haptic_strength",
        new String[] {getString(R.string.system_default), getString(R.string.strength_light),
            getString(R.string.strength_medium), getString(R.string.strength_strong)},
        new String[] {"system", "light", "medium", "strong"}, "system", false);
    choice(getString(R.string.sound_profile), "sound_profile",
        new String[] {getString(R.string.system_default), getString(R.string.sound_pop),
            getString(R.string.sound_click), getString(R.string.sound_wood),
            getString(R.string.sound_squeak)},
        new String[] {"system", "pop", "click", "wood", "squeak"}, "system", false);
    toggle(getString(R.string.key_sound), "sound", false);
    note(getString(R.string.feedback_note));
  }

  private void emoji() {
    heading("Emoji", getString(R.string.emoji_intro));
    section(getString(R.string.emoji_panel));
    toggle(getString(R.string.emoji_button), "emoji", true);
    toggle(getString(R.string.emoji_return), "emoji_return", false);
    choice(
        getString(R.string.skin_tone),
        "skin",
        new String[] {getString(R.string.skin_default), getString(R.string.light), getString(R.string.medium_light), getString(R.string.medium), getString(R.string.medium_dark), getString(R.string.dark)},
        new String[] {"", "🏻", "🏼", "🏽", "🏾", "🏿"},
        "",
        false);
    section(getString(R.string.search));
    row(
        getString(R.string.open_emoji),
        "",
        getString(R.string.categories_recent),
        () ->
            EmojiPanel.show(
                this,
                settings,
                value -> Toast.makeText(this, getString(R.string.selected_prefix) + value, Toast.LENGTH_SHORT).show()),
        false);
    note(getString(R.string.emoji_count, EmojiCatalog.get(this).count(), EmojiCatalog.get(this).version));
    section(getString(R.string.emoji_display));
    row(
        getString(R.string.emoji_font),
        new java.io.File(getFilesDir(), "emoji-font.ttf").exists() ? getString(R.string.custom) : getString(R.string.system),
        getString(R.string.import_font_note),
        this::fontOptions,
        false);
  }

  private void pending() {
    heading(getString(R.string.development), getString(R.string.pending_intro));
    section(getString(R.string.languages_layout));
    row("日本語", "", getString(R.string.kanji_note), null, false);
    row("Norsk · Suomi · Íslenska", "", getString(R.string.nordic_note), null, false);
  }

  private void maintenance() {
    heading(getString(R.string.maintenance), getString(R.string.maintenance_intro));
    section(getString(R.string.history));
    row(
        getString(R.string.clear_recent),
        "",
        getString(R.string.clear_recent_note),
        () ->
            confirm(
                getString(R.string.clear_recent_title),
                getString(R.string.clear_recent_message),
                () -> {
                  settings.prefs.edit().remove("emoji_recent").apply();
                  Toast.makeText(this, getString(R.string.recent_cleared), Toast.LENGTH_SHORT).show();
                }),
        false);
    section(getString(R.string.licenses));
    row(getString(R.string.open_source_licenses), "GPL-3.0", getString(R.string.licenses_note),
        () -> startActivity(new Intent(this, LicensesActivity.class)), false);
    section(getString(R.string.defaults));
    row(
        getString(R.string.reset_all),
        "",
        getString(R.string.reset_all_note),
        () ->
            confirm(
                getString(R.string.reset_all_title),
                getString(R.string.reset_all_message),
                () -> {
                  settings.prefs.edit().clear().apply();
                  getSystemService(LocaleManager.class).setApplicationLocales(android.os.LocaleList.getEmptyLocaleList());
                  build();
                }),
        true);
    note(
        getString(R.string.version_privacy, versionName()));
  }

  private boolean selected() {
    return new android.content.ComponentName(this, KeyboardService.class).flattenToShortString()
        .equals(
            android.provider.Settings.Secure.getString(
                getContentResolver(), android.provider.Settings.Secure.DEFAULT_INPUT_METHOD));
  }

  private void setup() {
    heading(getString(R.string.enable_keyboard), getString(R.string.setup_intro));
    note(getString(R.string.setup_warning));
    row(getString(R.string.privacy_title), "", getString(R.string.privacy_link_note),
        () -> startActivity(new Intent(this, PrivacyActivity.class)), false);
    section(getString(R.string.setup));
    row(
        getString(R.string.setup_step_enable),
        "",
        getString(R.string.setup_step_note),
        () -> startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)),
        false);
    row(
        getString(R.string.setup_step_select),
        selected() ? getString(R.string.active) : "",
        "",
        () ->
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .showInputMethodPicker(),
        false);
    section(getString(R.string.try_it));
    row(
        getString(R.string.typing_editing),
        "",
        getString(R.string.typing_fields),
        () -> startActivity(new Intent(this, TypingActivity.class)),
        false);
    row(
        getString(R.string.visual_preview),
        "",
        getString(R.string.keyboard_preview),
        () -> startActivity(new Intent(this, MainActivity.class).putExtra("preview", "letters")),
        false);
    note(
        getString(R.string.setup_note));
  }

  private void fontOptions() {
    new AlertDialog.Builder(this)
        .setTitle(getString(R.string.emoji_display))
        .setItems(
            new String[] {getString(R.string.import_font), getString(R.string.system_font)},
            (d, which) -> {
              if (which == 0) {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.setType("*/*");
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(pick, 24);
              } else {
                java.io.File file = new java.io.File(getFilesDir(), "emoji-font.ttf");
                if (file.exists()) file.delete();
                settings
                    .prefs
                    .edit()
                    .putLong("emoji_font_changed", System.currentTimeMillis())
                    .apply();
                build();
              }
            })
        .setNegativeButton(getString(R.string.cancel), null)
        .show();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 24 || result != RESULT_OK || data == null || data.getData() == null) return;
    java.io.File temp = new java.io.File(getFilesDir(), "emoji-font-import.tmp");
    try (java.io.InputStream in = getContentResolver().openInputStream(data.getData());
        java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
      byte[] buffer = new byte[16384];
      int count, total = 0;
      while ((count = in.read(buffer)) != -1) {
        total += count;
        if (total > 64 * 1024 * 1024)
          throw new java.io.IOException(getString(R.string.font_size_error));
        out.write(buffer, 0, count);
      }
      out.flush();
      new Typeface.Builder(temp).build();
      java.nio.file.Files.move(
          temp.toPath(),
          new java.io.File(getFilesDir(), "emoji-font.ttf").toPath(),
          java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      settings.prefs.edit().putLong("emoji_font_changed", System.currentTimeMillis()).apply();
      Toast.makeText(this, getString(R.string.font_imported), Toast.LENGTH_SHORT).show();
      build();
    } catch (Exception ex) {
      temp.delete();
      Toast.makeText(this, getString(R.string.font_failed), Toast.LENGTH_LONG).show();
    }
  }

  private void confirm(String title, String message, Runnable action) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton(getString(R.string.cancel), null)
        .setPositiveButton(
            title.equals(getString(R.string.reset_all_title)) ? getString(R.string.reset) : getString(R.string.delete), (d, w) -> action.run())
        .show();
  }

  private void choice(
      String title, String key, String[] names, String[] values, String fallback, boolean rebuild) {
    String selected = settings.text(key, fallback);
    int found = 0;
    for (int i = 0; i < values.length; i++) if (values[i].equals(selected)) found = i;
    final int current = found;
    row(
        title,
        names[current],
        "",
        () ->
            new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(
                    names,
                    current,
                    (dialog, which) -> {
                      if (key.equals("language")) settings.setLanguage(values[which]);
                      else settings.prefs.edit().putString(key, values[which]).apply();
                      dialog.dismiss();
                      scrollPosition = scroll.getScrollY();
                      build();
                    })
                .setNegativeButton(getString(R.string.cancel), null)
                .show(),
        false);
  }

  private void toggle(String title, String key, boolean fallback) {
    divider();
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(64));
    TextView label = text(title, 15, INK, false);
    label.setPadding(0, dp(16), dp(12), dp(16));
    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    Switch control = new Switch(this);
    control.setShowText(false);
    control.setChecked(settings.enabled(key, fallback));
    control.setContentDescription(title);
    control.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
    control.setTrackTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {TRACK, dark ? 0xff45474d : 0xffc9cbd1}));
    row.addView(control, new LinearLayout.LayoutParams(dp(52), dp(48)));
    group.addView(row);
    row.setOnClickListener(v -> control.setChecked(!control.isChecked()));
    control.setOnCheckedChangeListener(
        (button, value) -> settings.prefs.edit().putBoolean(key, value).apply());
  }

  private void timing(
      String title, String key, int fallback, int min, int max, String unit, String description) {
    divider();
    LinearLayout block = column();
    block.setPadding(0, dp(20), 0, dp(16));
    group.addView(block);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    block.addView(header);
    TextView name = text(title, 16, INK, true);
    header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
    EditText number = new EditText(this);
    number.setTextSize(16);
    number.setTypeface(medium);
    number.setTextColor(INK);
    number.setInputType(InputType.TYPE_CLASS_NUMBER);
    number.setSingleLine();
    number.setSelectAllOnFocus(true);
    number.setGravity(Gravity.CENTER);
    number.setFontFeatureSettings("tnum");
    number.setPadding(dp(8), 0, dp(8), 0);
    number.setBackground(shape(GROUND, 6));
    number.setText(String.valueOf(settings.number(key, fallback)));
    number.setContentDescription(title + " " + unit);
    header.addView(number, new LinearLayout.LayoutParams(dp(64), dp(44)));
    TextView suffix = text(unit, 13, SECONDARY, false);
    suffix.setPadding(dp(8), 0, 0, 0);
    header.addView(suffix, new LinearLayout.LayoutParams(dp(32), -2));
    addText(block, description, 13, SECONDARY, false, 8, 12);
    SeekBar slider = new SeekBar(this);
    slider.setMin(min);
    slider.setMax(max);
    slider.setProgress(settings.number(key, fallback));
    slider.setProgressTintList(ColorStateList.valueOf(INK));
    slider.setThumbTintList(ColorStateList.valueOf(INK));
    slider.setProgressBackgroundTintList(ColorStateList.valueOf(dark ? 0xff3a3c42 : 0xffdcdee3));
    slider.setContentDescription(title);
    block.addView(slider, new LinearLayout.LayoutParams(-1, dp(40)));
    LinearLayout footer = new LinearLayout(this);
    footer.setGravity(Gravity.CENTER_VERTICAL);
    block.addView(footer);
    TextView range = text(min + "–" + max + " " + unit, 12, SECONDARY, false);
    footer.addView(range, new LinearLayout.LayoutParams(0, -2, 1));
    TextView reset = text(getString(R.string.default_value), 12, SECONDARY, false);
    reset.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    reset.setMinHeight(dp(44));
    reset.setMinWidth(dp(80));
    reset.setBackground(press(0, 6));
    reset.setContentDescription(getString(R.string.default_accessibility, title, fallback, unit));
    footer.addView(reset);
    reset.setOnClickListener(v -> number.setText(String.valueOf(fallback)));
    slider.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar s) {}

          public void onStopTrackingTouch(SeekBar s) {}

          public void onProgressChanged(SeekBar s, int value, boolean user) {
            if (user) number.setText(String.valueOf(value));
          }
        });
    number.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int c) {}

          public void afterTextChanged(android.text.Editable e) {
            try {
              int value = Integer.parseInt(e.toString());
              if (value < min || value > max) {
                number.setError(min + "–" + max + " " + unit);
                return;
              }
              number.setError(null);
              settings.prefs.edit().putInt(key, value).apply();
              slider.setProgress(value);
            } catch (NumberFormatException ex) {
              number.setError(getString(R.string.enter_number));
            }
          }
        });
  }

  /** Consistent 1.7-unit outline family; the product mark uses its own keycap geometry. */
  private final class Icon extends View {
    private final String type;
    private final Paint pen = new Paint(3);
    int tint = SECONDARY;

    Icon(String type) {
      super(SettingsActivity.this);
      this.type = type;
      setImportantForAccessibility(
          type.equals("back")
              ? View.IMPORTANT_FOR_ACCESSIBILITY_YES
              : View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      if (type.equals("back")) setFocusable(true);
    }

    @Override
    protected void onDraw(Canvas c) {
      super.onDraw(c);
      float size = Math.min(getWidth(), getHeight());
      if (!type.equals("wolf")) size = Math.min(size, dp(24));
      c.save();
      c.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
      c.scale(size / 24, size / 24);
      pen.setColor(tint);
      pen.setStyle(Paint.Style.STROKE);
      pen.setStrokeWidth(1.7f);
      pen.setStrokeCap(Paint.Cap.ROUND);
      pen.setStrokeJoin(Paint.Join.ROUND);
      Path p = new Path();
      switch (type) {
        case "wolf" -> Skin.wolf(c, pen, 12, 13, 10);
        case "test" -> {
          c.drawRoundRect(2, 6, 22, 18, 3, 3, pen);
          for (int x = 6; x <= 18; x += 4) c.drawPoint(x, 10, pen);
          c.drawLine(8, 14, 16, 14, pen);
        }
        case "look" -> {
          c.drawCircle(12, 12, 9, pen);
          c.drawCircle(8, 10, 1, pen);
          c.drawCircle(12, 8, 1, pen);
          c.drawCircle(16, 10, 1, pen);
          c.drawCircle(14, 16, 2, pen);
        }
        case "keys" -> {
          p.moveTo(4, 19);
          p.lineTo(9, 5);
          p.lineTo(14, 19);
          p.moveTo(6, 14);
          p.lineTo(12, 14);
          p.moveTo(19, 6);
          p.lineTo(19, 19);
          c.drawPath(p, pen);
        }
        case "system" -> {
          c.drawCircle(12, 12, 3.5f, pen);
          c.drawCircle(12, 12, 7, pen);
          for (int i = 0; i < 8; i++) {
            c.drawLine(12, 2.5f, 12, 5, pen);
            c.rotate(45, 12, 12);
          }
        }
        default -> {
          if (type.equals("chevron")) {
            p.moveTo(9, 6);
            p.lineTo(15, 12);
            p.lineTo(9, 18);
          } else {
            p.moveTo(14, 6);
            p.lineTo(8, 12);
            p.lineTo(14, 18);
          }
          c.drawPath(p, pen);
        }
      }
      c.restore();
    }
  }
}
