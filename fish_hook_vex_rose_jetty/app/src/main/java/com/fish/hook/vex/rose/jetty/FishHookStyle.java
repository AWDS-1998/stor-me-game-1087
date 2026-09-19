package com.fish.hook.vex.rose.jetty;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;

/**
 * Visual contract for Fish Hook.
 *
 * RESKIN RULES (read before renaming anything):
 *  - Every colour of the game lives here, as a single-line opaque int constant in the
 *    exact form used below. The generator rewrites those lines, so keep the spacing
 *    intact and never build a colour from an expression.
 *  - The colour engine reads the NAME to decide how far it may drift:
 *      *TEXT_LIGHT -> forced near-white      *TEXT_DARK -> forced near-black
 *      *BG         -> forced very light or very dark, following the original
 *      anything else -> saturated and hue-shifted together with the whole palette.
 *    That is why the cartoon outline is called INK_TEXT_DARK: it must stay black-ish
 *    in every reskin, otherwise the art style falls apart.
 *  - Alpha is never stored in a constant (the engine forces 0xFF). Use withAlpha().
 *  - All five game templates share these 15 names, in this order, so one reskin
 *    mapping works for the whole catalogue.
 */
public final class FishHookStyle {

    /** background gradient, top */
    public static final int SKY_TOP = 0xFF7ED860;

    /** background gradient, bottom */
    public static final int SKY_BOTTOM = 0xFF268E17;

    /** far parallax scenery */
    public static final int SCENE_FAR = 0xFF68D94E;

    /** near parallax scenery / ground */
    public static final int SCENE_NEAR = 0xFF1C630E;

    /** player body fill */
    public static final int HERO_COLOR = 0xFFD83FC6;

    /** player shading / secondary body part */
    public static final int HERO_SHADE = 0xFFE02ED4;

    /** primary gameplay object */
    public static final int PROP_COLOR = 0xFFB34ED8;

    /** secondary gameplay object */
    public static final int PROP_ALT = 0xFFA4D64F;

    /** pickups, rewards, sparkles */
    public static final int BONUS_COLOR = 0xFFD856B8;

    /** hazards, fail feedback */
    public static final int DANGER_COLOR = 0xFF6343D8;

    /** menu / dialog surface (kept light by the engine) */
    public static final int PANEL_BG = 0xFFF0C2EA;

    /** primary button fill */
    public static final int BUTTON_COLOR = 0xFF6CDC3D;

    /** kept near-white: HUD text, eye whites, clouds */
    public static final int TEXT_LIGHT = 0xFFDABDFC;

    /** kept near-black: text on light panels */
    public static final int TEXT_DARK = 0xFF0A0D0B;

    /** kept near-black: cartoon outline ink (the look depends on it) */
    public static final int INK_TEXT_DARK = 0xFF050606;
    // Typography. The generator swaps these Typeface constants when reskinning,
    // so never write Typeface.create("sans-serif-condensed", Typeface.NORMAL)_BOLD here (it would be rewritten into broken code).
    public static final Typeface DISPLAY = Typeface.create(Typeface.create("sans-serif-condensed", Typeface.NORMAL), Typeface.BOLD);
    public static final Typeface BODY = Typeface.create(Typeface.create("sans-serif-condensed", Typeface.NORMAL), Typeface.NORMAL);
    public static final Typeface SCORE = Typeface.create(Typeface.create("sans-serif-condensed", Typeface.NORMAL), Typeface.BOLD);

    private FishHookStyle() {
    }

    /** Same colour, explicit alpha (0..255). */
    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Linear blend, t = 0 keeps a, t = 1 keeps b. */
    public static int mix(int a, int b, float t) {
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;
        return Color.rgb(
            (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    public static int lighten(int color, float amount) {
        return mix(color, Color.WHITE, amount);
    }

    public static int darken(int color, float amount) {
        return mix(color, Color.BLACK, amount);
    }

    public static float dp(Context context, float value) {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics());
    }
}
