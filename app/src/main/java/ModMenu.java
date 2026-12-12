/*
 * ModMenu.java — floating in-game mod panel for "2050"
 *
 * Drop into:  app/src/main/java/org/mattvchandler/a2050/ModMenu.java
 * Hook:       one line in MainActivity.onCreate() ->  ModMenu.attach(this);
 * Native:     mod_tuning.cpp  (this class declares its own native methods, so
 *             MainActivity needs no extra declarations at all)
 *
 * Everything is built in code. No XML, no layouts, no R.* references — so it
 * cannot collide with the game's own resources when it merges.
 *
 * The overlay never crashes the game: every native call is guarded, and
 * attach() swallows its own failures.
 */

package org.mattvchandler.a2050;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Locale;

public final class ModMenu {

    /* ------------------------------------------------------------------ *
     *  Native bridge — implemented in mod_tuning.cpp
     * ------------------------------------------------------------------ */

    private static native void nativeSetSpeed(float v);
    private static native void nativeSetGravity(float v);
    private static native void nativeSetBounce(float v);
    private static native void nativeSetFling(float v);
    private static native void nativeSetFreeze(boolean on);
    private static native void nativeReset();

    /* ------------------------------------------------------------------ *
     *  Layout constants
     * ------------------------------------------------------------------ */

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP  = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int C_PANEL  = 0xF2161618;
    private static final int C_EDGE   = 0x33FFFFFF;
    private static final int C_ACCENT = 0xFF3DDC84;
    private static final int C_TEXT   = 0xFFEDEDEF;
    private static final int C_MUTED  = 0xFF8E8E93;
    private static final int C_SCRIM  = 0x99000000;
    private static final int C_BUBBLE = 0xE6161618;

    private static final String PREFS    = "mod_menu";
    private static final String P_X      = "bubble_x";
    private static final String P_Y      = "bubble_y";
    private static final String P_SPEED  = "p_speed";
    private static final String P_GRAV   = "p_gravity";
    private static final String P_BNC    = "p_bounce";
    private static final String P_FLING  = "p_fling";
    private static final String P_FREEZE = "freeze";

    /* value = BASE + progress * STEP */
    private static final float SPEED_BASE = 0.25f, SPEED_STEP = 0.05f;   // 0.25 .. 4.00
    private static final float GRAV_BASE  = 0.00f, GRAV_STEP  = 0.05f;   // 0.00 .. 3.00
    private static final float BNC_BASE   = 0.00f, BNC_STEP   = 0.05f;   // 0.00 .. 2.00
    private static final float FLG_BASE   = 0.00f, FLG_STEP   = 0.10f;   // 0.00 .. 5.00

    private static final int SPEED_MAX = 75, GRAV_MAX = 60, BNC_MAX = 40, FLG_MAX = 50;
    private static final int SPEED_DEF = 15, GRAV_DEF = 20, BNC_DEF = 20, FLG_DEF = 10;

    /* ------------------------------------------------------------------ *
     *  State
     * ------------------------------------------------------------------ */

    private static ModMenu sInstance;
    private static Boolean  sNativeOk;

    private final WeakReference<Activity> actRef;
    private final SharedPreferences prefs;
    private final ViewGroup root;

    private TextView    bubble;
    private LinearLayout panel;
    private View        scrim;
    private Switch      freezeSwitch;
    private final SeekBar[] bars = new SeekBar[4];

    /* ------------------------------------------------------------------ *
     *  Entry point
     * ------------------------------------------------------------------ */

    public static void attach(Activity activity) {
        try {
            if (sInstance != null) sInstance.teardown();
            ModMenu m = new ModMenu(activity);
            m.build();
            sInstance = m;
        } catch (Throwable t) {
            sInstance = null;   // never take the game down with us
        }
    }

    private ModMenu(Activity a) {
        actRef = new WeakReference<Activity>(a);
        prefs  = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        View content = a.findViewById(android.R.id.content);
        root = (content instanceof ViewGroup) ? (ViewGroup) content : null;
    }

    /* ------------------------------------------------------------------ *
     *  Build the overlay
     * ------------------------------------------------------------------ */

    private void build() {
        Activity a = actRef.get();
        if (a == null || root == null) return;

        final int half = dp(a, 26);

        /* ---- scrim (closes the panel) ---- */
        scrim = new View(a);
        scrim.setBackgroundColor(C_SCRIM);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closePanel(); }
        });
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        /* ---- panel ---- */
        panel = buildPanel(a);
        int width = Math.min(dp(a, 320),
                a.getResources().getDisplayMetrics().widthPixels - dp(a, 32));
        FrameLayout.LayoutParams plp =
                new FrameLayout.LayoutParams(width, WRAP);
        plp.gravity = Gravity.CENTER;
        panel.setLayoutParams(plp);
        panel.setVisibility(View.GONE);
        root.addView(panel);

        /* ---- bubble ---- */
        bubble = new TextView(a);
        bubble.setText("MOD");
        bubble.setTextColor(C_ACCENT);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        bubble.setAlpha(0.9f);
        bubble.setBackground(box(C_BUBBLE, half, C_ACCENT, 2));
        bubble.setElevation(dp(a, 8));

        FrameLayout.LayoutParams blp =
                new FrameLayout.LayoutParams(dp(a, 52), dp(a, 52));
        blp.gravity    = Gravity.TOP | Gravity.START;
        blp.leftMargin = prefs.getInt(P_X, dp(a, 12));
        blp.topMargin  = prefs.getInt(P_Y, dp(a, 120));
        bubble.setLayoutParams(blp);
        root.addView(bubble);
        bubble.setOnTouchListener(DRAG);

        pushAll();   // apply whatever was saved last time
    }

    /* ------------------------------------------------------------------ *
     *  Panel
     * ------------------------------------------------------------------ */

    private LinearLayout buildPanel(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(box(C_PANEL, dp(a, 18), C_EDGE, 1));
        box.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 14));
        box.setElevation(dp(a, 12));

        /* header */
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(a);
        title.setText("2050 // MOD");
        title.setTextColor(C_ACCENT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.08f);

        TextView close = new TextView(a);
        close.setText("\u2715");
        close.setTextColor(C_MUTED);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(a, 10), 0, 0, 0);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closePanel(); }
        });

        head.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
        head.addView(close, new LinearLayout.LayoutParams(WRAP, WRAP));
        box.addView(head);

        /* sliders */
        addSlider(a, box, "SPEED",   SPEED_MAX, SPEED_DEF, P_SPEED,  SPEED_BASE, SPEED_STEP, 0);
        addSlider(a, box, "GRAVITY", GRAV_MAX,  GRAV_DEF,  P_GRAV,   GRAV_BASE,  GRAV_STEP,  1);
        addSlider(a, box, "BOUNCE",  BNC_MAX,   BNC_DEF,   P_BNC,    BNC_BASE,   BNC_STEP,   2);
        addSlider(a, box, "FLING",   FLG_MAX,   FLG_DEF,   P_FLING,  FLG_BASE,   FLG_STEP,   3);

        /* freeze */
        LinearLayout frow = new LinearLayout(a);
        frow.setOrientation(LinearLayout.HORIZONTAL);
        frow.setGravity(Gravity.CENTER_VERTICAL);
        frow.setPadding(0, dp(a, 10), 0, 0);

        TextView flabel = new TextView(a);
        flabel.setText("FREEZE");
        flabel.setTextColor(C_MUTED);
        flabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);

        freezeSwitch = new Switch(a);
        freezeSwitch.setTextColor(C_TEXT);
        freezeSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        freezeSwitch.setChecked(prefs.getBoolean(P_FREEZE, false));
        freezeSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(P_FREEZE, on).apply();
                setFreeze(on);
            }
        });

        frow.addView(flabel, new LinearLayout.LayoutParams(0, WRAP, 1f));
        frow.addView(freezeSwitch, new LinearLayout.LayoutParams(WRAP, WRAP));
        box.addView(frow);

        /* reset */
        TextView reset = new TextView(a);
        reset.setText("RESET");
        reset.setTextColor(C_PANEL);
        reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        reset.setTypeface(Typeface.DEFAULT_BOLD);
        reset.setGravity(Gravity.CENTER);
        reset.setLetterSpacing(0.1f);
        reset.setBackground(box(C_ACCENT, dp(a, 10), 0, 0));
        reset.setPadding(0, dp(a, 10), 0, dp(a, 10));

        LinearLayout.LayoutParams rlp =
                new LinearLayout.LayoutParams(MATCH, WRAP);
        rlp.topMargin = dp(a, 14);
        reset.setLayoutParams(rlp);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetAll(); }
        });
        box.addView(reset);

        return box;
    }

    private void addSlider(final Activity a, LinearLayout parent, String name,
                           final int max, final int def, final String key,
                           final float base, final float step, final int slot) {

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(a, 10), 0, 0);

        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(a);
        label.setText(name);
        label.setTextColor(C_MUTED);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        label.setLetterSpacing(0.06f);

        final TextView value = new TextView(a);
        value.setTextColor(C_ACCENT);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        value.setTypeface(Typeface.MONOSPACE);
        value.setGravity(Gravity.END);

        line.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1f));
        line.addView(value, new LinearLayout.LayoutParams(WRAP, WRAP));

        final SeekBar bar = new SeekBar(a);
        bar.setMax(max);
        int progress = prefs.getInt(key, def);
        if (progress < 0) progress = 0;
        if (progress > max) progress = max;
        bar.setProgress(progress);
        value.setText(fmt(base + progress * step));

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                float v = base + p * step;
                value.setText(fmt(v));
                prefs.edit().putInt(key, p).apply();
                switch (slot) {
                    case 0: setSpeed(v);   break;
                    case 1: setGravity(v); break;
                    case 2: setBounce(v);  break;
                    case 3: setFling(v);   break;
                    default: break;
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });

        bars[slot] = bar;

        row.addView(line);
        row.addView(bar, new LinearLayout.LayoutParams(MATCH, dp(a, 30)));
        parent.addView(row);
    }

    /* ------------------------------------------------------------------ *
     *  Panel visibility
     * ------------------------------------------------------------------ */

    private void openPanel() {
        if (panel == null || scrim == null) return;
        scrim.setVisibility(View.VISIBLE);
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        if (bubble != null) bubble.bringToFront();
    }

    private void closePanel() {
        if (panel == null) return;
        panel.setVisibility(View.GONE);
        if (scrim != null) scrim.setVisibility(View.GONE);
    }

    private void resetAll() {
        prefs.edit()
             .putInt(P_SPEED, SPEED_DEF)
             .putInt(P_GRAV, GRAV_DEF)
             .putInt(P_BNC, BNC_DEF)
             .putInt(P_FLING, FLG_DEF)
             .putBoolean(P_FREEZE, false)
             .apply();

        if (bars[0] != null) bars[0].setProgress(SPEED_DEF);
        if (bars[1] != null) bars[1].setProgress(GRAV_DEF);
        if (bars[2] != null) bars[2].setProgress(BNC_DEF);
        if (bars[3] != null) bars[3].setProgress(FLG_DEF);
        if (freezeSwitch != null) freezeSwitch.setChecked(false);
    }

    private void teardown() {
        try {
            if (bubble != null && bubble.getParent() instanceof ViewGroup) {
                ((ViewGroup) bubble.getParent()).removeView(bubble);
            }
            if (panel != null && panel.getParent() instanceof ViewGroup) {
                ((ViewGroup) panel.getParent()).removeView(panel);
            }
            if (scrim != null && scrim.getParent() instanceof ViewGroup) {
                ((ViewGroup) scrim.getParent()).removeView(scrim);
            }
        } catch (Throwable ignored) { }
        bubble = null;
        panel = null;
        scrim = null;
    }

    /* ------------------------------------------------------------------ *
     *  Drag
     * ------------------------------------------------------------------ */

    private final View.OnTouchListener DRAG = new View.OnTouchListener() {

        private float downX, downY;
        private int startX, startY;
        private boolean moved;

        @Override public boolean onTouch(View v, MotionEvent e) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            switch (e.getActionMasked()) {

                case MotionEvent.ACTION_DOWN:
                    downX  = e.getRawX();
                    downY  = e.getRawY();
                    startX = lp.leftMargin;
                    startY = lp.topMargin;
                    moved  = false;
                    v.setAlpha(1.0f);
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    float slop = dp(v.getContext(), 6);
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                    if (moved) {
                        int maxX = Math.max(0, root.getWidth()  - v.getWidth());
                        int maxY = Math.max(0, root.getHeight() - v.getHeight());
                        lp.leftMargin = clamp(startX + (int) dx, 0, maxX);
                        lp.topMargin  = clamp(startY + (int) dy, 0, maxY);
                        v.setLayoutParams(lp);
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setAlpha(0.9f);
                    if (!moved) {
                        if (panel != null && panel.getVisibility() == View.VISIBLE) {
                            closePanel();
                        } else {
                            openPanel();
                        }
                    } else {
                        prefs.edit()
                             .putInt(P_X, lp.leftMargin)
                             .putInt(P_Y, lp.topMargin)
                             .apply();
                    }
                    return true;

                default:
                    return false;
            }
        }
    };

    /* ------------------------------------------------------------------ *
     *  Native helpers — every call is fenced
     * ------------------------------------------------------------------ */

    private static boolean nativeOk() {
        if (sNativeOk == null) {
            try {
                nativeReset();            // probe: throws if the lib is missing
                sNativeOk = Boolean.TRUE;
            } catch (Throwable t) {
                sNativeOk = Boolean.FALSE;
            }
        }
        return sNativeOk.booleanValue();
    }

    private static void setSpeed(float v) {
        if (!nativeOk()) return;
        try { nativeSetSpeed(v); } catch (Throwable ignored) { }
    }

    private static void setGravity(float v) {
        if (!nativeOk()) return;
        try { nativeSetGravity(v); } catch (Throwable ignored) { }
    }

    private static void setBounce(float v) {
        if (!nativeOk()) return;
        try { nativeSetBounce(v); } catch (Throwable ignored) { }
    }

    private static void setFling(float v) {
        if (!nativeOk()) return;
        try { nativeSetFling(v); } catch (Throwable ignored) { }
    }

    private static void setFreeze(boolean on) {
        if (!nativeOk()) return;
        try { nativeSetFreeze(on); } catch (Throwable ignored) { }
    }

    private void pushAll() {
        setSpeed(SPEED_BASE + prefs.getInt(P_SPEED, SPEED_DEF) * SPEED_STEP);
        setGravity(GRAV_BASE + prefs.getInt(P_GRAV, GRAV_DEF) * GRAV_STEP);
        setBounce(BNC_BASE + prefs.getInt(P_BNC, BNC_DEF) * BNC_STEP);
        setFling(FLG_BASE + prefs.getInt(P_FLING, FLG_DEF) * FLG_STEP);
        setFreeze(prefs.getBoolean(P_FREEZE, false));
    }

    /* ------------------------------------------------------------------ *
     *  Small utilities
     * ------------------------------------------------------------------ */

    private static String fmt(float v) {
        return String.format(Locale.US, "%.2f", v);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable box(int fill, int radius, int strokeColor, int strokeWidth) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(strokeWidth, strokeColor);
        return g;
    }
}
