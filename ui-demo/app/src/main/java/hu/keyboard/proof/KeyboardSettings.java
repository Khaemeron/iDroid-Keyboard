// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** Shared persistent configuration for settings and the keyboard preview. */
public final class KeyboardSettings {
  public final SharedPreferences prefs;
  private final Context context;
  // Set for a theme preview: the settings behave as if this theme were chosen.
  private String previewTheme;

  KeyboardSettings(Context context, String previewTheme) {
    this(context);
    this.previewTheme = previewTheme;
  }

  public KeyboardSettings(Context context) {
    this.context = context;
    prefs = context.getSharedPreferences("keyboard_settings_v1", Context.MODE_PRIVATE);
  }

  public int number(String key, int fallback) {
    return prefs.getInt(key, fallback);
  }

  public boolean enabled(String key, boolean fallback) {
    return prefs.getBoolean(key, fallback);
  }

  public String text(String key, String fallback) {
    if (previewTheme != null && key.equals("theme")) return previewTheme;
    return prefs.getString(key, fallback);
  }

  static final String[] BASIC_THEMES = {"system", "light", "dark", "oled", "glass", "material", "eink"};
  static final String[] SIGNATURE_THEMES = {"duskwolf", "duskwolfglass", "femboy", "kawaii",
      "crimson", "phosphor", "graffiti", "obsidian", "deadsignal"};
  static final String[] THEMES =
      java.util.stream.Stream.concat(java.util.Arrays.stream(BASIC_THEMES),
          java.util.Arrays.stream(SIGNATURE_THEMES)).toArray(String[]::new);

  /** The illustrated theme in use, or null for the plain ones. */
  Skin skin() {
    return Skin.of(text("theme", "system"));
  }

  /** Whether the chosen theme draws light ink on a dark board. */
  boolean dark() {
    if (skin() != null) return skin().dark;
    String theme = text("theme", "system");
    if (theme.equals("dark") || theme.equals("oled") || theme.equals("glass")
        || theme.equals("material")) return true;
    if (theme.equals("light") || theme.equals("eink")) return false;
    return (context.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
        == android.content.res.Configuration.UI_MODE_NIGHT_YES;
  }

  /** The board behind the keys; more transparent while the system blurs what is behind it. */
  int boardColor(boolean blurred) {
    if (text("theme", "system").equals("duskwolfglass")) return blurred ? 0x59101622 : 0xf0131a27;
    if (skin() != null) return skin().board;
    switch (text("theme", "system")) {
      case "oled":
        return 0xff000000;
      case "glass":
        return blurred ? 0x4d1c1c22 : 0xe6202024;
      case "eink":
        return 0xffffffff;
      case "material":
        return context.getColor(
            dark() ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_100);
      default:
        if (dark()) return blurred ? 0xcf333333 : 0xfc2c2c2c;
        return blurred ? 0xa6e3e3e5 : 0xf2e3e3e5;
    }
  }

  /** A theme's own key cap colour, or 0 to keep the standard light and dark caps. */
  int keyColor(boolean down) {
    if (skin() != null) return down ? skin().pressed : skin().key;
    switch (text("theme", "system")) {
      case "oled":
        return down ? 0xff2c2c30 : 0xff0b0b0c;
      case "glass":
        return down ? 0x66ffffff : 0x26ffffff;
      case "eink":
        return down ? 0xffbbbbbb : 0xffffffff;
      case "material":
        if (dark())
          return context.getColor(
              down ? android.R.color.system_neutral1_500 : android.R.color.system_neutral1_700);
        return context.getColor(
            down ? android.R.color.system_neutral1_200 : android.R.color.system_neutral1_10);
      default:
        return 0;
    }
  }

  /** Animations are off on E-ink and when the user turns them off. */
  boolean animate() {
    return enabled("animations", true) && !text("theme", "system").equals("eink");
  }

  boolean landscape() {
    return context.getResources().getConfiguration().orientation
        == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
  }

  /** Fine rim around each key for the themes that use one, or 0. */
  int rimColor() {
    if (skin() != null) return skin().rim;
    switch (text("theme", "system")) {
      case "oled":
        return 0xff3a3a3c;
      case "glass":
        return 0x55ffffff;
      case "eink":
        return 0xff000000;
      default:
        return 0;
    }
  }

  /** Moves to the next theme and returns its name. */
  String nextTheme() {
    int i = java.util.Arrays.asList(THEMES).indexOf(text("theme", "system"));
    String next = THEMES[(i + 1) % THEMES.length];
    prefs.edit().putString("theme", next).apply();
    return next;
  }

  /** The active typing language; the phone's language on first use when supported. */
  public String language() {
    String code = text("language", null);
    return code != null && Languages.get(code) != null ? code : fallbackLanguage();
  }

  private String fallbackLanguage() {
    android.os.LocaleList locales = context.getSystemService(android.app.LocaleManager.class).getSystemLocales();
    Languages.Language language = locales.isEmpty() ? null : Languages.forLocale(locales.get(0).toLanguageTag());
    return language == null ? "en" : language.code();
  }

  Languages.Language current() {
    return Languages.get(language());
  }

  /** Languages a long press on the space bar cycles through, in settings order; always includes the active one. */
  public List<String> languages() {
    List<String> result = new ArrayList<>();
    for (String code : text("languages", "").split(","))
      if (Languages.get(code) != null && !result.contains(code)) result.add(code);
    if (!result.contains(language())) result.add(0, language());
    return result;
  }

  /** Selecting a typing language also keeps it in the language cycle after later switches. */
  public void setLanguage(String code) {
    if (Languages.get(code) == null) throw new IllegalArgumentException("Unsupported language");
    List<String> enabled = languages();
    if (!enabled.contains(code)) enabled.add(code);
    prefs.edit().putString("languages", String.join(",", enabled)).putString("language", code).apply();
  }

  /** Persist a nonempty, deduplicated language cycle and keep its active language valid. */
  public void setLanguages(List<String> codes) {
    List<String> valid = new ArrayList<>();
    for (String code : codes)
      if (Languages.get(code) != null && !valid.contains(code)) valid.add(code);
    if (valid.isEmpty()) throw new IllegalArgumentException("Select at least one supported language");
    SharedPreferences.Editor edit = prefs.edit().putString("languages", String.join(",", valid));
    if (!valid.contains(language())) edit.putString("language", valid.get(0));
    edit.apply();
  }

  /** QWERTZ, QWERTY or AZERTY for the active language. */
  public String layout() {
    Languages.Language language = current();
    String chosen = text("layout_" + language.code(), language.layouts().get(0));
    return language.layouts().contains(chosen) ? chosen : language.layouts().get(0);
  }

  public boolean qwerty() {
    return layout().equals("QWERTY");
  }
}
