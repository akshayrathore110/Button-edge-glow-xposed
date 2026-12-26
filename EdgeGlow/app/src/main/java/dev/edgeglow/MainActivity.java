package dev.edgeglow;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.RectF;
import android.graphics.Typeface;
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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.function.IntConsumer;

/**
 * Material 3 settings screen with Monet (dynamic colour) theming, built in code.
 * No services, receivers or background work: it only writes preferences and pings the
 * hook through ContentResolver.notifyChange().
 */
public class MainActivity extends AppCompatActivity {
    private static final int TA_HEAD = com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium;
    private static final int TA_TITLE = com.google.android.material.R.style.TextAppearance_Material3_TitleMedium;
    private static final int TA_BODY = com.google.android.material.R.style.TextAppearance_Material3_BodyMedium;
    private static final int TA_LABEL = com.google.android.material.R.style.TextAppearance_Material3_LabelLarge;

    private static final String[] PRESET_NAMES = {"Sunset", "Aurora", "Neon", "Ocean", "Ember"};
    private static final int[][] PRESETS = {
            {0xFFFF3B30, 0xFFFFFFFF},   // red -> white
            {0xFF7CFFB2, 0xFF3D5AFE},   // mint -> indigo
            {0xFFFF4DA6, 0xFF7C4DFF},   // pink -> violet
            {0xFF00E5FF, 0xFF1A237E},   // cyan -> navy
            {0xFFFF6D00, 0xFFFFEA00},   // orange -> yellow
    };

    private SharedPreferences sp;
    private FrameLayout root;
    private LinearLayout col;
    private LinearLayout endBox;
    private float dp;
    private int lastKey = Cfg.UP;

    private GlowView heroGlow;
    private ValueAnimator heroAnim;
    private GlowView previewView;
    private ValueAnimator previewAnim;
    private FxView fxPreview;
    private ValueAnimator fxMorphAnim, fxBoltAnim;

    @Override
    protected void onCreate(Bundle state) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(state);
        sp = Cfg.prefs(this);
        dp = getResources().getDisplayMetrics().density;

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), px(12), px(16), px(32));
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
        changed(); // refresh saved Monet colours + tell the hook
    }

    // ------------------------------------------------------------------ screen

    private void build() {
        if (heroAnim != null) heroAnim.cancel();
        heroAnim = null;
        col.removeAllViews();

        col.addView(text("Edge Glow", TA_HEAD));
        col.addView(muted("Light up the screen edge next to the button you press. "
                + "Enable the module in Vector with System Framework and System UI ticked, then reboot once."));

        buildHero();

        col.addView(section("Buttons"));
        keyCard(Cfg.UP, "Volume up");
        keyCard(Cfg.DOWN, "Volume down");
        keyCard(Cfg.POWER, "Power");

        col.addView(section("Glow colours"));
        buildColours();

        col.addView(section("Look"));
        LinearLayout look = card("Shape and brightness");
        slider(look, "Reach into the screen", Cfg.K_THICK, 12, 140, 48, " dp", Cfg.UP);
        slider(look, "Length along the edge", Cfg.K_LEN, 60, 600, 260, " dp", Cfg.UP);
        slider(look, "Brightness", Cfg.K_INTEN, 10, 100, 100, " %", Cfg.UP);
        slider(look, "Fade-out time", Cfg.K_DECAY, 150, 1500, 500, " ms", Cfg.UP);
        toggle(look, "Bright edge line", Cfg.K_HOT, true, null);

        col.addView(section("Volume keys"));
        LinearLayout fxCard = card("Volume key effect");
        fxCard.addView(muted("Classic = the edge glow. Ellipse + lightning = a very bright ellipse at the button "
                + "that morphs into the real volume panel; further presses while the panel is open send "
                + "yellow-and-blue lightning from the button to the panel. Needs System UI ticked in the module scope."));
        segmented(fxCard, new String[]{"Classic glow", "Ellipse + lightning"}, sp.getInt(Cfg.K_FX, 1), i -> {
            sp.edit().putInt(Cfg.K_FX, i).apply();
            changed();
        });
        toggle(fxCard, "Lightning while the panel is open", Cfg.K_BOLT, true, null);
        toggle(fxCard, "Panel hand-over / entrance animation", Cfg.K_PANEL, true, null);
        slider(fxCard, "Ellipse to panel duration", Cfg.K_MDUR, 250, 900, 440, " ms", Cfg.UP);
        LinearLayout fxRow = new LinearLayout(this);
        fxRow.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton pm = outlined("Preview ellipse");
        pm.setOnClickListener(v -> previewFx(false));
        MaterialButton pb = outlined("Preview lightning");
        pb.setOnClickListener(v -> previewFx(true));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, px(8), px(4), 0);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.setMargins(px(4), px(8), 0, 0);
        fxRow.addView(pm, l1);
        fxRow.addView(pb, l2);
        fxCard.addView(fxRow);

        MaterialButton reset = outlined("Reset everything to defaults");
        reset.setOnClickListener(v -> {
            sp.edit().clear().apply();
            changed();
            build();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = px(24);
        col.addView(reset, rlp);
    }

    private void buildHero() {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(px(28));
        card.setCardElevation(0);
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(0xFF080B12);

        FrameLayout f = new FrameLayout(this);
        heroGlow = new GlowView(this);
        f.addView(heroGlow, new FrameLayout.LayoutParams(px(48), px(150), Gravity.END | Gravity.CENTER_VERTICAL));
        TextView hint = new TextView(this);
        hint.setText("Tap to replay");
        hint.setTextAppearance(TA_BODY);
        hint.setTextColor(0x88FFFFFF);
        f.addView(hint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        card.addView(f);
        card.setOnClickListener(v -> playHero());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(160));
        lp.topMargin = px(16);
        col.addView(card, lp);
        refreshHero();
    }

    private void keyCard(final int key, String title) {
        LinearLayout c = card(title);
        toggle(c, "Glow for this button", Cfg.k("en", key), true, null);
        c.addView(muted("Which edge is the button on?"));
        segmented(c, new String[]{"Right edge", "Left edge"}, sp.getInt(Cfg.k("side", key), 0), i -> {
            sp.edit().putInt(Cfg.k("side", key), i).apply();
            changed();
            preview(key);
        });
        slider(c, "Position (0 % = top of the phone)", Cfg.k("pos", key), 0, 100, Cfg.defaultPos(key), " %", key);
        MaterialButton b = outlined("Preview on screen");
        b.setOnClickListener(v -> preview(key));
        c.addView(b);
    }

    private void buildColours() {
        LinearLayout c = card("Gradient");
        c.addView(muted("Presets"));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(chip("Monet", monet(0, 0xFF6EA8FF), monet(1, 0xFFE9B8FF), v -> {
            sp.edit().putInt(Cfg.K_SCOL, 0).putInt(Cfg.K_ECOL, 1).putInt(Cfg.K_GRAD, 1).apply();
            applied();
        }));
        for (int i = 0; i < PRESETS.length; i++) {
            final int s = PRESETS[i][0];
            final int e = PRESETS[i][1];
            row.addView(chip(PRESET_NAMES[i], s, e, v -> {
                sp.edit().putInt(Cfg.K_SCOL, Cfg.SRC_CUSTOM).putInt(Cfg.K_SCUST, s)
                        .putInt(Cfg.K_ECOL, Cfg.SRC_CUSTOM).putInt(Cfg.K_ECUST, e)
                        .putInt(Cfg.K_GRAD, 1).apply();
                applied();
            }));
        }
        hs.addView(row);
        c.addView(hs);

        toggle(c, "Use a gradient (start to end)", Cfg.K_GRAD, true, () -> {
            if (endBox != null) endBox.setVisibility(sp.getInt(Cfg.K_GRAD, 1) != 0 ? View.VISIBLE : View.GONE);
        });
        colourSlot(c, "Start - at the edge", Cfg.K_SCOL, Cfg.K_SCUST, 0, 0xFFFF3B30);
        endBox = colourSlot(c, "End - fades into", Cfg.K_ECOL, Cfg.K_ECUST, 1, 0xFFFFFFFF);
        endBox.setVisibility(sp.getInt(Cfg.K_GRAD, 1) != 0 ? View.VISIBLE : View.GONE);

        LinearLayout m = card("Monet");
        toggle(m, "Use live system colour", Cfg.K_MSRC, false, null, true);
        m.addView(muted("Turn off to use the Monet colour this app saved - helpful if the live colour "
                + "doesn't follow your wallpaper on your ROM."));
        slider(m, "Monet tone (0 light, 4 strong)", Cfg.K_TONE, 0, 4, 2, "", Cfg.UP);
    }

    /** Re-reads everything after a preset changed several values at once. */
    private void applied() {
        changed();
        build();
        preview(lastKey);
    }

    private LinearLayout colourSlot(LinearLayout parent, String title, final String srcKey,
                                    final String custKey, int defSrc, int defCust) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text(title, TA_LABEL));
        segmented(box, new String[]{"Monet", "Monet alt", "White", "Custom"}, sp.getInt(srcKey, defSrc), i -> {
            sp.edit().putInt(srcKey, i).apply();
            changed();
            preview(lastKey);
        });
        hexField(box, "Custom colour  #RRGGBB", custKey, defCust);
        parent.addView(box);
        return box;
    }

    // ----------------------------------------------------------------- widgets

    private LinearLayout card(String title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setRadius(px(24));
        card.setCardElevation(0);
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurfaceContainerHigh, 0x22888888));
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(px(18), px(14), px(18), px(16));
        card.addView(inner);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        col.addView(card, lp);
        if (title != null) inner.addView(text(title, TA_TITLE));
        return inner;
    }

    private TextView section(String title) {
        TextView t = text(title.toUpperCase(), TA_LABEL);
        t.setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4));
        t.setPadding(px(6), px(22), 0, px(2));
        return t;
    }

    private TextView text(String s, int appearance) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextAppearance(appearance);
        t.setPadding(0, px(6), 0, px(2));
        return t;
    }

    private TextView muted(String s) {
        TextView t = text(s, TA_BODY);
        t.setTextColor(MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0x99888888));
        return t;
    }

    private MaterialButton outlined(String label) {
        MaterialButton b = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(label);
        return b;
    }

    private TextView chip(String name, int start, int end, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(12);
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        t.setTextColor(0xFFFFFFFF);
        t.setShadowLayer(4f, 0f, 1f, 0x99000000);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(px(84));
        t.setPadding(px(14), px(10), px(14), px(10));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{start | 0xFF000000, end | 0xFF000000});
        g.setCornerRadius(px(16));
        t.setBackground(g);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(6), px(8), px(6));
        t.setLayoutParams(lp);
        return t;
    }

    private void toggle(LinearLayout parent, String label, final String key, boolean def, final Runnable after) {
        toggle(parent, label, key, def, after, false);
    }

    /** @param invert true when the stored value 0 means "switch on" (e.g. msrc: 0 = live). */
    private void toggle(LinearLayout parent, String label, final String key, boolean def,
                        final Runnable after, final boolean invert) {
        MaterialSwitch s = new MaterialSwitch(this);
        s.setText(label);
        s.setMinHeight(px(48));
        int stored = sp.getInt(key, def ? 1 : 0);
        s.setChecked(invert ? stored == 0 : stored != 0);
        s.setOnCheckedChangeListener((b, on) -> {
            int v = invert ? (on ? 0 : 1) : (on ? 1 : 0);
            sp.edit().putInt(key, v).apply();
            changed();
            if (after != null) after.run();
        });
        parent.addView(s);
    }

    private void slider(LinearLayout parent, final String label, final String key,
                        int min, int max, int def, final String unit, final int previewKey) {
        final TextView tv = text("", TA_BODY);
        Slider s = new Slider(this);
        s.setValueFrom(min);
        s.setValueTo(max);
        s.setStepSize(1f);
        s.setTickVisible(false);
        int cur = Cfg.clamp(sp.getInt(key, def), min, max);
        s.setValue(cur);
        tv.setText(label + ": " + cur + unit);
        s.addOnChangeListener((sl, value, fromUser) -> {
            int v = Math.round(value);
            tv.setText(label + ": " + v + unit);
            if (fromUser) {
                sp.edit().putInt(key, v).apply();
                changed();
            }
        });
        s.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(Slider slider) {
            }

            @Override
            public void onStopTrackingTouch(Slider slider) {
                preview(previewKey);
            }
        });
        parent.addView(tv);
        parent.addView(s);
    }

    private MaterialButtonToggleGroup segmented(LinearLayout parent, String[] labels, int selected,
                                                final IntConsumer onSelect) {
        final MaterialButtonToggleGroup g = new MaterialButtonToggleGroup(this);
        g.setSingleSelection(true);
        g.setSelectionRequired(true);
        final int[] ids = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            MaterialButton b = new MaterialButton(this, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setId(View.generateViewId());
            ids[i] = b.getId();
            b.setText(labels[i]);
            b.setTextSize(13);
            b.setSingleLine(true);
            b.setPadding(px(4), b.getPaddingTop(), px(4), b.getPaddingBottom());
            g.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        g.check(ids[Cfg.clamp(selected, 0, ids.length - 1)]);
        g.addOnButtonCheckedListener(new MaterialButtonToggleGroup.OnButtonCheckedListener() {
            @Override
            public void onButtonChecked(MaterialButtonToggleGroup group, int checkedId, boolean isChecked) {
                if (!isChecked) return;
                for (int i = 0; i < ids.length; i++) {
                    if (ids[i] == checkedId) {
                        onSelect.accept(i);
                        return;
                    }
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(6);
        parent.addView(g, lp);
        return g;
    }

    private void hexField(LinearLayout parent, String hint, final String key, int def) {
        TextInputLayout til = new TextInputLayout(this, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        til.setHint(hint);
        TextInputEditText et = new TextInputEditText(til.getContext());
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        et.setSingleLine(true);
        et.setText(hex(sp.getInt(key, def)));
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable e) {
                String t = e.toString().trim();
                if (t.startsWith("#")) t = t.substring(1);
                if (t.length() != 6) return;
                try {
                    int v = 0xFF000000 | (int) Long.parseLong(t, 16);
                    sp.edit().putInt(key, v).apply();
                    changed();
                } catch (NumberFormatException ignored) {
                    // wait for a valid value
                }
            }
        });
        til.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        parent.addView(til, lp);
    }

    // --------------------------------------------------------------- behaviour

    private void changed() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Cfg c = Cfg.load(sp);
                sp.edit()
                        .putInt(Cfg.K_RSTART, c.scol < Cfg.SRC_WHITE ? Cfg.live(this, c.scol, c.tone) : 0)
                        .putInt(Cfg.K_REND, c.ecol < Cfg.SRC_WHITE ? Cfg.live(this, c.ecol, c.tone) : 0)
                        .apply();
            } catch (Throwable ignored) {
                // no dynamic colour on this ROM
            }
        }
        getContentResolver().notifyChange(Uri.parse("content://" + Cfg.AUTHORITY), null);
        refreshHero();
    }

    private void refreshHero() {
        if (heroGlow == null) return;
        Cfg c = Cfg.load(sp);
        heroGlow.configure(GlowView.RIGHT, c.startColor(this), c.endColor(this), c.inten, c.hot != 0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) heroGlow.getLayoutParams();
        lp.width = px(Math.min(c.thick, 140));
        lp.height = px(Math.min(c.len, 150));
        heroGlow.setLayoutParams(lp);
        if (heroAnim == null) heroGlow.setGlow(1f, 1f);
    }

    private void playHero() {
        if (heroAnim != null) heroAnim.cancel();
        Cfg c = Cfg.load(sp);
        heroAnim = GlowAnim.start(heroGlow, c.decay, () -> {
            heroAnim = null;
            heroGlow.setGlow(1f, 1f);
        });
    }

    /** Draws the exact glow the module uses, over this window, at the real button position. */
    @SuppressWarnings("deprecation")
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
        previewView.configure(s.edge, c.startColor(this), c.endColor(this), c.inten, c.hot != 0);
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

    /** Plays the ellipse morph or the lightning in this window, against a default panel pill. */
    @SuppressWarnings("deprecation")
    private void previewFx(boolean bolt) {
        int w = root.getWidth();
        int h = root.getHeight();
        if (w == 0 || h == 0) return;
        final Cfg c = Cfg.load(sp);
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        float[] a = GlowSpec.anchor(c, Cfg.UP, rotation, w, h);
        int edge = GlowSpec.edgeOf(c, Cfg.UP, rotation);
        final RectF pill = new RectF();
        PanelState.defaultRect(pill, w, h, edge);

        if (fxMorphAnim != null) fxMorphAnim.cancel();
        if (fxBoltAnim != null) fxBoltAnim.cancel();
        fxMorphAnim = null;
        fxBoltAnim = null;
        if (fxPreview == null) fxPreview = new FxView(this);
        fxPreview.setMorphOn(false);
        fxPreview.setBoltOn(false);
        fxPreview.setStyle(isNight(), c.startColor(this), c.inten);
        if (fxPreview.getParent() == null) {
            root.addView(fxPreview, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (bolt) {
            fxBoltAnim = FxPlayer.bolt(fxPreview, a[0], a[1], pill.centerX(),
                    pill.top + pill.height() * 0.36f, pill, () -> {
                        fxBoltAnim = null;
                        removeFxIfIdle();
                    });
        } else {
            fxMorphAnim = FxPlayer.morph(fxPreview, a[0], a[1], edge, out -> out.set(pill), c.mdur, () -> {
                fxMorphAnim = null;
                removeFxIfIdle();
            });
        }
    }

    private void removeFxIfIdle() {
        if (fxMorphAnim == null && fxBoltAnim == null && fxPreview != null && fxPreview.getParent() != null) {
            root.removeView(fxPreview);
        }
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Monet colour for the preset chip; falls back on Android < 12 where there is no Monet. */
    private int monet(int accent, int fallback) {
        if (Build.VERSION.SDK_INT < 31) return fallback;
        try {
            return Cfg.live(this, accent, 2);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private static String hex(int argb) {
        return String.format("#%06X", argb & 0xFFFFFF);
    }
}
