// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;

/** Exercises the actual IME/editor connection; requires opt-in and refuses physical devices. */
@RunWith(AndroidJUnit4.class)
public final class ImeCompatibilityTest {
  private Instrumentation instrumentation;
  private Context context;
  private TypingActivity activity;
  private String originalIme, component, originalErrorDialogs;
  private boolean originallyEnabled;
  private SharedPreferences prefs;
  private Map<String, ?> originalPrefs;
  private JSONArray letterKeys, numberKeys;

  @Before
  public void start() throws Exception {
    assumeTrue("IME switching must be explicitly enabled for a disposable emulator",
        "true".equals(InstrumentationRegistry.getArguments().getString("allowImeSwitch")));
    assumeTrue("Refusing to change a physical device keyboard",
        Build.HARDWARE.equals("ranchu") || Build.HARDWARE.equals("goldfish"));
    instrumentation = InstrumentationRegistry.getInstrumentation();
    context = instrumentation.getTargetContext();
    var automation = instrumentation.getUiAutomation();
    var info = automation.getServiceInfo();
    info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
    automation.setServiceInfo(info);
    component = new ComponentName(context, KeyboardService.class).flattenToShortString();
    originalIme = shell("settings get secure default_input_method").trim();
    originallyEnabled = shell("settings get secure enabled_input_methods").contains(component);
    // Slow CI emulators show system "isn't responding" dialogs (Pixel Launcher) that take the
    // window and keyboard focus mid-test. This disposable emulator hides them while we run.
    originalErrorDialogs = shell("settings get global hide_error_dialogs").trim();
    shell("settings put global hide_error_dialogs 1");
    prefs = new KeyboardSettings(context).prefs;
    originalPrefs = new HashMap<>(prefs.getAll());
    prefs.edit().clear().putString("language", "en").putString("layout_en", "QWERTY")
        .putBoolean("autocorrect", false).putBoolean("suggestions", false)
        .putBoolean("auto_caps", false).putBoolean("double_space", false)
        .putBoolean("key_preview", false).commit();
    try (var input = context.getAssets().open("geometry.json")) {
      JSONObject states = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8))
          .getJSONObject("states");
      letterKeys = states.getJSONArray("letters");
      numberKeys = states.getJSONArray("numbers");
    }
    activity = (TypingActivity) instrumentation.startActivitySync(
        new Intent(context, TypingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    String enabled = shell("ime enable " + quote(component));
    String selected = shell("ime set " + quote(component));
    long deadline = SystemClock.uptimeMillis() + 5000;
    String current;
    do {
      current = shell("settings get secure default_input_method").trim();
      if (component.equals(current)) break;
      SystemClock.sleep(50);
    } while (SystemClock.uptimeMillis() < deadline);
    assertEquals("Enable: " + enabled + "; select: " + selected, component, current);
  }

  @After
  public void restore() throws Exception {
    if (instrumentation == null) return;
    if (activity != null) instrumentation.runOnMainSync(activity::finish);
    try {
      if (originalIme != null && !originalIme.isEmpty() && !originalIme.equals("null"))
        shell("ime set " + quote(originalIme));
      if (!originallyEnabled && component != null) shell("ime disable " + quote(component));
      if (originalErrorDialogs != null) {
        if (originalErrorDialogs.equals("null") || originalErrorDialogs.isEmpty())
          shell("settings delete global hide_error_dialogs");
        else if (originalErrorDialogs.matches("[0-9]+"))
          shell("settings put global hide_error_dialogs " + originalErrorDialogs);
      }
    } finally {
      if (prefs != null && originalPrefs != null) {
        SharedPreferences.Editor edit = prefs.edit().clear();
        for (var entry : originalPrefs.entrySet()) {
          Object value = entry.getValue();
          if (value instanceof String) edit.putString(entry.getKey(), (String) value);
          else if (value instanceof Boolean) edit.putBoolean(entry.getKey(), (Boolean) value);
          else if (value instanceof Integer) edit.putInt(entry.getKey(), (Integer) value);
          else if (value instanceof Long) edit.putLong(entry.getKey(), (Long) value);
          else if (value instanceof Float) edit.putFloat(entry.getKey(), (Float) value);
          else if (value instanceof Set) edit.putStringSet(entry.getKey(), (Set<String>) value);
        }
        edit.commit();
      }
    }
  }

  // UiAutomation executes argv directly, without a shell interpreting quote characters.
  private static String quote(String value) {
    if (!value.matches("[A-Za-z0-9_.$/]+")) throw new IllegalArgumentException("Invalid component");
    return value;
  }

  private String shell(String command) throws IOException {
    try (var input = new ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.getUiAutomation().executeShellCommand(command))) {
      return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private EditText find(View view, String description) {
    if (view instanceof EditText && description.contentEquals(view.getContentDescription()))
      return (EditText) view;
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        EditText found = find(group.getChildAt(i), description);
        if (found != null) return found;
      }
    }
    return null;
  }

  private EditText focus(int id) {
    AtomicReference<EditText> result = new AtomicReference<>();
    instrumentation.runOnMainSync(() -> {
      EditText field = activity.findViewById(id);
      assertNotNull("Missing editor " + id, field);
      field.requestFocus();
      result.set(field);
    });
    // Android 14 may deliver focus before this editor is served by the input method.
    // A premature showSoftInput is ignored, so wait for the real window/editor connection.
    instrumentation.waitForIdleSync();
    AtomicBoolean served = new AtomicBoolean();
    long serveStart = SystemClock.uptimeMillis(), serveDeadline = serveStart + 10000;
    long nextDialogCheck = serveStart + 2000;
    do {
      instrumentation.runOnMainSync(() -> {
        EditText field = result.get();
        InputMethodManager manager = context.getSystemService(InputMethodManager.class);
        boolean ready = field.hasWindowFocus() && field.hasFocus() && manager.isActive(field);
        served.set(ready);
        if (ready) manager.showSoftInput(field, 0);
      });
      if (served.get()) break;
      // Walking every window's tree is heavy on slow emulators: only after 2 s, twice a second.
      if (SystemClock.uptimeMillis() >= nextDialogCheck) {
        dismissNotRespondingDialogs();
        nextDialogCheck = SystemClock.uptimeMillis() + 500;
      }
      SystemClock.sleep(30);
    } while (SystemClock.uptimeMillis() < serveDeadline);
    if (!served.get()) {
      AtomicReference<String> state = new AtomicReference<>();
      instrumentation.runOnMainSync(() -> {
        EditText field = result.get();
        state.set("windowFocus=" + field.hasWindowFocus() + ", editorFocus=" + field.hasFocus()
            + ", active=" + context.getSystemService(InputMethodManager.class).isActive(field));
      });
      System.out.println("Editor connection timeout: " + state.get());
      try {
        System.out.println(shell("dumpsys input_method"));
        System.out.println(shell("dumpsys window windows"));
        shell("screencap -p /sdcard/Download/ime-compat/editor-connect-failed.png");
      } catch (IOException diagnosticFailure) {
        System.out.println("Could not capture editor diagnostics: " + diagnosticFailure);
      }
      fail("Editor did not connect to the input method: " + state.get());
    }
    waitForSteadyKeyboard();
    return result.get();
  }

  /**
   * The window can be accessible while the IME/scroll animation is still moving it (also after
   * switching to emoji search on a tablet). Send touches only after the on-screen bounds have
   * remained stable.
   */
  private void waitForSteadyKeyboard() {
    Rect previous = keyboardBounds();
    long stableSince = SystemClock.uptimeMillis();
    long deadline = stableSince + 6000;
    while (SystemClock.uptimeMillis() < deadline) {
      SystemClock.sleep(50);
      Rect current = keyboardBounds();
      if (!current.equals(previous)) {
        previous = current;
        stableSince = SystemClock.uptimeMillis();
      }
      if (SystemClock.uptimeMillis() - stableSince >= 350) return;
    }
    fail("IME bounds did not settle before typing");
  }

  /**
   * CI emulators sometimes show a system "Pixel Launcher isn't responding" dialog, which takes
   * the window focus from the test editor. Answer it with Wait, as a person would; it belongs
   * to the system, never to this keyboard.
   */
  private void dismissNotRespondingDialogs() {
    for (AccessibilityWindowInfo window : instrumentation.getUiAutomation().getWindows()) {
      AccessibilityNodeInfo root = window.getRoot();
      if (root == null || context.getPackageName().contentEquals(String.valueOf(root.getPackageName())))
        continue;
      for (AccessibilityNodeInfo wait : root.findAccessibilityNodeInfosByViewId("android:id/aerr_wait")) {
        System.out.println("Dismissing a system not-responding dialog: " + root.getPackageName());
        wait.performAction(AccessibilityNodeInfo.ACTION_CLICK);
      }
    }
  }

  private static void collectTexts(AccessibilityNodeInfo node, StringBuilder out) {
    if (node == null || out.length() > 600) return;
    CharSequence text = node.getText();
    if (text != null && text.length() > 0) out.append('[').append(text).append(']');
    for (int i = 0; i < node.getChildCount(); i++) collectTexts(node.getChild(i), out);
  }

  private AccessibilityNodeInfo findNode(AccessibilityNodeInfo node, String text) {
    if (node == null) return null;
    if (text.equals(String.valueOf(node.getContentDescription())) || text.equals(String.valueOf(node.getText()))) return node;
    for (int i = 0; i < node.getChildCount(); i++) {
      AccessibilityNodeInfo found = findNode(node.getChild(i), text);
      if (found != null) return found;
    }
    return null;
  }

  private AccessibilityNodeInfo imeNode(String text) {
    long deadline = SystemClock.uptimeMillis() + 8000;
    do {
      for (AccessibilityWindowInfo window : instrumentation.getUiAutomation().getWindows()) {
        if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
        AccessibilityNodeInfo node = findNode(window.getRoot(), text);
        if (node != null) return node;
      }
      SystemClock.sleep(50);
    } while (SystemClock.uptimeMillis() < deadline);
    throw new AssertionError("IME node not found: " + text);
  }

  private AccessibilityNodeInfo appNode(String text) {
    long deadline = SystemClock.uptimeMillis() + 8000;
    do {
      for (AccessibilityWindowInfo window : instrumentation.getUiAutomation().getWindows()) {
        if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
        AccessibilityNodeInfo node = findNode(window.getRoot(), text);
        if (node != null) return node;
      }
      SystemClock.sleep(50);
    } while (SystemClock.uptimeMillis() < deadline);
    throw new AssertionError("Application node not found: " + text);
  }

  private Rect keyboardBounds() {
    Rect rect = new Rect();
    imeNode(context.getString(R.string.keyboard_description)).getBoundsInScreen(rect);
    assertTrue("Keyboard width", rect.width() > 0);
    assertTrue("Keyboard height", rect.height() > 0);
    return rect;
  }

  private void tap(float designX, float designY) {
    Rect rect = keyboardBounds();
    float x = rect.left + designX * rect.width() / 1179f;
    float y = rect.top + (designY - 1650) * rect.height() / 906f;
    long down = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      assertTrue("Touch injection rejected", instrumentation.getUiAutomation().injectInputEvent(event, true));
      event.recycle();
      SystemClock.sleep(20);
    }
    instrumentation.waitForIdleSync();
  }

  private void holdSpace() {
    Rect rect = keyboardBounds();
    float x = rect.left + 589f * rect.width() / 1179f;
    float y = rect.top + (2280f - 1650f) * rect.height() / 906f;
    long down = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      assertTrue("Touch injection rejected", instrumentation.getUiAutomation().injectInputEvent(event, true));
      event.recycle();
      if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(800);
    }
    instrumentation.waitForIdleSync();
  }

  private void screenshot(String name) throws IOException {
    shell("mkdir -p /sdcard/Download/ime-compat");
    shell("screencap -p /sdcard/Download/ime-compat/" + name + ".png");
    System.out.println("IME diagnostics " + name + ": " + keyboardBounds()
        + "; windows=" + instrumentation.getUiAutomation().getWindows());
  }

  private void key(String label, boolean numbers) throws Exception {
    if (!numbers) {
      if (label.equals("Y")) label = "Z";
      else if (label.equals("Z")) label = "Y";
    }
    JSONArray keys = numbers ? numberKeys : letterKeys;
    for (int i = 0; i < keys.length(); i++) {
      JSONObject key = keys.getJSONObject(i);
      if (!key.getString("label").equals(label)) continue;
      JSONArray r = key.getJSONArray("rect");
      tap((float) (r.getDouble(0) + r.getDouble(2)) / 2,
          (float) (r.getDouble(1) + r.getDouble(3)) / 2);
      return;
    }
    throw new AssertionError("Unknown key " + label);
  }

  private void expect(EditText field, String expected) {
    AtomicReference<String> actual = new AtomicReference<>();
    long deadline = SystemClock.uptimeMillis() + 3000;
    do {
      instrumentation.runOnMainSync(() -> actual.set(field.getText().toString()));
      if (expected.equals(actual.get())) return;
      SystemClock.sleep(30);
    } while (SystemClock.uptimeMillis() < deadline);
    assertEquals(expected, actual.get());
  }

  @Test
  public void longPressSpaceCyclesAllNineLanguagesAndPreservesPerLanguageLayouts() {
    EditText field = focus(R.id.test_message);
    KeyboardSettings settings = new KeyboardSettings(context);
    instrumentation.runOnMainSync(() -> {
      settings.prefs.edit().putString("language", "en")
          .putString("layout_hu", "QWERTY").putString("layout_fr", "AZERTY").commit();
      java.util.List<String> codes = new java.util.ArrayList<>();
      for (Languages.Language language : Languages.ALL) codes.add(language.code());
      settings.setLanguages(codes);
    });
    instrumentation.waitForIdleSync();
    for (int i = 1; i <= Languages.ALL.size(); i++) {
      focus(R.id.test_message);
      holdSpace();
      String expected = Languages.ALL.get(i % Languages.ALL.size()).code();
      long deadline = SystemClock.uptimeMillis() + 2000;
      while (!expected.equals(settings.language()) && SystemClock.uptimeMillis() < deadline)
        SystemClock.sleep(20);
      assertEquals(expected, settings.language());
      if (expected.equals("hu")) assertEquals("QWERTY", settings.layout());
      if (expected.equals("fr")) assertEquals("AZERTY", settings.layout());
    }
    expect(field, "");
  }

  @Test
  public void noLearningEditorSuppressesTheClipboardOfferAndSuggestionStrip() throws Exception {
    EditText message = focus(R.id.test_message);
    ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
    AtomicReference<ClipData> previous = new AtomicReference<>();
    instrumentation.runOnMainSync(() -> {
      previous.set(clipboard.getPrimaryClip());
      clipboard.setPrimaryClip(ClipData.newPlainText("synthetic test", "SYNTHETIC_CLIPBOARD"));
    });
    prefs.edit().putBoolean("suggestions", true).putBoolean("clipboard_suggest", true).commit();
    try {
      focus(R.id.test_message);
      int offeredHeight = keyboardBounds().height();
      screenshot("clipboard-normal-field");
      focus(R.id.test_password);
      int privateHeight = keyboardBounds().height();
      assertTrue("Positive control: normal field did not show its clipboard strip",
          offeredHeight > privateHeight);
      instrumentation.runOnMainSync(() -> {
        message.setImeOptions(message.getImeOptions()
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        message.setText("synthetic");
        message.setSelection(message.length());
      });
      focus(R.id.test_message);
      screenshot("clipboard-private-field");
      assertEquals("No-learning field must hide suggestions and clipboard", privateHeight,
          keyboardBounds().height());
      key("A", false);
      expect(message, "synthetica");
    } finally {
      prefs.edit().putBoolean("clipboard_suggest", false).commit();
      instrumentation.runOnMainSync(() -> {
        if (previous.get() == null) clipboard.clearPrimaryClip();
        else clipboard.setPrimaryClip(previous.get());
      });
    }
  }

  @Test
  public void decliningSpeechApprovalKeepsTypingLocal() throws Exception {
    EditText field = focus(R.id.test_message);
    int microphoneBefore = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO);
    tap(1072, 2436);
    appNode(context.getString(R.string.speech_consent_title));
    assertTrue(String.valueOf(appNode(context.getString(R.string.speech_consent_message)).getText())
        .contains("upload microphone audio"));
    assertTrue(appNode(context.getString(R.string.speech_consent_decline))
        .performAction(AccessibilityNodeInfo.ACTION_CLICK));
    instrumentation.waitForIdleSync();
    assertFalse(new KeyboardSettings(context).enabled(MicPermissionActivity.CONSENT_KEY, false));
    assertEquals(microphoneBefore, context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO));
    focus(R.id.test_message);
    key("A", false);
    expect(field, "a");
  }

  @Test
  public void stripStaysBetweenWords() throws Exception {
    prefs.edit().putBoolean("suggestions", true).putBoolean("clipboard_suggest", false).commit();
    focus(R.id.test_password);
    EditText field = focus(R.id.test_message);
    int base = keyboardBounds().height();
    key("H", false);
    expect(field, "h");
    int expanded = keyboardBounds().height();
    assertTrue(expanded > base);
    key("space", false);
    expect(field, "h ");
    assertEquals(expanded, keyboardBounds().height());
    SystemClock.sleep(2300);
    assertEquals(base, keyboardBounds().height());
    key("A", false);
    expect(field, "h a");
    assertEquals(expanded, keyboardBounds().height());
    instrumentation.runOnMainSync(() -> field.getText().clear());
    instrumentation.waitForIdleSync();
    SystemClock.sleep(300);
    assertEquals(base, keyboardBounds().height());
  }

  @Test
  public void literalTypingDeleteAndSelectionReplacement() throws Exception {
    EditText field = focus(R.id.test_message);
    for (char ch : "HELLO".toCharArray()) key(String.valueOf(ch), false);
    key("space", false);
    expect(field, "hello ");
    key("delete", false);
    expect(field, "hello");
    instrumentation.runOnMainSync(() -> field.setSelection(1, 4));
    key("A", false);
    expect(field, "hao");
  }

  @Test
  public void numericSearchActionAndEmojiInsertion() throws Exception {
    EditText numeric = focus(R.id.test_number);
    key("1", true); key("2", true); key("3", true);
    expect(numeric, "123");
    EditText search = focus(R.id.test_search);
    AtomicBoolean submitted = new AtomicBoolean();
    instrumentation.runOnMainSync(() -> search.setOnEditorActionListener((view, action, event) -> {
      submitted.set(action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
      return true;
    }));
    key("return", false);
    long deadline = SystemClock.uptimeMillis() + 3000;
    while (!submitted.get() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(30);
    assertTrue("Search editor action was not delivered", submitted.get());
    EditText message = focus(R.id.test_message);
    tap(127.5f, 2436);
    AccessibilityNodeInfo emoji = imeNode("😀");
    assertTrue(emoji.performAction(AccessibilityNodeInfo.ACTION_CLICK));
    expect(message, "😀");
  }

  @Test
  public void emojiSearchShowsMatchingResultsAndInsertsSelection() throws Exception {
    EditText message = focus(R.id.test_message);
    tap(127.5f, 2436);
    assertTrue(imeNode(context.getString(R.string.search_emoji))
        .performAction(AccessibilityNodeInfo.ACTION_CLICK));
    instrumentation.waitForIdleSync();
    imeNode(context.getString(R.string.keyboard_description));
    waitForSteadyKeyboard();
    for (char ch : "HEART".toCharArray()) key(String.valueOf(ch), false);
    AccessibilityNodeInfo heart;
    try {
      heart = imeNode("❤️");
    } catch (AssertionError missing) {
      screenshot("emoji-search-failed");
      StringBuilder texts = new StringBuilder();
      for (AccessibilityWindowInfo window : instrumentation.getUiAutomation().getWindows())
        if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) collectTexts(window.getRoot(), texts);
      throw new AssertionError(missing.getMessage() + "; IME texts: " + texts, missing);
    }
    assertTrue(heart.performAction(AccessibilityNodeInfo.ACTION_CLICK));
    expect(message, "❤️");
  }

  @Test
  public void lateDeliveredEmojiTapStillOpensEmojiNotTheKeyboardPicker() throws Exception {
    focus(R.id.test_message);
    Rect rect = keyboardBounds();
    float x = rect.left + 127.5f * rect.width() / 1179f;
    float y = rect.top + (2436f - 1650f) * rect.height() / 906f;
    long down = SystemClock.uptimeMillis();
    // A 30 ms tap whose release reaches the keyboard 700 ms late, as on a busy device.
    MotionEvent press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0);
    MotionEvent release = MotionEvent.obtain(down, down + 30, MotionEvent.ACTION_UP, x, y, 0);
    for (MotionEvent event : new MotionEvent[] {press, release}) {
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      if (event == release) SystemClock.sleep(700);
      assertTrue("Touch injection rejected", instrumentation.getUiAutomation().injectInputEvent(event, true));
      event.recycle();
    }
    instrumentation.waitForIdleSync();
    assertNotNull(imeNode(context.getString(R.string.search_emoji)));
    AtomicBoolean focused = new AtomicBoolean();
    instrumentation.runOnMainSync(() -> focused.set(activity.hasWindowFocus()));
    assertTrue("A keyboard picker took the window focus", focused.get());
  }

  @Test
  public void emojiGridSwipesBothWaysWithoutInserting() throws Exception {
    EditText message = focus(R.id.test_message);
    tap(127.5f, 2436);
    assertTrue(imeNode(context.getString(R.string.emoji_people))
        .performAction(AccessibilityNodeInfo.ACTION_CLICK));
    EmojiCatalog catalog = EmojiCatalog.get(context);
    // The panel hides emoji the device font cannot draw, so count the same renderable set.
    int pages = (catalog.renderable(context, catalog.filter(new KeyboardSettings(context), 1, "")).size() + 27) / 28;
    assertNotNull(imeNode("1 / " + pages));
    Rect first = new Rect();
    imeNode("😀").getBoundsInScreen(first);
    swipeEmoji(first.centerY(), true);
    assertNotNull(imeNode("2 / " + pages));
    swipeEmoji(first.centerY(), false);
    assertNotNull(imeNode("1 / " + pages));
    expect(message, "");
  }

  private void swipeEmoji(float y, boolean left) {
    float width = context.getResources().getDisplayMetrics().widthPixels;
    long down = SystemClock.uptimeMillis();
    for (int i = 0; i <= 12; i++) {
      float progress = i / 12f;
      float x = width * (left ? .8f - .6f * progress : .2f + .6f * progress);
      int action = i == 0 ? MotionEvent.ACTION_DOWN : i == 12 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
      MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
      event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      assertTrue(instrumentation.getUiAutomation().injectInputEvent(event, true));
      event.recycle();
      SystemClock.sleep(15);
    }
    instrumentation.waitForIdleSync();
  }

  @Test
  public void heartCategoryStartsWithHearts() throws Exception {
    focus(R.id.test_message);
    tap(127.5f, 2436);
    assertTrue(imeNode(context.getString(R.string.emoji_symbols))
        .performAction(AccessibilityNodeInfo.ACTION_CLICK));
    assertNotNull(imeNode("💘"));
    assertNotNull(imeNode("❤️"));
  }

  @Test
  public void dictationStreamsIntoTheEditorBeforeFinalResultWithoutDuplicatingText() throws Exception {
    String previousEngine = shell("settings get secure voice_recognition_service").trim();
    String testPackage = instrumentation.getContext().getPackageName();
    String engine = new ComponentName(testPackage, SyntheticRecognitionService.class.getName())
        .flattenToShortString();
    try {
      shell("settings put secure voice_recognition_service " + quote(engine));
      instrumentation.getUiAutomation().grantRuntimePermission(context.getPackageName(),
          android.Manifest.permission.RECORD_AUDIO);
      instrumentation.getUiAutomation().grantRuntimePermission(testPackage,
          android.Manifest.permission.RECORD_AUDIO);
      prefs.edit().putBoolean(MicPermissionActivity.CONSENT_KEY, true).commit();
      EditText field = focus(R.id.test_message);
      tap(1072, 2436);
      expect(field, "próba");
      AtomicInteger composing = new AtomicInteger(-1);
      instrumentation.runOnMainSync(() -> composing.set(
          android.view.inputmethod.BaseInputConnection.getComposingSpanStart(field.getText())));
      assertEquals("Partial recognition must already be composing in the real editor", 0, composing.get());
      context.sendBroadcast(new Intent(SyntheticRecognitionService.FINISH).setPackage(testPackage));
      expect(field, "próba beszéd");
      instrumentation.runOnMainSync(() -> composing.set(
          android.view.inputmethod.BaseInputConnection.getComposingSpanStart(field.getText())));
      assertEquals("Final result must commit the existing composition", -1, composing.get());
    } finally {
      if (previousEngine.isEmpty() || previousEngine.equals("null"))
        shell("settings delete secure voice_recognition_service");
      else shell("settings put secure voice_recognition_service " + quote(previousEngine));
      // Revoking a runtime permission would kill this instrumentation process.
      // The disposable test target is uninstalled by the connected-test runner.
    }
  }

  @Test
  public void passwordStaysLiteralAndDoesNotOpenSpeechConsent() throws Exception {
    prefs.edit().putBoolean("autocorrect", true).putBoolean("suggestions", true).commit();
    EditText field = focus(R.id.test_password);
    for (char ch : "HOGZ".toCharArray()) key(String.valueOf(ch), false);
    key("space", false);
    expect(field, "hogz ");
    screenshot("password-before-mic");
    tap(1072, 2436);
    instrumentation.getUiAutomation().waitForIdle(200, 3000);
    assertFalse(new KeyboardSettings(context).enabled(MicPermissionActivity.CONSENT_KEY, false));
    for (AccessibilityWindowInfo window : instrumentation.getUiAutomation().getWindows())
      if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION)
        assertNull("Password field opened external speech approval",
            findNode(window.getRoot(), context.getString(R.string.speech_consent_title)));
    screenshot("password-after-mic");
    expect(field, "hogz ");
    keyboardBounds();
  }
}
