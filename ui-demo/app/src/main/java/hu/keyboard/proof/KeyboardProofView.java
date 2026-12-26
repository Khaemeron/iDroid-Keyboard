// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Native Canvas keyboard. Layouts are generated from row rules; labels use the Inter font. */
public final class KeyboardProofView extends View {
  private static final float W = 1179, H = 2556, PANEL_TOP = 1650;
  private static final int BOARD = Color.rgb(226, 227, 232);
  private static final Set<String> ICON_KEYS = Set.of("shift", "delete", "return", "space");
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Map<String, List<Key>> states = new HashMap<>();
  private final KeyboardSettings settings;
  private final android.content.SharedPreferences.OnSharedPreferenceChangeListener
      settingsListener = (prefs, key) -> post(this::refreshSettings);

  public interface Output {
    default void key(String value, int x, int y) {
      text(value);
    }

    void text(String value);

    void delete();

    void enter();

    void emoji();

    void settings();

    void next();

    void cursor(int direction);

    void popup(boolean shown);

    default void deleteWord() {
      delete();
    }

    /** A word traced across the letter keys. */
    default void swipe(String word) {}

    /** A suggestion strip slot was tapped; null pastes the offered clipboard text. */
    default void pick(String value) {}

    /** Re-reads the editor's capitalization after a held key that suppressed it. */
    default void shiftCheck() {}

    /** The microphone key: starts dictation, or stops the running one. */
    default void dictate() {}

    /** Holding the emoji key lists the other keyboards, like holding the iOS globe key. */
    default void keyboardPicker() {}

    default void undoDelete() {}

    /** A predicted next word, or another reading of the last swipe. */
    default void predict(String word) {}

    default void swipe(String word, List<String> others) {
      swipe(word);
    }

    default void holdMenu() {
      keyboardPicker();
    }
  }

  private Output output;
  private boolean imeMode, privateEditor, numericEditor, stripShown, addressKeys, emojiSearch;
  private String enterLabel = "";
  // Search, Go, Send and Done draw as a blue key with a white label, as on iOS.
  private boolean primaryEnter;
  // After a language switch the space bar shows the language name for a moment, as on iOS.
  private String spaceLabel;
  private long spaceLabelUntil;
  private static final long SPACE_LABEL_MS = 1300, SPACE_LABEL_FADE_MS = 300;
  private float imeBoardPixels;
  private CompositionSession.Suggestions suggestions = CompositionSession.Suggestions.NONE;
  private String clipPreview, dictation;
  // True while the window blurs what is behind it; the tint then can be lighter (frosted glass).
  private boolean blurred;
  private int stripSlot = -1, deleteRepeats;

  /** Height of the suggestion strip in board units; landscape units are shorter, so it gets more. */
  public int strip() {
    return imeMode && settings.landscape() ? 150 : 96;
  }

  private static final int NUMBER_ROOM = 150;
  private boolean numberRow;
  private final List<Key> digits = new ArrayList<>();

  public void setNumberRow(boolean shown) {
    if (numberRow != shown) {
      numberRow = shown;
      invalidate();
    }
  }

  /** Extra height for the optional number row; landscape keeps the key grid short instead. */
  public int numberRoom() {
    return imeMode && numberRow && !emojiSearch && !settings.landscape() ? NUMBER_ROOM : 0;
  }

  /** Everything reserved above the letter rows. */
  public int topRoom() {
    return (stripVisible() ? strip() : 0) + numberRoom();
  }

  private boolean split() {
    return imeMode && settings.enabled("split", false);
  }

  /** Landscape and split use their own key positions. */
  private boolean arranged() {
    return imeMode && (settings.landscape() || split());
  }

  private String arrangedFor = "";
  private final List<Key> arrangedKeys = new ArrayList<>();
  private RectF emojiSlot = new RectF(), micSlot = new RectF();

  private List<Key> pageKeys(String name) {
    if (!arranged()) return keys(name);
    ensureLayout();
    boolean landscape = settings.landscape(), split = split();
    String wanted = name + layoutKey + landscape + split;
    if (wanted.equals(arrangedFor)) return arrangedKeys;
    arrangedFor = wanted;
    List<List<String>> rows =
        List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    String side = "shift", mode = "123";
    for (Key k : keys(name)) {
      int row = k.rect.top < 1800 ? 0 : k.rect.top < 1950 ? 1 : k.rect.top < 2100 ? 2 : 3;
      if (row == 2 && k.rect.left < 60) side = k.label;
      else if (row == 3) {
        if (k.label.equals("123") || k.label.equals("ABC")) mode = k.label;
      } else if (!k.label.equals("delete")) rows.get(row).add(k.label);
    }
    arrangedKeys.clear();
    boolean address = addressKeys && name.equals("letters");
    for (Arrangement.Slot s :
        split ? Arrangement.split(rows, side, mode, landscape, address)
            : Arrangement.landscape(rows, side, mode, address)) {
      RectF r = new RectF(s.left(), s.top(), s.right(), s.bottom());
      if (s.label().equals("emoji")) emojiSlot = r;
      else if (s.label().equals("mic")) micSlot = r;
      else arrangedKeys.add(new Key(s.label(), r));
    }
    return arrangedKeys;
  }

  private List<Key> visibleKeys() {
    if (numberRoom() == 0) return pageKeys(page);
    if (digits.isEmpty())
      for (int i = 0; i < 10; i++) {
        float left = 12 + i * 116f;
        digits.add(new Key("1234567890".substring(i, i + 1),
            new RectF(left, 1578, left + 101, 1694)));
      }
    List<Key> all = new ArrayList<>(digits);
    all.addAll(pageKeys(page));
    return all;
  }

  private void tap() {
    if (!settings.enabled("haptic", true)) return;
    String strength = settings.text("haptic_strength", "system");
    performHapticFeedback(
        strength.equals("light") ? HapticFeedbackConstants.CLOCK_TICK
            : strength.equals("medium") ? HapticFeedbackConstants.CONTEXT_CLICK
            : strength.equals("strong") ? HapticFeedbackConstants.LONG_PRESS
            : HapticFeedbackConstants.KEYBOARD_TAP);
  }

  /** Reserves the strip area above the keys; accent popups and key previews draw inside it. */
  public void setSuggestionStrip(boolean shown) {
    stripShown = shown;
    invalidate();
  }

  private boolean stripLatched, undoable;
  private List<String> predictions = List.of();

  public void setPredictions(List<String> words) {
    if (!predictions.equals(words)) {
      predictions = words;
      if (!words.isEmpty() && stripShown && !privateEditor) stripLatched = true;
      invalidate();
    }
  }

  private boolean showingPredictions() {
    return dictation == null && suggestions.typed().isEmpty() && !undoable && clipPreview == null
        && !predictions.isEmpty();
  }

  /** Offers Undo in the strip while whole words that were just wiped can be restored. */
  public void setUndoable(boolean value) {
    if (undoable != value) {
      undoable = value;
      invalidate();
    }
  }

  /** True while the strip's room is kept only because a word was shown earlier in this field. */
  public boolean stripHeldOnly() {
    return stripLatched && suggestions.typed().isEmpty() && clipPreview == null;
  }

  /** Lets go of the kept room; returns whether the strip's visibility changed. */
  public boolean releaseStripRoom() {
    if (!stripLatched) return false;
    boolean was = stripVisible();
    stripLatched = false;
    invalidate();
    return was != stripVisible();
  }

  /** Only reserve space when there is content to draw, or while the field has shown it. */
  public boolean stripVisible() {
    if (!imeMode || privateEditor) return false;
    return dictation != null
        || stripShown
            && (stripLatched || undoable || !suggestions.typed().isEmpty() || clipPreview != null
                || !predictions.isEmpty());
  }

  public void setBlurred(boolean value) {
    if (blurred != value) {
      blurred = value;
      invalidate();
    }
  }

  /** Dictation status or live text in the strip; null when not dictating. */
  public void setDictation(String value) {
    dictation = value;
    invalidate();
  }

  public void setFieldLayout(boolean address, boolean search) {
    addressKeys = address;
    emojiSearch = search;
    invalidate();
  }

  public void showSuggestions(CompositionSession.Suggestions value, String clip) {
    suggestions = value == null ? CompositionSession.Suggestions.NONE : value;
    clipPreview = clip;
    if (!privateEditor && stripShown && (!suggestions.typed().isEmpty() || clip != null)) stripLatched = true;
    invalidate();
  }

  /** Applies the editor's capitalization mode unless Caps Lock or a gesture is active. */
  public void autoShift(boolean capitals) {
    if (caps || !page.equals("letters") || pressed != null || popupKey != null) return;
    if (upper != capitals) {
      upper = capitals;
      invalidate();
    }
  }

  public void setImeBoardPixels(float pixels) {
    imeBoardPixels = pixels;
    invalidate();
  }

  private float spaceX, touchX, touchY;
  // Swipe typing: the path of the finger since it landed on a letter.
  private boolean swipeCandidate, swiping;
  private boolean deleteSwiping;
  private float deleteStartX;
  private long popupShownAt, pressShownAt;
  private final List<float[]> trace = new ArrayList<>();
  private static final float SWIPE_START = 190, KEY_WIDTH = 99.9f;
  private int activePointer = -1;

  public void setOutput(Output value) {
    output = value;
    imeMode = value != null;
    setContentDescription(getContext().getString(R.string.keyboard_description));
  }

  /** Shows the typing language's name inside the space bar after it changes. */
  public void showLanguage(String name) {
    spaceLabel = name;
    spaceLabelUntil = android.os.SystemClock.uptimeMillis() + SPACE_LABEL_MS + SPACE_LABEL_FADE_MS;
    announceForAccessibility(name);
    invalidate();
  }

  public void startEditor(
      boolean capitals, boolean numbers, boolean sensitive, String action, boolean primary) {
    primaryEnter = primary;
    emojiDown = false;
    handler.removeCallbacksAndMessages(null);
    endSwipe();
    pressed = null;
    popupKey = null;
    input.setLength(0);
    upper = capitals;
    caps = false;
    privateEditor = sensitive;
    stripLatched = false;
    numericEditor = numbers;
    stripSlot = -1;
    suggestions = CompositionSession.Suggestions.NONE;
    enterLabel = action;
    page = numbers ? "numbers" : "letters";
    invalidate();
  }

  private boolean afterLetter;

  private void emit(String value) {
    afterLetter = value.length() == 1 && Character.isLetter(value.charAt(0));
    if (imeMode) output.key(value, Math.round(touchX), Math.round(touchY - PANEL_TOP));
    else input.append(value);
  }

  private boolean drawingBoard, emojiMode, slidingText, emojiDown;
  private float boardHeight = 1;
  private final Typeface font;
  private final StringBuilder input = new StringBuilder();
  private String page = "letters", popupKey;
  private Key pressed;
  private int popupSelection;
  private boolean upper = true, caps = false, longPressed = false;
  private float scale = 1, shiftY = 0;
  // The keys are squeezed sideways in one-handed mode; glyphs are un-stretched by these factors.
  private float widthFactor = 1, offsetX = 0, glyphX = 1, glyphY = 1;
  private static final float ONE_HANDED = 0.82f;
  private long lastShift;
  private static final String[] CONTROLS = {"ABC", "123", "#+=", "Á", "É", "Ő", "Ű"};

  private static final class Key {
    final String label;
    final RectF rect;

    Key(JSONObject obj) throws JSONException {
      label = obj.getString("label");
      rect = rect(obj.getJSONArray("rect"));
    }

    /** A key whose label is drawn with the font. */
    Key(String label, RectF rect) {
      this.label = label;
      this.rect = rect;
    }
  }

  private static final class Popup {
    final RectF rect;
    final List<Key> cells = new ArrayList<>();
    final int initial;
    final List<String> own, more;
    final String preferred;

    /**
     * The language's own choices sit in the row next to the key; every other variant of the letter
     * is stacked above it, so the familiar positions do not move.
     */
    Popup(Key key, List<String> labels) {
      this(key, labels, List.of());
    }

    Popup(Key key, List<String> labels, List<String> more) {
      this(key, labels, more, key.label);
    }

    Popup(Key key, List<String> labels, List<String> more, String preferred) {
      this.own = labels;
      this.more = more;
      int perRow = 11;
      int rows = 1 + (more.size() + perRow - 1) / perRow;
      int widest = Math.max(labels.size(), Math.min(perRow, more.size()));
      float cellWidth = Math.min(110, (W - 96) / widest);
      float width = 56 + widest * cellWidth;
      this.preferred = preferred;
      initial = labels.indexOf(preferred);
      float left = key.rect.centerX() - 28 - (initial + 0.5f) * cellWidth;
      left = Math.max(20, Math.min(W - 20 - width, left));
      float top = key.rect.top - 214;
      rect = new RectF(left, top - (rows - 1) * ROW, left + width, top + 206);
      for (int i = 0; i < labels.size(); i++)
        cells.add(new Key(labels.get(i), new RectF(left + 28 + i * cellWidth, top + 30,
            left + 28 + (i + 1) * cellWidth, top + 176)));
      for (int i = 0; i < more.size(); i++) {
        float x = left + 28 + (i % perRow) * cellWidth, y = top + 30 - (1 + i / perRow) * ROW;
        cells.add(new Key(more.get(i), new RectF(x, y, x + cellWidth, y + 146)));
      }
    }
  }

  private static final float ROW = 150;

  private static final Map<String, String> ALL_VARIANTS =
      Map.ofEntries(
          Map.entry("A", "àáâäãåāăąǎæª@"), Map.entry("C", "çćĉċč©¢"), Map.entry("D", "ďđð"),
          Map.entry("E", "èéêëēĕėęěə€£"), Map.entry("G", "ĝğġģ"), Map.entry("H", "ĥħ"),
          Map.entry("I", "ìíîïĩīĭįǐı∞"), Map.entry("J", "ĵ"), Map.entry("K", "ķ"),
          Map.entry("L", "ĺļľŀł"), Map.entry("N", "ñńņňŋ≠≈"), Map.entry("O", "òóôõöøōŏőǒœº°"),
          Map.entry("R", "ŕŗř"), Map.entry("S", "śŝşšșß§$∑"), Map.entry("T", "ţťŧțþ"),
          Map.entry("U", "ùúûüũūŭůűųǔμ"), Map.entry("W", "ŵ"), Map.entry("Y", "ýÿŷ"),
          Map.entry("Z", "źżž"));

  private static List<String> moreVariants(String key, List<String> shown) {
    Set<String> seen = new HashSet<>();
    for (String label : shown) seen.add(label.toLowerCase(Locale.ROOT));
    List<String> more = new ArrayList<>();
    ALL_VARIANTS.getOrDefault(key, "").codePoints().forEach(cp -> {
      int upper = cp == 'ß' || cp == 'ı' || cp == 'μ' ? cp : Character.toUpperCase(cp);
      String label = new String(Character.toChars(upper));
      if (seen.add(label.toLowerCase(Locale.ROOT))) more.add(label);
    });
    return more;
  }

  private static RectF rect(JSONArray a) throws JSONException {
    return new RectF(
        (float) a.getDouble(0),
        (float) a.getDouble(1),
        (float) a.getDouble(2),
        (float) a.getDouble(3));
  }

  public KeyboardProofView(Context context) {
    super(context);
    settings = new KeyboardSettings(context);
    font =
        new Typeface.Builder(context.getAssets(), "fonts/Inter.ttf")
            .setFontVariationSettings("'wght' 400, 'opsz' 28")
            .build();
    try {
      String json =
          new String(
              context.getAssets().open("geometry.json").readAllBytes(), StandardCharsets.UTF_8);
      JSONObject data = new JSONObject(json);
      JSONObject layouts = data.getJSONObject("states");
      for (String state : List.of("letters", "numbers", "symbols")) {
        JSONArray arr = layouts.getJSONArray(state);
        List<Key> keys = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) keys.add(new Key(arr.getJSONObject(i)));
        states.put(state, keys);
      }
    } catch (Exception ex) {
      throw new IllegalStateException("Invalid generated keyboard geometry", ex);
    }
    setFocusable(true);
    setContentDescription("iOS Keyboard for Android, interactive keyboard preview");
  }

  public void showPreview(String name) {
    handler.removeCallbacksAndMessages(null);
    popupKey = null;
    pressed = null;
    upper = true;
    caps = false;
    input.setLength(0);
    page = name != null && (name.equals("numbers") || name.equals("symbols")) ? name : "letters";
    if (name != null && name.startsWith("accent-"))
      openPopup(name.substring(7).toUpperCase(Locale.ROOT));
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    scale = getWidth() / W;
    shiftY = getHeight() / scale - H;
    boardHeight = imeMode ? imeBoardPixels / (906f * scale) : settings.number("height", 100) / 100f;
    if (imeMode) c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
    else c.drawColor(Color.rgb(252, 252, 252));
    c.save();
    c.scale(scale, scale);
    if (!imeMode) drawHost(c);
    String hand = imeMode && !emojiSearch ? settings.text("one_handed", "off") : "off";
    widthFactor = hand.equals("off") || settings.landscape() || split() ? 1 : ONE_HANDED;
    offsetX = widthFactor < 1 && hand.equals("right") ? W * (1 - widthFactor) : 0;
    float sx = scale * widthFactor, sy = scale * boardHeight, unit = Math.min(sx, sy * (imeMode && settings.landscape() ? 1.6f : 1.3f));
    glyphX = unit / sx;
    glyphY = unit / sy;
    c.translate(0, shiftY + H * (1 - boardHeight));
    c.scale(1, boardHeight);
    drawingBoard = true;

    drawBackdrop(c);
    if (widthFactor < 1) drawHandControls(c);
    c.translate(offsetX, 0);
    c.scale(widthFactor, 1);
    drawBoard(c);
    if (popupKey != null) {
      c.save();
      if (open != null) grow(c, popupShownAt, 110, open.rect.centerX(), open.rect.bottom);
      drawPopup(c);
      c.restore();
    }
    drawingBoard = false;
    c.restore();
  }

  public void refreshSettings() {
    handler.removeCallbacksAndMessages(null);
    emojiDown = false;
    pressed = null;
    popupKey = null;
    invalidate();
  }

  private boolean isDark() {
    return settings.dark();
  }

  private String layoutKey = "";
  private List<Key> letters = List.of();
  private final Map<String, Popup> languagePopups = new HashMap<>();

  private static final Map<String, Map<String, String>> MOVES =
      Map.of(
          "QWERTZ", Map.of(),
          "QWERTY", Map.of("Z", "Y", "Y", "Z"),
          "AZERTY", Map.of("Q", "A", "W", "Z", "Z", "Y", "A", "Q", "Y", "W", "M", "'"));

  private static final Map<String, String> SYMBOLS =
      Map.of("-", "–—•·±÷×≠≤≥", "$", "€£¥₩₹₽₿¢₱", "€", "$£¥₩₹₽₿¢₱");

  private static List<String> symbolLabels(Key key, String variants) {
    List<String> labels = new ArrayList<>();
    labels.add(key.label);
    variants.codePoints().forEach(cp -> labels.add(new String(Character.toChars(cp))));
    if (key.rect.centerX() >= W / 2) Collections.reverse(labels);
    return labels;
  }

  private boolean symbolHold() {
    return settings.enabled("symbol_hold", true);
  }

  private static final String HOLD_LETTERS = "QWERTYUIOPASDFGHJKLZXCVBNM";
  private static final String HOLD_SYMBOLS = "1234567890@#$_&-+()*\"':;!?";

  /** The number or symbol a letter key gives when held, by its place on a QWERTY board. */
  private static String symbolFor(Key k) {
    int i = k.label.length() == 1 ? HOLD_LETTERS.indexOf(k.label.charAt(0)) : -1;
    return i < 0 ? null : String.valueOf(HOLD_SYMBOLS.charAt(i));
  }

  /** Lays a row's keys plus the language's extra letters evenly between two edges. */
  private static void widen(List<Key> into, List<Key> row, String extra, Map<String, String> moves,
      float left, float right) {
    List<String> labels = new ArrayList<>();
    for (Key k : row) labels.add(moves.getOrDefault(k.label, k.label));
    extra.codePoints().forEach(cp -> labels.add(new String(Character.toChars(cp))));
    int n = labels.size();
    float gap = n > 10 ? 11 : 15, width = (right - left - (n - 1) * gap) / n;
    for (int i = 0; i < n; i++) {
      float x = left + i * (width + gap);
      into.add(new Key(labels.get(i),
          new RectF(x, row.get(0).rect.top, x + width, row.get(0).rect.bottom)));
    }
  }

  /** Applies the active language to the generated base rows and builds accent choices. */
  private void ensureLayout() {
    Languages.Language language = settings.current();
    String layout = settings.layout(), wanted = language.code() + layout + addressKeys + symbolHold();
    if (wanted.equals(layoutKey)) return;
    layoutKey = wanted;
    Map<String, String> moves = MOVES.get(layout);
    List<Key> baseRows = states.get("letters"), result = new ArrayList<>(), top = new ArrayList<>();
    List<Key> middle = new ArrayList<>(), bottom = new ArrayList<>();
    for (Key k : baseRows) {
      if (k.rect.top < 1800) top.add(k);
      else if (k.rect.top < 1950) middle.add(k);
      else if (k.rect.top < 2100 && k.label.length() == 1) bottom.add(k);
    }
    String topExtra = language.extra(0), bottomExtra = language.extra(2);
    String middleExtra = layout.equals("AZERTY") ? "M" : language.extra(1);
    for (Key k : baseRows) {
      if (addressKeys && k.label.equals("space")) {
        // Keep the outside controls fixed. Drawing and hit testing share these bounds.
        RectF r = k.rect;
        result.add(new Key("space", new RectF(r.left, r.top, r.right - 268, r.bottom)));
        result.add(new Key("@", new RectF(r.right - 252, r.top, r.right - 134, r.bottom)));
        result.add(new Key(".", new RectF(r.right - 118, r.top, r.right, r.bottom)));
        continue;
      }
      if (!topExtra.isEmpty() && top.contains(k)) continue;
      if (!middleExtra.isEmpty() && middle.contains(k)) continue;
      if (!bottomExtra.isEmpty() && bottom.contains(k)) continue;
      String label = moves.getOrDefault(k.label, k.label);
      result.add(label.equals(k.label) ? k : new Key(label, k.rect));
    }
    float left = top.get(0).rect.left, right = top.get(top.size() - 1).rect.right;
    if (!topExtra.isEmpty()) widen(result, top, topExtra, moves, left, right);
    if (!middleExtra.isEmpty()) widen(result, middle, middleExtra, moves, left, right);
    if (!bottomExtra.isEmpty())
      widen(result, bottom, bottomExtra, moves, bottom.get(0).rect.left,
          bottom.get(bottom.size() - 1).rect.right);
    letters = result;
    languagePopups.clear();
    Map<String, String> accents = language.accentMap();
    for (Key k : letters) {
      String variants = accents.get(k.label);
      List<String> own = variants != null
          ? language.popupLabels(k.label, k.rect.centerX() < W / 2) : List.of(k.label);
      List<String> more = k.label.length() == 1 ? moreVariants(k.label, own) : List.of();
      if (!more.isEmpty()) languagePopups.put(k.label, new Popup(k, own, more));
      else if (variants != null) languagePopups.put(k.label, new Popup(k, language.popupLabels(k.label, k.rect.centerX() < W / 2)));
    }
    if (symbolHold())
      for (Key k : letters) {
        String symbol = symbolFor(k);
        if (symbol == null) continue;
        Popup base = languagePopups.get(k.label);
        List<String> own = new ArrayList<>(base == null ? List.of(k.label) : base.own);
        own.add(k.rect.centerX() < W / 2 ? 0 : own.size(), symbol);
        languagePopups.put(k.label,
            new Popup(k, own, base == null ? List.of() : base.more, symbol));
      }
    for (String state : List.of("numbers", "symbols"))
      for (Key k : states.get(state)) {
        String variants = SYMBOLS.get(k.label);
        if (variants != null) languagePopups.put(k.label, new Popup(k, symbolLabels(k, variants)));
      }
  }

  private List<Key> keys(String name) {
    if (!name.equals("letters")) return states.get(name);
    ensureLayout();
    return letters;
  }

  private Map<String, Popup> popups() {
    ensureLayout();
    return languagePopups;
  }

  private Locale locale() {
    return settings.current().locale();
  }

  private void fill(int color) {
    paint.reset();
    paint.setAntiAlias(true);
    paint.setSubpixelText(true);
    if (drawingBoard && color == Color.BLACK && settings.skin() != null) color = settings.skin().ink;
    else if (drawingBoard && isDark()) {
      if (color == Color.BLACK) color = Color.WHITE;
      else if (color == Color.WHITE) color = 0xe0444548;
      else if (color == BOARD) color = settings.boardColor(blurred);
      else if (color == Color.rgb(183, 184, 190)) color = 0x665a5b5e;
      else if (color == Color.rgb(230, 231, 235)) color = 0xa088898c;
      else if (color == Color.rgb(211, 212, 218)) color = 0x716b6c6f;
      else if (color == Color.rgb(230, 230, 234)) color = 0x9278797c;
    } else if (drawingBoard && color == BOARD) color = settings.boardColor(blurred);
    paint.setColor(color);
    paint.setStyle(Paint.Style.FILL);
    paint.setTextAlign(Paint.Align.LEFT);
  }

  private void text(Canvas c, String value, float x, float baseline, float size, int color) {
    fill(color);
    paint.setTypeface(font);
    paint.setTextSize(size);
    c.drawText(value, x, baseline, paint);
  }

  private void drawHost(Canvas c) {
    float top =
        Math.max(
            140,
            getRootWindowInsets() == null
                ? 140
                : getRootWindowInsets().getDisplayCutout() == null
                    ? 140
                    : getRootWindowInsets().getDisplayCutout().getSafeInsetTop() / scale + 80);
    text(c, "iOS Keyboard for Android", 56, top + 35, 65, Color.BLACK);
    text(c, getContext().getString(R.string.interactive_preview), 58, top + 102, 32, Color.rgb(112, 112, 120));
    for (int i = 0; i < CONTROLS.length; i++) {
      RectF r = controlRect(i);
      boolean active =
          (i == 0 && page.equals("letters") && popupKey == null)
              || (i == 1 && page.equals("numbers"))
              || (i == 2 && page.equals("symbols"))
              || (popupKey != null
                  && i >= 3
                  && "AE OU".contains(popupKey)
                  && controlPopup(i).equals(popupKey));
      fill(active ? Color.BLACK : Color.rgb(235, 235, 239));
      c.drawRoundRect(r, 31, 31, paint);
      fill(active ? Color.WHITE : Color.BLACK);
      paint.setTypeface(font);
      paint.setTextSize(35);
      paint.setTextAlign(Paint.Align.CENTER);
      c.drawText(CONTROLS[i], r.centerX(), r.centerY() + 12, paint);
    }
    text(c, getContext().getString(R.string.preview_instruction), 58, 605, 31, Color.rgb(108, 108, 118));
    text(
        c,
        "⚙ " + getContext().getString(R.string.settings) + " · "
            + settings.language().toUpperCase(Locale.ROOT)
            + " · "
            + settings.layout(),
        58,
        710,
        34,
        Color.rgb(20, 95, 195));
    float composerY = (emojiMode ? 1090 : 1320) + shiftY;
    fill(Color.WHITE);
    c.drawRoundRect(new RectF(36, composerY, 1143, composerY + 180), 48, 48, paint);
    fill(Color.rgb(220, 220, 226));
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.5f);
    c.drawRoundRect(new RectF(36, composerY, 1143, composerY + 180), 48, 48, paint);
    String value = input.length() == 0 ? getContext().getString(R.string.type_here) : input.toString();
    fill(input.length() == 0 ? Color.rgb(150, 150, 158) : Color.BLACK);
    paint.setTypeface(font);
    paint.setTextSize(43);
    c.save();
    c.clipRect(74, composerY + 16, 1106, composerY + 164);
    String[] lines = value.split("\n", -1);
    c.drawText(lines[lines.length - 1], 78, composerY + 107, paint);
    float end = 78 + paint.measureText(lines[lines.length - 1]);
    fill(Color.rgb(0, 174, 239));
    c.drawRoundRect(
        new RectF(
            Math.min(end + 5, 1100), composerY + 57, Math.min(end + 8, 1103), composerY + 113),
        1,
        1,
        paint);
    c.restore();
  }

  private RectF controlRect(int i) {
    return new RectF(56 + i * 154, 390, 194 + i * 154, 478);
  }

  private String controlPopup(int i) {
    return new String[] {"A", "E", "O", "U"}[i - 3];
  }

  /**
   * How much of the designed bottom curve to draw. 0 runs the board into the corners, so each
   * phone's own screen shape rounds it and no gap can show, whatever the bezels are like.
   */
  static float cornerScale(String choice) {
    return "round".equals(choice) ? 1 : "slight".equals(choice) ? .45f : 0;
  }

  static float bottomCorners;

  // Coordinates use the same 1179-unit width on both the keyboard and the emoji panel.
  static void drawSurface(Canvas c, float top, float bottom, int tint, boolean dark, boolean joined) {
    Path outline = new Path();
    float shoulder = joined ? 0 : 86;
    outline.moveTo(shoulder, top);
    outline.cubicTo(shoulder * .32f, top, 0, top + shoulder * .28f, 0, top + shoulder * 1.24f);
    float k = bottomCorners;
    outline.lineTo(0, bottom - 208 * k);
    outline.cubicTo(0, bottom - 67 * k, 37 * k, bottom, 144 * k, bottom);
    outline.lineTo(W - 144 * k, bottom);
    outline.cubicTo(W - 37 * k, bottom, W, bottom - 67 * k, W, bottom - 208 * k);
    outline.lineTo(W, top + shoulder * 1.24f);
    outline.cubicTo(W, top + shoulder * .28f, W - shoulder * .32f, top, W - shoulder, top);
    outline.close();
    Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    surface.setColor(tint);
    c.drawPath(outline, surface);
    if (joined) return;
    surface.setStyle(Paint.Style.STROKE);
    surface.setStrokeWidth(2);
    surface.setShader(new LinearGradient(0, top, 0, top + 164,
        dark ? 0x21ffffff : 0x99ffffff, 0x00ffffff, Shader.TileMode.CLAMP));
    c.drawPath(outline, surface);
  }

  /** Eases something from 80% to full size; costs nothing once finished. */
  private void grow(Canvas c, long since, int duration, float x, float y) {
    float t = (android.os.SystemClock.uptimeMillis() - since) / (float) duration;
    if (t >= 1 || !settings.animate()) return;
    float eased = 1 - (1 - t) * (1 - t);
    c.scale(0.8f + 0.2f * eased, 0.8f + 0.2f * eased, x, y);
    postInvalidateOnAnimation();
  }

  private void glyphs(Canvas c, float x, float y) {
    c.save();
    c.scale(glyphX, glyphY, x, y);
  }

  private final Path sceneryClip = new Path();
  private Skin sceneryOwner;

  private void drawScenery(Canvas c, float top) {
    Skin skin = settings.skin();
    if (skin == null) return;
    int width = Math.round(W * scale), height = Math.round((H - top) * boardHeight * scale);
    if (width <= 0 || height <= 0) return;
    float upper = arranged() ? (split() ? 64 : 10) : 96;
    float lower = arranged() ? 0 : 130 * bottomCorners;
    sceneryClip.rewind();
    sceneryClip.addRoundRect(new RectF(0, top, W, H),
        new float[] {upper, upper, upper, upper, lower, lower, lower, lower}, Path.Direction.CW);
    c.save();
    c.clipPath(sceneryClip);
    c.drawBitmap(skin.scenery(getContext(), width, height), null, new RectF(0, top, W, H), null);
    c.restore();
  }

  private void drawBackdrop(Canvas c) {
    bottomCorners = cornerScale(settings.text("bottom_corners", "fit"));
    drawSheet(c);
    drawScenery(c, emojiSearch ? PANEL_TOP : 1652 - topRoom());
  }

  private void drawSheet(Canvas c) {
    float top = emojiSearch ? PANEL_TOP : 1652 - topRoom();
    fill(BOARD);
    if (arranged()) {
      // A flat full-width sheet: the phone-shaped outline would stretch into a pill.
      paint.setStyle(Paint.Style.FILL);
      float radius = split() ? 64 : 10;
      c.drawRoundRect(0, top, W, H + 120, radius * glyphX, radius * glyphY, paint);
    } else drawSurface(c, top, H, paint.getColor(), isDark(), emojiSearch);
  }

  /** The free side in one-handed mode: full width again, or move to the other side. */
  private void drawHandControls(Canvas c) {
    float x = offsetX > 0 ? offsetX / 2 : W - W * (1 - widthFactor) / 2;
    int ink = isDark() ? 0xffffffff : 0xff000000;
    paint.setTypeface(font);
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTextSize(96);
    for (int i = 0; i < 2; i++) {
      float y = i == 0 ? 1860 : 2180;
      glyphs(c, x, y);
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(ink);
      c.drawText(i == 0 ? "\u2922" : offsetX > 0 ? "\u2039" : "\u203a", x, y + 32, paint);
      c.restore();
    }
  }

  private void drawBoard(Canvas c) {
    boolean dark = isDark();
    if (stripVisible()) drawStrip(c, dark);
    boolean arranged = arranged();
    float radius = !arranged ? 26 : settings.landscape() ? 17 : 24;
    radiusX = arranged ? radius * glyphX : radius;
    radiusY = arranged ? radius * glyphY : radius;
    float slide = slide();
    for (Key k : visibleKeys()) {
      c.save();
      c.translate(slideOffset(k.rect, slide), 0);
      boolean down = pressed == k || (popupKey != null && k.label.equals(popupKey))
          || (pairing && (k == pairKeys[0] || k == pairKeys[1]));
      int keyColor =
          dark
              ? (down ? 0x55ffffff : 0x2affffff)
              : (down ? 0xe6d9d9dc : blurred ? 0xc8ffffff : 0xf0ffffff);
      if (settings.keyColor(down) != 0) keyColor = settings.keyColor(down);
      String theme = settings.text("theme", "system");
      boolean eink = theme.equals("eink");
      boolean shadows = !eink && settings.enabled("shadows", true);
      Skin skin = settings.skin();
      boolean functionKey = FUNCTION_KEYS.contains(k.label);
      boolean blue = !eink && skin == null && blueEnter(k);
      if (skin != null && functionKey && !down) keyColor = skin.function;
      if (arranged && !split() && !eink && skin == null && functionKey)
        keyColor = functionColor(down, dark);
      if (shadows) drawKeyShadow(c, k.rect);
      if (blue) keyColor = down ? (dark ? 0xff0a6fd6 : 0xff0062cc) : (dark ? 0xff0a84ff : 0xff007aff);
      fill(keyColor);
      paint.setColor(keyColor);
      c.drawRoundRect(k.rect, radiusX, radiusY, paint);
      if (settings.rimColor() != 0) {
        paint.setStyle(Paint.Style.STROKE);
        if (skin != null && skin.glow != 0) {
          paint.setStrokeWidth(11);
          paint.setColor(skin.glow);
          c.drawRoundRect(k.rect, radiusX, radiusY, paint);
        }
        paint.setStrokeWidth(eink || skin != null ? 3 : 1.5f);
        paint.setColor(skin != null ? skin.rim(functionKey) : settings.rimColor());
        c.drawRoundRect(k.rect, radiusX, radiusY, paint);
      }
      if (down && !blue) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.7f);
        paint.setColor(dark ? 0x818b8c8f : 0x99c7c7ca);
        c.drawRoundRect(k.rect, radiusX, radiusY, paint);
      }
      if (settings.enabled("key_hints", false) && symbolHold() && page.equals("letters")
          && symbolFor(k) != null) {
        paint.clearShadowLayer();
        fill(Color.BLACK);
        paint.setAlpha(110);
        paint.setTypeface(font);
        paint.setTextSize(30);
        paint.setTextAlign(Paint.Align.CENTER);
        float hintX = k.rect.right - 20, hintY = k.rect.top + 30;
        glyphs(c, hintX, hintY);
        c.drawText(symbolFor(k), hintX, hintY, paint);
        c.restore();
      }
      if (ICON_KEYS.contains(k.label)) {
        if (k.label.equals("space")) {
          if (spaceLabel == null && skin != null) {
            c.save();
            c.translate(k.rect.centerX(), k.rect.centerY());
            c.scale(glyphX, glyphY);
            skin.space(c, paint, k.rect.width() / glyphX, k.rect.height() / glyphY);
            c.restore();
          }
          drawSpaceLabel(c, k, dark);
        }
        else drawKeyIcon(c, k);
      } else drawKeyLabel(c, k);
      paint.clearShadowLayer();
      c.restore();
    }
    float emojiX = 127.5f, emojiY = 2436, micX = 1051, micY = 2433;
    if (arranged) {
      emojiX = emojiSlot.centerX() + slideOffset(emojiSlot, slide);
      emojiY = emojiSlot.centerY();
      micX = micSlot.centerX() + slideOffset(micSlot, slide);
      micY = micSlot.centerY();
      for (RectF cap : new RectF[] {emojiSlot, micSlot}) {
        if (cap == micSlot && (privateEditor || emojiSearch)) continue;
        c.save();
        c.translate(slideOffset(cap, slide), 0);
        boolean eink = settings.text("theme", "system").equals("eink");
        if (!eink && settings.enabled("shadows", true)) drawKeyShadow(c, cap);
        int color = settings.skin() != null ? settings.skin().function
            : !split() && !eink ? functionColor(false, dark)
            : settings.keyColor(false) != 0 ? settings.keyColor(false)
            : dark ? 0x2affffff : 0xf0ffffff;
        fill(color);
        paint.setColor(color);
        c.drawRoundRect(cap, radiusX, radiusY, paint);
        if (settings.rimColor() != 0) {
          paint.setStyle(Paint.Style.STROKE);
          paint.setStrokeWidth(eink ? 3 : 1.5f);
          paint.setColor(settings.rimColor());
          c.drawRoundRect(cap, radiusX, radiusY, paint);
        }
        c.restore();
      }
    }
    if (imeMode && privateEditor) {
      c.save();
      c.translate(emojiX, emojiY);
      c.scale(glyphX, glyphY);
      stroke(4);
      c.drawCircle(0, 0, 35, paint);
      c.drawOval(-15, -35, 15, 35, paint);
      c.drawLine(-32, -12, 32, -12, paint);
      c.drawLine(-32, 12, 32, 12, paint);
      c.restore();
    } else if (settings.enabled("emoji", true)) drawEmoji(c, emojiX, emojiY);
    if (!privateEditor && !emojiSearch) drawMicrophone(c, micX, micY);
    drawTrace(c);
    if (pressed != null && popupKey == null && !(imeMode && settings.landscape())) {
      c.save();
      grow(c, pressShownAt, 70, pressed.rect.centerX(), pressed.rect.bottom);
      drawKeyPreview(c, pressed, dark);
      c.restore();
    }
  }

  private static final Set<String> FUNCTION_KEYS =
      Set.of("shift", "delete", "123", "ABC", "#+=", "return");
  private float radiusX = 26, radiusY = 26;

  /** The darker tone of the non-letter keys in landscape, derived from the theme. */
  private int functionColor(boolean down, boolean dark) {
    int key = settings.keyColor(down);
    if (key == 0) return dark ? (down ? 0x55ffffff : 0x14ffffff) : (down ? 0xffffffff : 0xffadb4be);
    int board = settings.boardColor(blurred), mixed = 0;
    for (int shift = 0; shift < 32; shift += 8)
      mixed |= ((((key >>> shift) & 255) + ((board >>> shift) & 255)) / 2) << shift;
    return mixed;
  }

  private static final long SPLIT_MS = 260;
  private long splitChangedAt;

  /** Remaining part of the split transition: 1 when it starts, 0 once finished. */
  private float slide() {
    float t = (android.os.SystemClock.uptimeMillis() - splitChangedAt) / (float) SPLIT_MS;
    if (t >= 1 || !settings.animate()) return 0;
    postInvalidateOnAnimation();
    return (1 - t) * (1 - t) * (1 - t);
  }

  /** Halves start near the middle when splitting, and come in from the edges when joining. */
  private float slideOffset(RectF key, float remaining) {
    float side = key.centerX() < W / 2 ? 1 : -1;
    if (pushing) return side > 0 ? pushLeft : -pushRight;
    if (remaining == 0) return 0;
    // Joining lands with a short rebound, like two pieces snapping together.
    return split() ? side * 150 * remaining
        : side * 55 * remaining * (float) Math.cos((1 - remaining) * Math.PI * 1.5);
  }

  private void toggleSplit() {
    splitChangedAt = android.os.SystemClock.uptimeMillis();
    settings.prefs.edit().putBoolean("split", !settings.enabled("split", false)).apply();
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    invalidate();
  }

  private final Path capPath = new Path();

  /** A soft lip under a key, clipped so it never darkens a translucent cap. */
  private void drawKeyShadow(Canvas c, RectF cap) {
    capPath.rewind();
    capPath.addRoundRect(cap, radiusX, radiusY, Path.Direction.CW);
    c.save();
    c.clipOutPath(capPath);
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(0x52000000);
    c.drawRoundRect(cap.left, cap.top + 5, cap.right, cap.bottom + 5, radiusX, radiusY, paint);
    c.restore();
  }

  private boolean blueEnter(Key k) {
    return imeMode && primaryEnter && !enterLabel.isEmpty() && k.label.equals("return");
  }

  /** The language name in the space bar after a switch; it fades out like the iOS label. */
  private void drawSpaceLabel(Canvas c, Key k, boolean dark) {
    if (spaceLabel == null) return;
    long left = spaceLabelUntil - android.os.SystemClock.uptimeMillis();
    if (left <= 0) {
      spaceLabel = null;
      return;
    }
    float alpha = Math.min(1f, left / (float) SPACE_LABEL_FADE_MS);
    int base = dark ? 0xd8d8dc : 0x6c6c72;
    fill((Math.round(alpha * 255) << 24) | base);
    paint.setTypeface(font);
    paint.setTextSize(40);
    paint.setTextAlign(Paint.Align.CENTER);
    String value = spaceLabel;
    float room = k.rect.width() - 48;
    if (paint.measureText(value) > room) paint.setTextSize(40 * room / paint.measureText(value));
    Paint.FontMetrics metrics = paint.getFontMetrics();
    c.drawText(value, k.rect.centerX(), k.rect.centerY() - (metrics.ascent + metrics.descent) / 2, paint);
    if (left > SPACE_LABEL_FADE_MS) postInvalidateDelayed(left - SPACE_LABEL_FADE_MS);
    else postInvalidateOnAnimation();
  }

  private String[] stripSlots() {
    if (privateEditor) return new String[3];
    if (dictation != null) return new String[] {null, dictation, null};
    if (showingPredictions())
      return new String[] {predictions.get(0),
          predictions.size() > 1 ? predictions.get(1) : null,
          predictions.size() > 2 ? predictions.get(2) : null};
    if (suggestions.typed().isEmpty() && undoable)
      return new String[] {"\u21b6 " + getContext().getString(R.string.undo),
          clipPreview == null ? null : getContext().getString(R.string.paste_preview, clipPreview), null};
    if (suggestions.typed().isEmpty())
      return new String[] {null, clipPreview == null ? null : getContext().getString(R.string.paste_preview, clipPreview), null};
    List<String> rest = new ArrayList<>(suggestions.others());
    String middle =
        suggestions.correction() != null
            ? suggestions.correction()
            : rest.isEmpty() ? null : rest.remove(0);
    return new String[] {
      settings.current().quote(suggestions.typed()), middle, rest.isEmpty() ? null : rest.get(0)
    };
  }

  private void drawStrip(Canvas c, boolean dark) {
    // The strip also uses the gap above the first key row (keys start at 1728).
    float top = 1652 - topRoom() + 4, bottom = (arranged() ? 1676 : 1712) - numberRoom(), slot = W / 3;
    String[] slots = stripSlots();
    boolean idleClip = (dictation != null || suggestions.typed().isEmpty()) && slots[1] != null && slots[0] == null;
    for (int i = 0; i < 3; i++) {
      if (slots[i] == null) continue;
      RectF cell =
          idleClip
              ? new RectF(150, top + 8, W - 150, bottom - 8)
              : new RectF(i * slot + 12, top + 8, (i + 1) * slot - 12, bottom - 8);
      boolean highlight =
          i == stripSlot || (i == 1 && (dictation != null || suggestions.correction() != null));
      if (highlight) {
        fill(dark ? 0x80747578 : 0xe0ffffff);
        if (i == stripSlot) fill(dark ? 0xa088898c : 0xe6d9d9dc);
        c.drawRoundRect(cell, 30, 30, paint);
      }
      fill(Color.BLACK);
      paint.setTypeface(font);
      float size = 46;
      paint.setTextSize(size);
      float room = cell.width() - 36;
      String value = slots[i];
      while (paint.measureText(value) > room && size > 30) paint.setTextSize(size -= 2);
      if (paint.measureText(value) > room) {
        while (value.length() > 1 && paint.measureText(value + "…") > room)
          value = value.substring(0, value.length() - 1);
        value += "…";
      }
      paint.setTextAlign(Paint.Align.CENTER);
      glyphs(c, cell.centerX(), cell.centerY());
      c.drawText(value, cell.centerX(), cell.centerY() + size * 0.36f, paint);
      c.restore();
    }
    if (!idleClip)
      for (int i = 1; i < 3; i++) {
        boolean besideHighlight =
            (suggestions.correction() != null && (i == 1 || i == 2))
                || stripSlot == i
                || stripSlot == i - 1;
        // As on iOS, a divider only separates two words; an empty cell gets none.
        boolean emptyNeighbours = slots[i - 1] == null || slots[i] == null;
        if (besideHighlight || emptyNeighbours) continue;
        fill(dark ? 0x665a5b5e : 0xffbfc0c5);
        c.drawRect(i * slot - 1, top + 34, i * slot + 1, bottom - 34, paint);
      }
  }

  private int stripSlotAt(float x, float y) {
    if (!stripVisible() || y < 1652 - topRoom() || y >= (arranged() ? 1672 : 1696) - numberRoom()) return -1;
    String[] slots = stripSlots();
    if (dictation != null || (suggestions.typed().isEmpty() && slots[0] == null))
      return slots[1] == null ? -1 : 1;
    int i = Math.max(0, Math.min(2, (int) (x / (W / 3))));
    return slots[i] == null ? -1 : i;
  }

  private void selectStripSlot(int i) {
    if (dictation != null) {
      output.dictate();
      return;
    }
    if (showingPredictions()) {
      output.predict(predictions.get(i));
      return;
    }
    if (suggestions.typed().isEmpty()) {
      if (i == 0) output.undoDelete();
      else output.pick(null);
      return;
    }
    if (i == 0) output.pick(suggestions.typed());
    else {
      String value = stripSlots()[i];
      if (value != null) output.pick(value);
    }
  }

  /** iPhone-style callout above a pressed character key. */
  private void drawKeyPreview(Canvas c, Key k, boolean dark) {
    if (privateEditor || !settings.enabled("key_preview", true)) return;
    if (k.rect.top < 1660) return; // the number row has no room for a preview above it
    String label = k.label;
    if (ICON_KEYS.contains(k.label) || label.length() > 2 || List.of(CONTROLS).contains(label))
      return;
    if (page.equals("letters") && !upper) label = label.toLowerCase(locale());
    float keyHeight = k.rect.height(), headTop = k.rect.top - keyHeight * 1.18f;
    float limit = PANEL_TOP - topRoom();
    if (headTop < limit) return;
    float half = k.rect.width() * 0.78f;
    float left = Math.max(4, k.rect.centerX() - half), right = Math.min(W - 4, left + 2 * half);
    left = right - 2 * half;
    float headBottom = k.rect.top + keyHeight * 0.06f;
    Path p = new Path();
    p.addRoundRect(new RectF(left, headTop, right, headBottom), 34, 34, Path.Direction.CW);
    Path neck = new Path();
    neck.moveTo(left + 6, headBottom - 30);
    neck.lineTo(right - 6, headBottom - 30);
    neck.cubicTo(
        right - 6, headBottom + 10, k.rect.right, headBottom + 6, k.rect.right, k.rect.top + 40);
    neck.lineTo(k.rect.right, k.rect.bottom - 26);
    neck.quadTo(k.rect.right, k.rect.bottom, k.rect.right - 26, k.rect.bottom);
    neck.lineTo(k.rect.left + 26, k.rect.bottom);
    neck.quadTo(k.rect.left, k.rect.bottom, k.rect.left, k.rect.bottom - 26);
    neck.lineTo(k.rect.left, k.rect.top + 40);
    neck.cubicTo(k.rect.left, headBottom + 6, left + 6, headBottom + 10, left + 6, headBottom - 30);
    neck.close();
    p.op(neck, Path.Op.UNION);
    fill(dark ? 0xff6c6d70 : Color.WHITE);
    if (settings.skin() != null) paint.setColor(settings.skin().popup);
    paint.setShadowLayer(16, 0, 4, dark ? 0x66000000 : 0x33000000);
    c.drawPath(p, paint);
    paint.clearShadowLayer();
    fill(Color.BLACK);
    paint.setTypeface(font);
    paint.setTextSize(108);
    paint.setTextAlign(Paint.Align.CENTER);
    float middle = headTop + (headBottom - headTop) * 0.5f;
    glyphs(c, (left + right) / 2, middle);
    c.drawText(label, (left + right) / 2, middle + 38, paint);
    c.restore();
  }

  private void drawKeyLabel(Canvas c, Key k) {
    glyphs(c, k.rect.centerX(), k.rect.centerY());
    drawLabelText(c, k);
    c.restore();
  }

  private void drawLabelText(Canvas c, Key k) {
    String label = k.label;
    if (page.equals("letters") && label.length() == 1 && !upper)
      label = label.toLowerCase(locale());
    fill(Color.BLACK);
    Skin skin = settings.skin();
    if (skin != null && skin.textGlow != 0) paint.setShadowLayer(9, 0, 1, skin.textGlow);
    else if (settings.enabled("shadows", true) && !settings.text("theme", "system").equals("eink"))
      paint.setShadowLayer(1.5f, 0, 2.5f, isDark() ? 0x80000000 : 0x2e000000);
    paint.setTypeface(font);
    paint.setTextSize(label.length() > 2 ? 42 : 64);
    paint.setTextAlign(Paint.Align.CENTER);
    Paint.FontMetrics metrics = paint.getFontMetrics();
    c.drawText(label, k.rect.centerX(), k.rect.centerY() - (metrics.ascent + metrics.descent) / 2, paint);
  }

  private void stroke(float width) {
    fill(Color.BLACK);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(width);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeJoin(Paint.Join.ROUND);
  }

  private void drawKeyIcon(Canvas c, Key k) {
    c.save();
    c.translate(k.rect.centerX(), k.rect.centerY());
    c.scale(glyphX, glyphY);
    switch (k.label) {
      case "shift":
        {
          Path p = new Path();
          p.moveTo(-30, -2);
          p.lineTo(0, -26);
          p.lineTo(30, -2);
          p.quadTo(33, 2, 27, 3);
          p.lineTo(11, 3);
          p.lineTo(11, 22);
          p.quadTo(11, 26, 7, 26);
          p.lineTo(-7, 26);
          p.quadTo(-11, 26, -11, 22);
          p.lineTo(-11, 3);
          p.lineTo(-27, 3);
          p.quadTo(-33, 2, -30, -2);
          p.close();
          if (upper) {
            fill(Color.BLACK);
            c.drawPath(p, paint);
          } else {
            stroke(4);
            c.drawPath(p, paint);
          }
          if (caps) {
            fill(Color.BLACK);
            c.drawRoundRect(new RectF(-12, 32, 12, 37), 2, 2, paint);
          }
          break;
        }
      case "delete":
        {
          Path p = new Path();
          p.moveTo(-30, 0);
          p.lineTo(-12, -22);
          p.quadTo(-9, -25, -5, -25);
          p.lineTo(24, -25);
          p.quadTo(31, -25, 31, -18);
          p.lineTo(31, 18);
          p.quadTo(31, 25, 24, 25);
          p.lineTo(-5, 25);
          p.quadTo(-9, 25, -12, 22);
          p.close();
          stroke(4.5f);
          c.drawPath(p, paint);
          c.drawLine(-3, -9, 14, 9, paint);
          c.drawLine(-3, 9, 14, -9, paint);
          break;
        }
      case "return":
        {
          if (imeMode && !enterLabel.isEmpty()) {
            // 0xfffffffe: pure white on the blue key, outside the dark-theme colour mapping.
            fill(blueEnter(k) ? 0xfffffffe : Color.BLACK);
            paint.setTypeface(font);
            paint.setTextSize(36);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(enterLabel, 0, 12, paint);
            break;
          }
          stroke(4.5f);
          Path p = new Path();
          p.moveTo(1, -26);
          p.lineTo(22, -26);
          p.quadTo(30, -26, 30, -18);
          p.lineTo(30, -3);
          p.quadTo(30, 5, 22, 5);
          p.lineTo(-30, 5);
          c.drawPath(p, paint);
          c.drawLine(-30, 5, -12, -13, paint);
          c.drawLine(-30, 5, -12, 23, paint);
          break;
        }
    }
    c.restore();
  }

  /**
   * A grinning face drawn in code with iOS-like proportions: a firm outline, small round eyes and
   * a wide half-moon mouth whose lower part is filled, without a separate teeth arc.
   */
  private void drawEmoji(Canvas c, float x, float y) {
    c.save();
    c.translate(x, y);
    c.scale(glyphX, glyphY);
    fill(Color.BLACK);
    c.drawCircle(0, 0, 39, paint);
    fill(Color.TRANSPARENT);
    paint.setColor(settings.boardColor(false) | 0xff000000);
    c.drawOval(new RectF(-15, -15.5f, -6, -4.5f), paint);
    c.drawOval(new RectF(6, -15.5f, 15, -4.5f), paint);
    Path mouth = new Path();
    mouth.moveTo(-24, 4);
    mouth.quadTo(0, 10, 24, 4);
    mouth.cubicTo(23.5f, 19, 13, 24.5f, 0, 24.5f);
    mouth.cubicTo(-13, 24.5f, -23.5f, 19, -24, 4);
    mouth.close();
    c.save();
    c.clipPath(mouth);
    Path lower = new Path();
    lower.moveTo(-30, 10.5f);
    lower.quadTo(0, 15.5f, 30, 10.5f);
    lower.lineTo(30, 30);
    lower.lineTo(-30, 30);
    lower.close();
    c.drawPath(lower, paint);
    c.restore();
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(4.2f);
    c.drawPath(mouth, paint);
    c.restore();
  }

  private void drawMicrophone(Canvas c, float x, float y) {
    // iOS keeps the dictation key neutral while listening (no red): the glyph fills in and sits
    // on a key-coloured disc, and the strip shows the listening status.
    boolean listening = dictation != null;
    if (listening) {
      fill(Color.WHITE);
      paint.setShadowLayer(3, 0, 1.5f, 0x40000000);
      c.save();
      c.scale(glyphX, glyphY, x, y);
      c.drawCircle(x, y, 56, paint);
      c.restore();
      paint.clearShadowLayer();
    }
    glyphs(c, x, y);
    c.translate(x, y);
    if (listening) {
      fill(Color.BLACK);
      c.drawRoundRect(new RectF(-14.4f, -41.4f, 14.4f, 16.4f), 14.4f, 14.4f, paint);
    }
    stroke(4.8f);
    c.drawRoundRect(new RectF(-12, -39, 12, 14), 13, 13, paint);
    Path p = new Path();
    p.moveTo(-25, -7);
    p.lineTo(-25, 6);
    p.cubicTo(-25, 42, 25, 42, 25, 6);
    p.lineTo(25, -7);
    c.drawPath(p, paint);
    c.drawLine(0, 31, 0, 40, paint);
    c.drawLine(-17, 40, 17, 40, paint);
    c.restore();
  }

  private void drawPopup(Canvas c) {
    Popup popup = open;
    if (popup == null) return;
    fill(isDark() ? 0xff454545 : Color.WHITE);
    if (settings.skin() != null) paint.setColor(settings.skin().popup);
    paint.setShadowLayer(14, 0, 3, 0x40000000);
    c.drawRoundRect(popup.rect, 52, 52, paint);
    paint.clearShadowLayer();
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.5f);
    paint.setColor(isDark() ? 0x30ffffff : 0x16000000);
    c.drawRoundRect(popup.rect, 52, 52, paint);
    for (int i = 0; i < popup.cells.size(); i++) {
      Key cell = popup.cells.get(i);
      if (i == popupSelection) {
        fill(Color.rgb(230, 230, 234));
        c.drawRoundRect(cell.rect, 32, 32, paint);
      }
      String value = upper ? cell.label : cell.label.toLowerCase(locale());
      fill(Color.BLACK);
      paint.setTypeface(font);
      paint.setTextSize(64);
      paint.setTextAlign(Paint.Align.CENTER);
      Paint.FontMetrics metrics = paint.getFontMetrics();
      glyphs(c, cell.rect.centerX(), cell.rect.centerY());
      c.drawText(value, cell.rect.centerX(), cell.rect.centerY() - (metrics.ascent + metrics.descent) / 2, paint);
      c.restore();
    }
  }

  private Popup open;
  private Key popupSource;

  private void openPopup(String key) {
    Popup base = popups().get(key);
    if (base == null) return;
    popupSource = pressed;
    open = arranged() && pressed != null && pressed.label.equals(key)
        ? new Popup(pressed, base.own, base.more, base.preferred) : base;
    popupKey = key;
    popupShownAt = android.os.SystemClock.uptimeMillis();
    popupSelection = open.initial;
    longPressed = true;
    if (imeMode) output.popup(true);
    invalidate();
  }

  private long emojiHoldMs() {
    return Math.max(450, settings.number("long_press", 360));
  }

  /** Cover row gaps with deterministic nearest-key targets, independently of the drawn caps. */
  public int[][] correctionLayout() {
    List<Integer> codes = new ArrayList<>(), rectangles = new ArrayList<>();
    for (Key k : keys("letters")) {
      String label = k.label;
      if (label.equals("space")) label = " ";
      if (label.length() != 1) continue;
      codes.add((int) Character.toLowerCase(label.charAt(0)));
      Collections.addAll(
          rectangles,
          Math.round(k.rect.left),
          Math.round(k.rect.top - PANEL_TOP),
          Math.round(k.rect.width()),
          Math.round(k.rect.height()));
    }
    return new int[][] {
      codes.stream().mapToInt(Integer::intValue).toArray(),
      rectangles.stream().mapToInt(Integer::intValue).toArray()
    };
  }

  private Key hit(float x, float y) {
    if (x < 0 || x > W || y < (arranged() ? 1672 : 1696) - numberRoom()
        || y >= (arranged() ? H : 2355)) return null;
    List<Key> keys = visibleKeys();
    float rowY = 0, bestY = Float.MAX_VALUE;
    for (Key key : keys) {
      float dy = Math.abs(y - key.rect.centerY());
      if (dy < bestY) {
        bestY = dy;
        rowY = key.rect.centerY();
      }
    }
    Key nearest = null;
    float bestEdge = Float.MAX_VALUE, bestCenter = Float.MAX_VALUE;
    for (Key key : keys) {
      if (Math.abs(key.rect.centerY() - rowY) > 1) continue;
      float edge = Math.max(0, Math.max(key.rect.left - x, x - key.rect.right));
      float center = Math.abs(x - key.rect.centerX());
      if (edge < bestEdge || (edge == bestEdge && center < bestCenter)) {
        nearest = key;
        bestEdge = edge;
        bestCenter = center;
      }
    }
    return nearest;
  }

  private void playKeySound() {
    float volume = settings.number("sound_volume", 30) / 100f;
    String profile = settings.text("sound_profile", "system");
    if (!profile.equals("system")) {
      KeySounds.play(profile, volume);
      return;
    }
    ((android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE))
        .playSoundEffect(
            pressed.label.equals("delete") ? android.media.AudioManager.FX_KEYPRESS_DELETE
                : pressed.label.equals("space") ? android.media.AudioManager.FX_KEYPRESS_SPACEBAR
                : pressed.label.equals("return") ? android.media.AudioManager.FX_KEYPRESS_RETURN
                : android.media.AudioManager.FX_KEYPRESS_STANDARD,
            volume);
  }

  private void scheduleAccent(Key key) {
    if (key != null && key.rect.top >= 1660 && popups().containsKey(key.label))
      handler.postDelayed(
          () -> {
            if (pressed == key && !longPressed) openPopup(key.label);
          },
          settings.number("long_press", 360));
  }

  private final Runnable repeatDelete =
      new Runnable() {
        @Override
        public void run() {
          if (pressed != null && pressed.label.equals("delete")) {
            boolean words = imeMode && !privateEditor && ++deleteRepeats > 14;
            if (words) output.deleteWord();
            else erase();
            int delay = settings.number("delete_repeat", 65);
            handler.postDelayed(this, words ? Math.max(delay, 190) : delay);
          }
        }
      };

  private void erase() {
    if (imeMode) {
      output.delete();
      return;
    }
    if (input.length() > 0) {
      java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\X").matcher(input);
      int start = 0;
      while (matcher.find()) start = matcher.start();
      input.delete(start, input.length());
    }
    updateDescription();
    invalidate();
  }

  private void updateDescription() {
    setContentDescription(
        imeMode ? getContext().getString(R.string.keyboard_description) : getContext().getString(R.string.preview_input_description, input));
  }

  /** Autocorrection judges touches against the portrait layout, so translate them to it. */
  private void toBaseGeometry(Key key) {
    if (!arranged() || key == null) return;
    for (Key base : keys(page))
      if (base.label.equals(key.label)) {
        float dx = (touchX - key.rect.centerX()) / key.rect.width();
        float dy = (touchY - key.rect.centerY()) / key.rect.height();
        touchX = base.rect.centerX() + Math.max(-.5f, Math.min(.5f, dx)) * base.rect.width();
        touchY = base.rect.centerY() + Math.max(-.5f, Math.min(.5f, dy)) * base.rect.height();
        return;
      }
  }

  private void commit(Key key) {
    toBaseGeometry(key);
    switch (key.label) {
      case "shift":
        {
          long now = System.currentTimeMillis();
          if (now - lastShift < settings.number("shift_double", 330)) {
            caps = true;
            upper = true;
          } else {
            upper = !upper;
            caps = false;
          }
          lastShift = now;
          break;
        }
      case "delete":
        break; // initial deletion happens on DOWN, then repeat
      case "space":
        emit(" ");
        if (!numericEditor && !page.equals("letters")) page = "letters";
        break;
      case "return":
        if (imeMode) output.enter();
        else emit("\n");
        upper = true;
        break;
      case "123":
        page = "numbers";
        break;
      case "#+=":
        page = "symbols";
        break;
      case "ABC":
        page = "letters";
        break;
      default:
        boolean contraction = !page.equals("letters") && !numericEditor && afterLetter
            && (key.label.equals("'") || key.label.equals("\u2019") || key.label.equals("-"));
        emit(
            upper || !page.equals("letters")
                ? key.label
                : key.label.toLowerCase(locale()));
        if (!caps) upper = false;
        if (contraction) page = "letters";
    }
    updateDescription();
    invalidate();
  }

  // Hold or drag from 123, lift on a symbol, and the letters come back.
  private static final long SYMBOL_HOLD_MS = 220;
  private static final float SYMBOL_DRAG = 40;
  private boolean symbolArmed, symbolSliding;
  private float slideX, slideY;

  private void openSymbolSlide() {
    if (!symbolArmed) return;
    handler.removeCallbacksAndMessages(null);
    symbolArmed = false;
    symbolSliding = true;
    longPressed = true;
    page = "numbers";
    pressed = null;
    trace.clear();
    trace.add(new float[] {slideX, slideY});
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    updateDescription();
    invalidate();
  }

  private void slideTo(float x, float y) {
    trace.add(new float[] {x, y});
    Key next = hit(x, y);
    if (next != pressed) {
      pressed = next;
      pressShownAt = android.os.SystemClock.uptimeMillis();
      // Passing over #+= or 123 flips between the two symbol pages without lifting.
      if (next != null && (next.label.equals("#+=") || next.label.equals("123"))) {
        page = next.label.equals("123") ? "numbers" : "symbols";
        pressed = hit(x, y);
        tap();
      }
    }
    invalidate();
  }

  private void finishSymbolSlide() {
    Key chosen = pressed;
    symbolSliding = false;
    pressed = null;
    trace.clear();
    if (chosen != null && (chosen.label.length() == 1 || chosen.label.equals("space"))) {
      tap();
      commit(chosen);
    }
    page = "letters";
    updateDescription();
    invalidate();
  }

  private void resetSymbolSlide() {
    if (symbolSliding) {
      page = "letters";
      pressed = null;
      trace.clear();
    }
    symbolArmed = false;
    symbolSliding = false;
  }

  private boolean swipeAllowed() {
    return imeMode && !privateEditor && !emojiSearch && !addressKeys && !split() && page.equals("letters")
        && settings.enabled("swipe", true);
  }

  private void endSwipe() {
    swiping = false;
    swipeCandidate = false;
    trace.clear();
  }

  private void finishSwipe() {
    Map<Integer, float[]> centers = new HashMap<>();
    for (Key k : pageKeys("letters"))
      if (k.label.length() == 1 && Character.isLetter(k.label.charAt(0)))
        centers.put((int) Character.toLowerCase(k.label.charAt(0)),
            new float[] {k.rect.centerX(), k.rect.centerY()});
    SwipeDecoder decoder = SwipeDecoder.get(getContext(), settings.language());
    List<String> found = decoder == null ? List.of() : decoder.decode(trace, centers, KEY_WIDTH, 4);
    endSwipe();
    if (found.isEmpty()) return;
    List<String> cased = new ArrayList<>();
    for (String word : found) {
      if (caps) word = word.toUpperCase(locale());
      else if (upper) word = word.substring(0, 1).toUpperCase(locale()) + word.substring(1);
      cased.add(word);
    }
    if (!caps) upper = false;
    output.swipe(cased.get(0), cased.subList(1, cased.size()));
  }

  private final Path ribbon = new Path();

  private void drawTrace(Canvas c) {
    if ((!swiping && !symbolSliding) || trace.size() < 2) return;
    // Only the newest stretch of the path is shown, so the tail follows the finger.
    int first = trace.size() - 1;
    float length = 0;
    while (first > 0 && length < 720) {
      length += (float) Math.hypot(trace.get(first)[0] - trace.get(first - 1)[0],
          trace.get(first)[1] - trace.get(first - 1)[1]);
      first--;
    }
    boolean light = !settings.dark();
    drawRibbon(c, first, 38, light ? 0x22000000 : 0x30ffffff);
    drawRibbon(c, first, 20, light ? 0xd91c1c1e : 0xf2ffffff);
  }

  private void drawRibbon(Canvas c, int first, float width, int color) {
    int n = trace.size() - first;
    float[] left = new float[n * 2], right = new float[n * 2];
    for (int i = 0; i < n; i++) {
      float[] before = trace.get(first + Math.max(0, i - 1)),
          after = trace.get(first + Math.min(n - 1, i + 1)), at = trace.get(first + i);
      float dx = after[0] - before[0], dy = after[1] - before[1];
      float d = (float) Math.max(0.001, Math.hypot(dx, dy));
      float half = width / 2 * (i + 1f) / n;
      left[i * 2] = at[0] - dy / d * half;
      left[i * 2 + 1] = at[1] + dx / d * half;
      right[i * 2] = at[0] + dy / d * half;
      right[i * 2 + 1] = at[1] - dx / d * half;
    }
    ribbon.rewind();
    ribbon.setFillType(Path.FillType.WINDING);
    ribbon.moveTo(left[0], left[1]);
    for (int i = 1; i < n; i++) ribbon.lineTo(left[i * 2], left[i * 2 + 1]);
    for (int i = n - 1; i >= 0; i--) ribbon.lineTo(right[i * 2], right[i * 2 + 1]);
    ribbon.close();
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(color);
    c.drawPath(ribbon, paint);
    float[] tip = trace.get(trace.size() - 1);
    c.drawCircle(tip[0], tip[1], width / 2, paint);
  }

  private static final long TOGETHER_MS = 160;
  private static final float SPLIT_SWIPE = 110;
  private boolean pairing, swallowing;
  private final int[] pairIds = new int[2];
  private final float[][] pairStart = new float[2][];
  private final Key[] pairKeys = new Key[2];

  private float boardX(float pixels) {
    return (pixels / scale - offsetX) / widthFactor;
  }

  private float boardY(float pixels) {
    return (pixels / scale - shiftY - H * (1 - boardHeight)) / boardHeight;
  }

  /**
   * Two fingers that land together in the middle are held back: dragged down they toggle the split
   * keyboard, lifted they type both keys as usual.
   */
  private boolean splitGesture(MotionEvent e) {
    int action = e.getActionMasked();
    if (swallowing) {
      if (action == MotionEvent.ACTION_DOWN) swallowing = false;
      else {
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
          swallowing = false;
        return true;
      }
    }
    if (!pairing) {
      if (action != MotionEvent.ACTION_POINTER_DOWN || e.getPointerCount() != 2) return false;
      boolean joining = split();
      if (!imeMode || emojiSearch || popupKey != null || swiping || pressed == null
          || e.getEventTime() - e.getDownTime() > (joining ? PUSH_WINDOW_MS : TOGETHER_MS))
        return false;
      int second = e.getActionIndex(), first = e.findPointerIndex(activePointer);
      if (first < 0 || first == second) return false;
      for (int i : new int[] {first, second}) {
        float x = boardX(e.getX(i)), y = boardY(e.getY(i));
        if (y < 1660 || (!joining && (x < W * .2f || x > W * .8f))) return false;
      }
      if (joining) {
        // Pushing needs one finger on each half, both on typing keys.
        float a = boardX(e.getX(first)), b = boardX(e.getX(second));
        Key other = hit(b, boardY(e.getY(second)));
        if ((a < W / 2) == (b < W / 2) || !typingKey(pressed) || !typingKey(other)) return false;
      }
      handler.removeCallbacksAndMessages(null);
      pairing = true;
      for (int i = 0; i < 2; i++) {
        int pointer = i == 0 ? first : second;
        pairIds[i] = e.getPointerId(pointer);
        pairStart[i] = new float[] {boardX(e.getX(pointer)), boardY(e.getY(pointer))};
      }
      pairKeys[0] = pressed;
      pairKeys[1] = hit(pairStart[1][0], pairStart[1][1]);
      pressed = null;
      activePointer = -1;
      endSwipe();
      tap();
      pushLeft = pushRight = 0;
      invalidate();
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE && split()) {
      float left = 0, right = 0;
      for (int i = 0; i < 2; i++) {
        int pointer = e.findPointerIndex(pairIds[i]);
        if (pointer < 0) return true;
        float moved = boardX(e.getX(pointer)) - pairStart[i][0];
        if (pairStart[i][0] < W / 2) left = Math.max(0, moved);
        else right = Math.max(0, -moved);
      }
      // Both thumbs have to travel inwards, so ordinary typing never moves the halves.
      if (!pushing && (left < PUSH_START || right < PUSH_START)) return true;
      pushing = true;
      pushLeft = Math.min(left, W / 5);
      pushRight = Math.min(right, W / 5);
      if (pushLeft + pushRight >= (settings.landscape() ? 190 : 130)) {
        pairing = pushing = false;
        swallowing = true;
        pushLeft = pushRight = 0;
        joinHalves();
      }
      invalidate();
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE) {
      for (int i = 0; i < 2; i++) {
        int pointer = e.findPointerIndex(pairIds[i]);
        if (pointer < 0) return true;
        float down = boardY(e.getY(pointer)) - pairStart[i][1];
        if (down < SPLIT_SWIPE || Math.abs(boardX(e.getX(pointer)) - pairStart[i][0]) > down)
          return true;
      }
      pairing = false;
      swallowing = true;
      toggleSplit();
      return true;
    }
    // A further finger ends the wait and is then handled as ordinary typing.
    boolean another = action == MotionEvent.ACTION_POINTER_DOWN, pushed = pushing;
    pairing = pushing = false;
    pushLeft = pushRight = 0;
    swallowing = !another && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
    if (action != MotionEvent.ACTION_CANCEL && !pushed)
      for (int i = 0; i < 2; i++)
        if (pairKeys[i] != null) {
          touchX = pairStart[i][0];
          touchY = pairStart[i][1];
          if (pairKeys[i].label.equals("delete")) erase();
          else commit(pairKeys[i]);
        }
    invalidate();
    return !another;
  }

  private static final long PUSH_WINDOW_MS = 300;
  private static final float PUSH_START = 45;
  private boolean pushing;
  private float pushLeft, pushRight;

  private static boolean typingKey(Key k) {
    return k != null && (k.label.length() == 1 || k.label.equals("space"));
  }

  private void joinHalves() {
    toggleSplit();
    KeySounds.play("snap", Math.min(1f, settings.number("sound_volume", 30) * 1.5f / 100f));
    performHapticFeedback(HapticFeedbackConstants.CONFIRM);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (splitGesture(e)) return true;
    int action = e.getActionMasked(), index = e.getActionIndex();
    if (action == MotionEvent.ACTION_MOVE) {
      index = e.findPointerIndex(activePointer);
      if (index < 0) return true;
    }
    if (action == MotionEvent.ACTION_POINTER_DOWN) {
      if (popupKey != null) return true;
      handler.removeCallbacksAndMessages(null);
      symbolArmed = false;
      if (symbolSliding) finishSymbolSlide();
      else if (swiping) finishSwipe();
      else if (pressed != null && !longPressed) commit(pressed);
      if (emojiDown) {
        emojiDown = false;
        output.emoji();
        return true;
      }
      pressed = null;
      action = MotionEvent.ACTION_DOWN;
    } else if (action == MotionEvent.ACTION_POINTER_UP) {
      if (e.getPointerId(index) != activePointer) return true;
      action = MotionEvent.ACTION_UP;
    }
    if (action == MotionEvent.ACTION_UP
        && activePointer >= 0
        && e.getPointerId(index) != activePointer) return true;
    float x = (e.getX(index) / scale - offsetX) / widthFactor,
        screenY = e.getY(index) / scale,
        y = (screenY - shiftY - H * (1 - boardHeight)) / boardHeight;
    touchX = x;
    touchY = y;
    if (action == MotionEvent.ACTION_DOWN) {
      activePointer = e.getPointerId(index);
      if (!imeMode && screenY >= 650 && screenY <= 750) {
        getContext()
            .startActivity(new android.content.Intent(getContext(), SettingsActivity.class));
        return true;
      }
      if (!imeMode && screenY >= 390 && screenY <= 478) {
        for (int i = 0; i < CONTROLS.length; i++)
          if (controlRect(i).contains(x, screenY)) {
            if (i < 3) showPreview(new String[] {"letters", "numbers", "symbols"}[i]);
            else showPreview("accent-" + controlPopup(i).toLowerCase(Locale.ROOT));
            performClick();
            return true;
          }
      }

      if (popupKey != null) {
        updatePopupSelection(x, y);
        invalidate();
        return true;
      }
      if (widthFactor < 1 && (x < 0 || x > W) && y >= 1696) {
        String side = offsetX > 0 ? "right" : "left";
        settings.prefs.edit().putString("one_handed",
            y < 2020 ? "off" : side.equals("left") ? "right" : "left").apply();
        activePointer = -1;
        return true;
      }
      deleteStartX = x;
      deleteSwiping = false;
      stripSlot = stripSlotAt(x, y);
      if (stripSlot >= 0) {
        pressed = null;
        tap();
        invalidate();
        return true;
      }
      boolean arranged = arranged();
      if (arranged) visibleKeys(); // makes sure the utility key positions are current
      boolean micKey = arranged ? micSlot.contains(x, y) : y >= 2370 && x > 970;
      boolean emojiKey = arranged ? emojiSlot.contains(x, y) : y >= 2370 && x < 220;
      if (arranged ? micKey || emojiKey : y >= 2370) {
        if (micKey && imeMode) {
          if (!privateEditor && !emojiSearch) output.dictate();
        }
        else if (micKey)
          Toast.makeText(
                  getContext(), getContext().getString(R.string.preview_no_dictation), Toast.LENGTH_SHORT)
              .show();
        else if (emojiKey && imeMode && privateEditor) output.keyboardPicker();
        else if (emojiKey && settings.enabled("emoji", true) && !privateEditor) {
          if (imeMode) {
            // Open emoji on release; a hold lists the other keyboards instead. The choice is made
            // at release from the touch's own timestamps, so a busy main thread that delivers the
            // release late cannot turn a tap into a hold. The haptic only marks the hold.
            emojiDown = true;
            longPressed = false;
            handler.postDelayed(
                () -> {
                  if (emojiDown) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                },
                emojiHoldMs());
            return true;
          }
          emojiMode = true;
          invalidate();
          EmojiPanel.show(
              getContext(),
              settings,
              value -> {
                input.append(value);
                updateDescription();
                invalidate();
              },
              this::erase,
              () -> {
                emojiMode = false;
                invalidate();
              });
        }
        return true;
      }
      pressed = hit(x, y);
      pressShownAt = android.os.SystemClock.uptimeMillis();
      longPressed = false;
      resetSymbolSlide();
      spaceX = x;
      slidingText = pressed != null && pressed.label.length() == 1;
      endSwipe();
      swipeCandidate = slidingText && swipeAllowed() && Character.isLetter(pressed.label.charAt(0));
      if (swipeCandidate) {
        trace.add(new float[] {x, y});
        SwipeDecoder.get(getContext(), settings.language()); // start loading in the background
      }
      if (pressed != null) {
        tap();
        if (settings.enabled("sound", false)) playKeySound();
        if (pressed.label.equals("delete")) {
          deleteRepeats = 0;
          erase();
          handler.postDelayed(repeatDelete, settings.number("delete_delay", 380));
        } else if (imeMode && pressed.label.equals("space"))
          handler.postDelayed(
              () -> {
                if (pressed != null && pressed.label.equals("space") && !longPressed) {
                  longPressed = true;
                  output.next();
                }
              },
              Math.max(450, settings.number("long_press", 360)));
        else if (imeMode && pressed.label.equals("123") && page.equals("letters")) {
          symbolArmed = true;
          slideX = x;
          slideY = y;
          handler.postDelayed(this::openSymbolSlide, SYMBOL_HOLD_MS);
        } else if (imeMode && pressed.label.equals("ABC")) {
          Key held = pressed;
          handler.postDelayed(
              () -> {
                if (pressed == held && !longPressed) {
                  longPressed = true;
                  performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                  String name = settings.nextTheme();
                  Toast.makeText(getContext(), getContext().getString(R.string.theme) + ": " + name,
                      Toast.LENGTH_SHORT).show();
                }
              },
              600);
        } else scheduleAccent(pressed);
        invalidate();
      }
      return true;
    }
    if (action == MotionEvent.ACTION_MOVE) {
      if (stripSlot >= 0) {
        if (stripSlotAt(x, y) != stripSlot) {
          stripSlot = -1;
          invalidate();
        }
        return true;
      }
      if (imeMode && !privateEditor && pressed != null && pressed.label.equals("delete")
          && (deleteSwiping ? deleteStartX - x > 120 : deleteStartX - x > 140)) {
        handler.removeCallbacksAndMessages(null);
        deleteSwiping = true;
        longPressed = true;
        deleteStartX = x;
        output.deleteWord();
        tap();
        return true;
      }
      if (deleteSwiping) {
        if (x - deleteStartX > 120) {
          deleteStartX = x;
          output.undoDelete();
          tap();
        }
        return true;
      }
      if (symbolArmed && Math.hypot(x - slideX, y - slideY) > SYMBOL_DRAG) openSymbolSlide();
      if (symbolSliding) {
        slideTo(x, y);
        return true;
      }
      if (swipeCandidate && popupKey == null) {
        for (int h = 0; h < e.getHistorySize(); h++)
          trace.add(new float[] {(e.getHistoricalX(index, h) / scale - offsetX) / widthFactor,
              (e.getHistoricalY(index, h) / scale - shiftY - H * (1 - boardHeight)) / boardHeight});
        trace.add(new float[] {x, y});
        if (!swiping && Math.hypot(x - trace.get(0)[0], y - trace.get(0)[1]) > SWIPE_START) {
          swiping = true;
          handler.removeCallbacksAndMessages(null);
          pressed = null;
        }
        if (swiping) {
          invalidate();
          return true;
        }
      }
      if (popupKey != null) {
        updatePopupSelection(x, y);
        invalidate();
      } else if (imeMode
          && pressed != null
          && pressed.label.equals("space")
          && Math.abs(x - spaceX) > 42) {
        int direction = x > spaceX ? 1 : -1;
        output.cursor(direction);
        spaceX = x;
        longPressed = true;
      } else if (slidingText && !longPressed) {
        // Keep slight drift on the same key; allow intentional correction to its neighbour.
        if (pressed == null
            || x < pressed.rect.left - 22
            || x > pressed.rect.right + 22
            || y < pressed.rect.top - 28
            || y > pressed.rect.bottom + 28) {
          Key next = hit(x, y);
          if (next != null && next.label.length() != 1) next = null;
          if (next != pressed) {
            handler.removeCallbacksAndMessages(null);
            pressed = next;
            scheduleAccent(next);
            invalidate();
          }
        }
      } else if (pressed != null
          && (x < pressed.rect.left - 30
              || x > pressed.rect.right + 30
              || y < pressed.rect.top - 35
              || y > pressed.rect.bottom + 35)) {
        handler.removeCallbacksAndMessages(null);
        pressed = null;
        invalidate();
      }
      return true;
    }
    if (action == MotionEvent.ACTION_UP) {
      handler.removeCallbacksAndMessages(null);
      if (emojiDown) {
        emojiDown = false;
        activePointer = -1;
        if (e.getEventTime() - e.getDownTime() >= emojiHoldMs()) output.holdMenu();
        else output.emoji();
        return true;
      }
      if (stripSlot >= 0) {
        int slot = stripSlot;
        stripSlot = -1;
        activePointer = -1;
        selectStripSlot(slot);
        invalidate();
        return true;
      }
      symbolArmed = false;
      if (symbolSliding) {
        slideTo(x, y);
        finishSymbolSlide();
        activePointer = -1;
        performClick();
        return true;
      }
      if (swiping) {
        finishSwipe();
        activePointer = -1;
        invalidate();
        return true;
      }
      swipeCandidate = false;
      if (popupKey != null) {
        Popup popup = open;
        String value = popup.cells.get(popupSelection).label;
        toBaseGeometry(popupSource);
        emit(upper ? value : value.toLowerCase(locale()));
        popupKey = null;
        if (imeMode) output.popup(false);
        if (!caps) upper = false;
        updateDescription();
      } else if (pressed != null && !longPressed) commit(pressed);
      boolean deleted = pressed != null && pressed.label.equals("delete");
      pressed = null;
      activePointer = -1;
      if (imeMode && deleted) output.shiftCheck();
      performClick();
      invalidate();
      return true;
    }
    if (action == MotionEvent.ACTION_CANCEL) {
      handler.removeCallbacksAndMessages(null);
      resetSymbolSlide();
      endSwipe();
      emojiDown = false;
      stripSlot = -1;
      pressed = null;
      activePointer = -1;
      popupKey = null;
      if (imeMode) output.popup(false);
      invalidate();
      return true;
    }
    return true;
  }

  private void updatePopupSelection(float x, float y) {
    Popup popup = open;
    // The finger rests below the popup, so the nearest row is chosen first, then the nearest cell.
    float lowest = popup.cells.get(0).rect.top, row = 0;
    if (y < lowest) {
      float best = Float.MAX_VALUE;
      for (Key cell : popup.cells) {
        float distance = Math.abs(cell.rect.centerY() - y);
        if (distance < best) {
          best = distance;
          row = cell.rect.top;
        }
      }
    } else row = lowest;
    float best = Float.MAX_VALUE;
    for (int i = 0; i < popup.cells.size(); i++) {
      if (popup.cells.get(i).rect.top != row) continue;
      float distance = Math.abs(popup.cells.get(i).rect.centerX() - x);
      if (distance < best) {
        best = distance;
        popupSelection = i;
      }
    }
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    settings.prefs.registerOnSharedPreferenceChangeListener(settingsListener);
  }

  @Override
  protected void onDetachedFromWindow() {
    settings.prefs.unregisterOnSharedPreferenceChangeListener(settingsListener);
    handler.removeCallbacksAndMessages(null);
    super.onDetachedFromWindow();
  }
}
