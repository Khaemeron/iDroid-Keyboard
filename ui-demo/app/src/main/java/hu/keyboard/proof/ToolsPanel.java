// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A plain grid of large buttons in the keyboard's theme; built only while it is open. */
final class ToolsPanel extends LinearLayout {
  private final int columns;
  private final boolean dark, eink;
  private LinearLayout row;

  ToolsPanel(Context context, KeyboardSettings settings, int columns) {
    super(context);
    this.columns = columns;
    dark = settings.dark();
    eink = settings.text("theme", "system").equals("eink");
    setOrientation(VERTICAL);
    setBackgroundColor(settings.boardColor(false) | 0xff000000);
    setPadding(dp(8), dp(8), dp(8), dp(24));
  }

  void add(String label, Runnable action, Runnable hold) {
    add(label, action);
    row.getChildAt(row.getChildCount() - 1).setOnLongClickListener(v -> {
      hold.run();
      return true;
    });
  }

  void add(String label, Runnable action) {
    if (row == null || row.getChildCount() == columns) {
      row = new LinearLayout(getContext());
      addView(row, new LayoutParams(-1, 0, 1));
    }
    TextView button = new TextView(getContext());
    button.setText(label);
    button.setTextSize(15);
    button.setMaxLines(2);
    button.setPadding(dp(8), 0, dp(8), 0);
    button.setGravity(Gravity.CENTER);
    button.setTextColor(dark ? 0xffffffff : 0xff000000);
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(dark ? 0x2affffff : 0xffffffff);
    shape.setCornerRadius(dp(12));
    if (eink) shape.setStroke(dp(1), 0xff000000);
    button.setBackground(shape);
    button.setOnClickListener(v -> action.run());
    LayoutParams params = new LayoutParams(0, -1, 1);
    params.setMargins(dp(4), dp(4), dp(4), dp(4));
    row.addView(button, params);
  }

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }
}
