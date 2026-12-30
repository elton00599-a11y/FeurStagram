package com.feurstagram.extension;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A PIN screen in front of the app, every time it is opened or brought back
 * from the background.
 *
 * <ul>
 *   <li>{@link #REAL_PIN} opens the app as it is.</li>
 *   <li>{@link #DECOY_PIN} opens {@link DecoyForum}, a made-up wallpaper forum
 *       that never leads into the app: leaving it only sends the app to the
 *       background, and the PIN is asked again on return.</li>
 *   <li>Any other PIN shakes the dots and clears them.</li>
 * </ul>
 *
 * The screen is a full-screen dialog over whichever Activity comes to the front,
 * so it also covers deep links and notification taps. Recents thumbnails are
 * turned off (Android 13+) so the app's content is not shown in the task switcher.
 */
final class PinLock {

    static final String REAL_PIN = "1414";
    static final String DECOY_PIN = "0000";
    private static final int LENGTH = 4;

    private static boolean locked = true;
    private static boolean registered;
    private static final Set<Activity> STARTED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Activity, LockDialog> DIALOGS = new WeakHashMap<>();
    private static final List<Runnable> PENDING = new ArrayList<>();

    private PinLock() {}

    /** Starts guarding the app from {@code context}'s Activity on; idempotent. */
    static void install(Context context) {
        Activity activity = Activities.unwrap(context);
        if (activity == null) return;
        if (!registered) {
            registered = true;
            activity.getApplication().registerActivityLifecycleCallbacks(new Callbacks());
        }
        STARTED.add(activity);
        hideFromRecents(activity);
        if (locked) show(activity);
    }

    /** Runs {@code action} now if the real PIN was entered, else right after it is. */
    static void whenUnlocked(Runnable action) {
        if (!locked) action.run();
        else PENDING.add(action);
    }

    private static void show(Activity activity) {
        if (!Activities.isUsable(activity)) return;
        LockDialog dialog = DIALOGS.get(activity);
        if (dialog == null) {
            dialog = new LockDialog(activity);
            DIALOGS.put(activity, dialog);
        }
        if (!dialog.isShowing()) {
            try {
                dialog.show();
            } catch (RuntimeException ignored) {
                // No window yet: shown again from onActivityResumed.
            }
        }
    }

    /** The app went to the background: ask again, and leave the decoy forum. */
    private static void lock() {
        locked = true;
        for (LockDialog dialog : new ArrayList<>(DIALOGS.values())) {
            if (dialog != null) dialog.showKeypad();
        }
    }

    private static void unlock() {
        locked = false;
        for (LockDialog dialog : new ArrayList<>(DIALOGS.values())) {
            if (dialog != null && dialog.isShowing()) dialog.dismiss();
        }
        DIALOGS.clear();
        List<Runnable> actions = new ArrayList<>(PENDING);
        PENDING.clear();
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (RuntimeException ignored) {
                // One failing follow-up must not keep the others from running.
            }
        }
    }

    private static void hideFromRecents(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                activity.setRecentsScreenshotEnabled(false);
            } catch (RuntimeException ignored) {
                // Older OEM builds without it: recents keep their thumbnail.
            }
        }
    }

    private static final class Callbacks implements Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a, Bundle state) { hideFromRecents(a); }
        @Override public void onActivityStarted(Activity a) { STARTED.add(a); }
        @Override public void onActivityResumed(Activity a) { if (locked) show(a); }
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {
            STARTED.remove(a);
            if (STARTED.isEmpty() && !a.isChangingConfigurations()) lock();
        }
        @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
        @Override public void onActivityDestroyed(Activity a) {
            LockDialog dialog = DIALOGS.remove(a);
            if (dialog != null && dialog.isShowing()) {
                try {
                    dialog.dismiss();
                } catch (RuntimeException ignored) {
                    // The window is already gone with the Activity.
                }
            }
        }
    }

    // --- The screen -------------------------------------------------------------

    private static final int BACKGROUND = 0xFF000000;
    private static final int TEXT = 0xFFF4F4F4;
    private static final int TEXT_DIM = 0xFF9A9A9A;
    private static final int KEY = 0xFF1C1C1E;

    private static final class LockDialog extends Dialog {
        private final Activity owner;
        private final FrameLayout root;
        private final StringBuilder entered = new StringBuilder();
        private View[] dots;
        private LinearLayout dotRow;
        private DecoyForum forum;
        private long lastBack;

        LockDialog(Activity owner) {
            super(owner, android.R.style.Theme_DeviceDefault_NoActionBar);
            this.owner = owner;
            setCancelable(false);
            root = new FrameLayout(owner);
            root.setBackgroundColor(BACKGROUND);
            setContentView(root);
            Window window = getWindow();
            if (window != null) {
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                window.setBackgroundDrawable(new GradientDrawable());
                window.getDecorView().setBackgroundColor(BACKGROUND);
                window.setWindowAnimations(0);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            setOnKeyListener((d, code, event) -> {
                if (code != KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == KeyEvent.ACTION_UP) onBack();
                return true;
            });
            if (Build.VERSION.SDK_INT >= 33) {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBack);
            }
            showKeypad();
        }

        /** Back: up a level in the forum, otherwise out of the app (never into it). */
        private void onBack() {
            long now = SystemClock.uptimeMillis();
            if (now - lastBack < 300) return; // key event and back callback both fired
            lastBack = now;
            if (forum != null && forum.back()) return;
            owner.moveTaskToBack(true);
        }

        void showKeypad() {
            forum = null;
            entered.setLength(0);
            root.removeAllViews();
            Context c = getContext();

            LinearLayout column = new LinearLayout(c);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);

            column.addView(new IconView(c), new LinearLayout.LayoutParams(dp(72), dp(72)));

            TextView title = new TextView(c);
            title.setText(Brand.NAME);
            title.setTextColor(TEXT);
            title.setTextSize(22);
            title.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams titleLp = wrap();
            titleLp.topMargin = dp(16);
            column.addView(title, titleLp);

            TextView hint = new TextView(c);
            hint.setText("Enter PIN");
            hint.setTextColor(TEXT_DIM);
            hint.setTextSize(15);
            hint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hintLp = wrap();
            hintLp.topMargin = dp(6);
            column.addView(hint, hintLp);

            dotRow = new LinearLayout(c);
            dotRow.setOrientation(LinearLayout.HORIZONTAL);
            dots = new View[LENGTH];
            for (int i = 0; i < LENGTH; i++) {
                View dot = new View(c);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(14), dp(14));
                lp.leftMargin = lp.rightMargin = dp(10);
                dotRow.addView(dot, lp);
                dots[i] = dot;
            }
            LinearLayout.LayoutParams dotsLp = wrap();
            dotsLp.topMargin = dp(28);
            dotsLp.bottomMargin = dp(36);
            column.addView(dotRow, dotsLp);
            paintDots();

            GridLayout pad = new GridLayout(c);
            pad.setColumnCount(3);
            String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};
            for (String key : keys) pad.addView(key(c, key));
            column.addView(pad, wrap());

            root.addView(column, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }

        private View key(Context c, String label) {
            TextView key = new TextView(c);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = lp.height = dp(76);
            lp.setMargins(dp(10), dp(8), dp(10), dp(8));
            key.setLayoutParams(lp);
            key.setGravity(Gravity.CENTER);
            key.setText(label);
            key.setTextColor(TEXT);
            key.setTextSize(label.equals("⌫") ? 24 : 30);
            if (label.isEmpty()) return key;
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(label.equals("⌫") ? BACKGROUND : KEY);
            key.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x40FFFFFF), circle, null));
            key.setContentDescription(label.equals("⌫") ? "Delete" : label);
            key.setOnClickListener(v -> press(label));
            return key;
        }

        private void press(String key) {
            if (key.equals("⌫")) {
                if (entered.length() > 0) entered.setLength(entered.length() - 1);
                paintDots();
                return;
            }
            if (entered.length() >= LENGTH) return;
            entered.append(key);
            paintDots();
            if (entered.length() < LENGTH) return;
            String pin = entered.toString();
            // Let the fourth dot show before the screen changes.
            root.postDelayed(() -> check(pin), 120);
        }

        private void check(String pin) {
            if (pin.equals(REAL_PIN)) {
                unlock();
            } else if (pin.equals(DECOY_PIN)) {
                entered.setLength(0);
                root.removeAllViews();
                forum = new DecoyForum(getContext());
                root.addView(forum, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                entered.setLength(0);
                dotRow.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                        ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS);
                dotRow.animate().cancel();
                dotRow.setTranslationX(0);
                shake(0);
                paintDots();
            }
        }

        private void shake(int step) {
            float[] offsets = {-16, 16, -12, 12, -6, 6, 0};
            if (step >= offsets.length) return;
            dotRow.animate().translationX(dp(offsets[step] / 2f)).setDuration(40)
                    .withEndAction(() -> shake(step + 1)).start();
        }

        private void paintDots() {
            for (int i = 0; i < LENGTH; i++) {
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                if (i < entered.length()) {
                    dot.setColor(TEXT);
                } else {
                    dot.setColor(0x00000000);
                    dot.setStroke(dp(1.5f), TEXT_DIM);
                }
                dots[i].setBackground(dot);
            }
        }

        private LinearLayout.LayoutParams wrap() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private int dp(float value) {
            return Settings.dp(getContext(), value);
        }
    }

    /** The launcher icon in a circle. */
    private static final class IconView extends View {
        private final Drawable icon;
        private final Path clip = new Path();

        IconView(Context context) {
            super(context);
            icon = Brand.appIcon(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int size = Math.min(getWidth(), getHeight());
            clip.reset();
            clip.addCircle(getWidth() / 2f, getHeight() / 2f, size / 2f, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            icon.setBounds((getWidth() - size) / 2, (getHeight() - size) / 2,
                    (getWidth() + size) / 2, (getHeight() + size) / 2);
            icon.draw(canvas);
            canvas.restore();
        }
    }
}
