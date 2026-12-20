package dev.edgeglow;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Settings screen, built in code (no XML layouts, no AndroidX) to keep the APK tiny.
 * It has no services, receivers or background work: it only writes preferences and
 * pings the hook through ContentResolver.notifyChange().
 */
public class MainActivity extends Activity {
    private static final int[] PRESETS = {
            0xFF6EA8FF, 0xFF7CFFB2, 0xFFFF6E9C, 0xFFFFC857,
            0xFFB388FF, 0xFF4DD0E1, 0xFFFF7043, 0xFFFFFFFF};

    private SharedPreferences sp;
    private FrameLayout root;
    private LinearLayout col;
    private float dp;
    private GlowView previewView;
    private ValueAnimator previewAnim;
    private int lastKey = Cfg.UP;
    private Spinner modeSpinner;
    private EditText hexField;
    private View swatch;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Edge Glow");
        sp = Cfg.prefs(this);
        dp = getResources().getDisplayMetrics().density;

        ScrollView scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), px(8), px(16), px(24));
        scroll.addView(col, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root = new FrameLayout(this);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        changed(); // refresh the cached Monet colour + tell the hook
    }

    private void build() {
        TextView info = label("Enable this module in Vector / LSPosed with scope \"System Framework\", "
                + "then reboot once. After that every change here applies instantly - "
                + "press a real button to see it, or use Preview.", 13, false);
        col.addView(info);

        section("Buttons");
        keyCard(Cfg.UP, "Volume up");
        keyCard(Cfg.DOWN, "Volume down");
        keyCard(Cfg.POWER, "Power");

        section("Look");
        LinearLayout look = card();
        seek(look, "Reach into the screen", Cfg.K_THICK, 12, 120, 36, " dp", Cfg.UP);
        seek(look, "Length along the edge", Cfg.K_LEN, 60, 500, 220, " dp", Cfg.UP);
        seek(look, "Brightness", Cfg.K_INTEN, 10, 100, 90, " %", Cfg.UP);
        seek(look, "Fade-out time", Cfg.K_DECAY, 150, 1500, 450, " ms", Cfg.UP);

        section("Colour");
        LinearLayout colour = card();
        String[] modes = {
                "Monet - live system accent",
                "Monet - saved by this app (if live doesn't follow wallpaper)",
                "Custom colour"};
        modeSpinner = choice(colour, "Colour source", Cfg.K_CMODE, modes, 0);
        String[] shades = {"Accent 1 - 200 (light)", "Accent 1 - 300", "Accent 1 - 400",
                "Accent 1 - 500", "Accent 2 - 200", "Accent 3 - 200"};
        choice(colour, "Monet shade", Cfg.K_SHADE, shades, 1);
        if (Build.VERSION.SDK_INT < 31) {
            colour.addView(label("Monet needs Android 12+; the custom colour is used on this device.", 12, false));
        }

        colour.addView(label("Custom colour", 14, false));
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        for (final int p : PRESETS) {
            View v = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setColor(p);
            g.setCornerRadius(px(10));
            g.setStroke(px(1), 0x55888888);
            v.setBackground(g);
            v.setOnClickListener(x -> {
                sp.edit().putInt(Cfg.K_CCOLOR, p).putInt(Cfg.K_CMODE, 2).apply();
                modeSpinner.setSelection(2);
                hexField.setText(hex(p));
                changed();
                preview(lastKey);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(36), 1f);
            lp.setMargins(px(3), px(6), px(3), px(6));
            presets.addView(v, lp);
        }
        colour.addView(presets);

        hexField = new EditText(this);
        hexField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexField.setSingleLine(true);
        hexField.setHint("#RRGGBB");
        hexField.setText(hex(sp.getInt(Cfg.K_CCOLOR, 0xFF6EA8FF)));
        hexField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override
            public void afterTextChanged(Editable e) {
                String t = e.toString().trim();
                if (t.startsWith("#")) t = t.substring(1);
                if (t.length() != 6) return;
                try {
                    int v = 0xFF000000 | (int) Long.parseLong(t, 16);
                    sp.edit().putInt(Cfg.K_CCOLOR, v).apply();
                    changed();
                } catch (NumberFormatException ignored) {
                    // wait for a valid value
                }
            }
        });
        colour.addView(hexField);

        swatch = new View(this);
        colour.addView(swatch, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(14)));
        refreshSwatch();

        Button reset = new Button(this);
        reset.setText("Reset everything to defaults");
        reset.setOnClickListener(v -> {
            sp.edit().clear().apply();
            changed();
            recreate();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = px(16);
        col.addView(reset, rlp);
    }

    // ---------------------------------------------------------------- cards

    private void keyCard(final int key, String title) {
        LinearLayout c = card();
        c.addView(label(title, 16, true));
        toggle(c, "Glow for this button", Cfg.k("en", key), true);
        choice(c, "Which edge is the button on?", Cfg.k("side", key),
                new String[]{"Right edge", "Left edge"}, 0);
        seek(c, "Position (0 % = top of the phone)", Cfg.k("pos", key), 0, 100, Cfg.defaultPos(key), " %", key);
        Button b = new Button(this);
        b.setText("Preview");
        b.setOnClickListener(v -> preview(key));
        c.addView(b);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(14), px(12), px(14), px(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x1F888888);
        g.setCornerRadius(px(16));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        col.addView(c, lp);
        return c;
    }

    private void section(String title) {
        TextView t = label(title.toUpperCase(), 12, true);
        t.setPadding(px(4), px(20), 0, 0);
        col.addView(t);
    }

    private TextView label(String text, float size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, px(6), 0, px(2));
        return t;
    }

    // -------------------------------------------------------------- widgets

    private void toggle(LinearLayout parent, String text, final String key, boolean def) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setChecked(sp.getInt(key, def ? 1 : 0) != 0);
        s.setOnCheckedChangeListener((b, on) -> {
            sp.edit().putInt(key, on ? 1 : 0).apply();
            changed();
        });
        parent.addView(s);
    }

    private Spinner choice(LinearLayout parent, String text, final String key, String[] items, final int def) {
        parent.addView(label(text, 14, false));
        Spinner spin = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spin.setAdapter(ad);
        spin.setSelection(sp.getInt(key, def));
        spin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                if (position == sp.getInt(key, def)) return;
                sp.edit().putInt(key, position).apply();
                changed();
                preview(lastKey);
            }

            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        parent.addView(spin);
        return spin;
    }

    private void seek(LinearLayout parent, final String text, final String key,
                      int min, int max, int def, final String unit, final int previewKey) {
        final TextView tv = label("", 14, false);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        int cur = sp.getInt(key, def);
        bar.setProgress(cur);
        tv.setText(text + ": " + cur + unit);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                tv.setText(text + ": " + v + unit);
                if (fromUser) {
                    sp.edit().putInt(key, v).apply();
                    changed();
                }
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                preview(previewKey);
            }
        });
        parent.addView(tv);
        parent.addView(bar);
    }

    // ------------------------------------------------------------- behaviour

    private void changed() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                sp.edit().putInt(Cfg.K_MCACHE, Cfg.monetLive(this, sp.getInt(Cfg.K_SHADE, 1))).apply();
            } catch (Throwable ignored) {
                // no dynamic colour on this ROM
            }
        }
        getContentResolver().notifyChange(Uri.parse("content://" + Cfg.AUTHORITY), null);
        refreshSwatch();
    }

    private void refreshSwatch() {
        if (swatch == null) return;
        GradientDrawable g = new GradientDrawable();
        g.setColor(Cfg.load(sp).color(this));
        g.setCornerRadius(px(7));
        swatch.setBackground(g);
    }

    /** Draws the exact same glow view the module uses, inside this window. */
    private void preview(int key) {
        lastKey = key;
        int w = root.getWidth();
        int h = root.getHeight();
        if (w == 0 || h == 0) return;
        Cfg c = Cfg.load(sp);
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        GlowSpec s = GlowSpec.compute(c, key, rotation, w, h, dp);

        if (previewAnim != null) previewAnim.cancel();
        if (previewView == null) previewView = new GlowView(this);
        previewView.configure(s.edge, c.color(this), c.inten);
        previewView.setGlow(0f, 0.6f);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(s.w, s.h, Gravity.TOP | Gravity.START);
        lp.leftMargin = s.x;
        lp.topMargin = s.y;
        if (previewView.getParent() == null) root.addView(previewView, lp);
        else previewView.setLayoutParams(lp);

        previewAnim = GlowAnim.start(previewView, c.decay, () -> {
            if (previewView.getParent() != null) root.removeView(previewView);
        });
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private static String hex(int argb) {
        return String.format("#%06X", argb & 0xFFFFFF);
    }
}
