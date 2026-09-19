package com.fish.hook.vex.rose.jetty;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * FISH HOOK - Drop the hook, dodge the jellies.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * FishHookStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "FISH HOOK";
    private static final String GAME_TAGLINE = "Drop the hook, dodge the jellies";
    private static final String PREFS_NAME = "fish_hook_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int START_LIVES = 3;
    private static final int HOOK_SWING = 0;
    private static final int HOOK_DROP = 1;
    private static final int HOOK_REEL = 2;

    private GameView gameView;

    // ============================================================
    // 2. ACTIVITY LIFECYCLE
    // ============================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        gameView = new GameView(this);
        setContentView(gameView);
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onResume() {
        super.onResume();
        gameView.resumeLoop();
    }

    @Override
    protected void onPause() {
        super.onPause();
        gameView.pauseLoop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gameView.releaseSfx();
    }

    @Override
    public void onBackPressed() {
        if (!gameView.handleBack()) {
            super.onBackPressed();
        }
    }

    // ============================================================
    // 3. VIEW + STATE
    // ============================================================

    private class GameView extends View implements Choreographer.FrameCallback {

        // --- frame loop ---
        private final Choreographer choreographer = Choreographer.getInstance();
        private boolean looping;
        private long lastFrameNanos;
        private float clock;

        // --- surface metrics ---
        private float w, h, u;

        // --- painting ---
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmpRect = new RectF();
        private final Path tmpPath = new Path();
        private Paint skyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        // --- session ---
        private int state = STATE_MENU;
        private int difficulty;
        private boolean soundOn = true;
        private int score;
        private int best;
        private boolean newRecord;

        // --- shared fx ---
        private final List<Particle> particles = new ArrayList<Particle>();
        private final List<FloatingText> floaters = new ArrayList<FloatingText>();
        private float shake;

        // --- game specific ---
        private float surfaceY, hookX, hookY, swingPhase, boatBob;
        private int hookState, lives;
        private Fish caught;
        private final List<Fish> school = new ArrayList<Fish>();
        private float spawnTimer;


        // --- ui ---
        private final Button playButton = new Button();
        private final Button resumeButton = new Button();
        private final Button restartButton = new Button();
        private final Button menuButton = new Button();
        private final Button pauseButton = new Button();
        private final Button soundButton = new Button();
        private final Button[] difficultyChips = {new Button(), new Button(), new Button()};

        private final Random random = new Random();
        private final Sfx sfx = new Sfx();

        GameView(Context context) {
            super(context);
            setFocusable(true);
            loadProgress();
            sfx.prepare(context);
        }

        void resumeLoop() {
            if (!looping) {
                looping = true;
                lastFrameNanos = 0L;
                choreographer.postFrameCallback(this);
            }
        }

        void releaseSfx() {
            sfx.release();
        }

        void pauseLoop() {
            looping = false;
            choreographer.removeFrameCallback(this);
            if (state == STATE_PLAY) {
                state = STATE_PAUSED;
            }
        }

        boolean handleBack() {
            if (state == STATE_PLAY) {
                state = STATE_PAUSED;
                invalidate();
                return true;
            }
            if (state == STATE_PAUSED || state == STATE_OVER) {
                state = STATE_MENU;
                resetWorld();
                invalidate();
                return true;
            }
            return false;
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!looping) {
                return;
            }
            float dt = lastFrameNanos == 0L ? 0.016f : (frameTimeNanos - lastFrameNanos) / 1000000000f;
            lastFrameNanos = frameTimeNanos;
            if (dt > 0.05f) {
                dt = 0.05f;
            }
            clock += dt;
            update(dt);
            invalidate();
            choreographer.postFrameCallback(this);
        }

        // ============================================================
        // 4. LAYOUT
        // ============================================================

        @Override
        protected void onSizeChanged(int nw, int nh, int ow, int oh) {
            super.onSizeChanged(nw, nh, ow, oh);
            w = nw;
            h = nh;
            u = w / 100f;
            skyPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                FishHookStyle.SKY_TOP, FishHookStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(FishHookStyle.INK_TEXT_DARK);
            surfaceY = h * 0.24f;

            layoutUi();
            resetWorld();
        }

        private void layoutUi() {
            float bw = 54f * u;
            float bh = 15f * u;
            float cx = w / 2f;

            playButton.set(cx - bw / 2f, h * 0.60f, bw, bh, "PLAY", R.drawable.ic_play, true);
            resumeButton.set(cx - bw / 2f, h * 0.44f, bw, bh, "RESUME", R.drawable.ic_play, true);
            restartButton.set(cx - bw / 2f, h * 0.565f, bw, bh, "RETRY", R.drawable.ic_restart, true);
            menuButton.set(cx - bw / 2f, h * 0.565f + bh + 4f * u, bw, bh * 0.82f, "MENU", 0, false);

            float icon = 13f * u;
            pauseButton.set(w - icon - 5f * u, 6f * u, icon, icon, "", R.drawable.ic_pause, false);
            soundButton.set(5f * u, 6f * u, icon, icon, "", R.drawable.ic_sound_on, false);

            // Stacked vertically on purpose: three chips side by side were wider
            // than the panel and clipped its rounded border on narrow screens.
            float chipW = 44f * u;
            float chipH = 10f * u;
            float chipGap = 4f * u;
            float chipTop = h * 0.395f;
            for (int i = 0; i < 3; i++) {
                difficultyChips[i].set(cx - chipW / 2f, chipTop + i * (chipH + chipGap),
                    chipW, chipH, DIFFICULTY_NAMES[i], 0, false);
            }
        }

        // ============================================================
        // 5. SESSION CONTROL
        // ============================================================

        private void resetWorld() {
            particles.clear();
            floaters.clear();
            score = 0;
            newRecord = false;
            shake = 0f;
            school.clear();
            lives = START_LIVES;
            hookState = HOOK_SWING;
            hookX = w / 2f;
            hookY = surfaceY + 6f * u;
            caught = null;
            swingPhase = 0f;
            spawnTimer = 0f;
            for (int i = 0; i < 6; i++) {
                spawnFish(surfaceY + (0.12f + random.nextFloat() * 0.7f) * (h - surfaceY));
            }
        }

        private void startGame() {
            resetWorld();
            state = STATE_PLAY;
            sfx.play(soundOn, Sfx.POWER);
        }

        private void endGame() {
            if (state == STATE_OVER) {
                return;
            }
            state = STATE_OVER;
            shake = 3.6f * u;
            if (score > best) {
                best = score;
                newRecord = true;
                saveBest();
            }
            sfx.play(soundOn, Sfx.FAIL);
        }

        // --- difficulty curve -------------------------------------------------
        private float hookSpeed() {
            if (difficulty == 0) return 58f * u;
            if (difficulty == 2) return 92f * u;
            return 72f * u;
        }

        private float swimSpeed() {
            float ramp = 1f + Math.min(score, 200) * 0.002f;
            if (difficulty == 0) return 16f * u * ramp;
            if (difficulty == 2) return 30f * u * ramp;
            return 22f * u * ramp;
        }

        private float junkChance() {
            if (difficulty == 0) return 0.14f;
            if (difficulty == 2) return 0.34f;
            return 0.24f;
        }


        // ============================================================
        // 6. UPDATE (game specific)
        // ============================================================

        private void update(float dt) {
            if (w <= 0f) {
                // the first Choreographer frame can fire before onSizeChanged()
                return;
            }
            updateParticles(dt);
            updateFloaters(dt);
            if (shake > 0f) {
                shake -= shake * 6f * dt;
                if (shake < 0.2f) shake = 0f;
            }
            if (state == STATE_MENU) {
                updateAttract(dt);
                return;
            }
            if (state != STATE_PLAY) {
                return;
            }
            boatBob = (float) Math.sin(clock * 1.8f) * 1.6f * u;
            spawnTimer -= dt;
            if (spawnTimer <= 0f && school.size() < 9) {
                spawnFish(surfaceY + (0.15f + random.nextFloat() * 0.7f) * (h - surfaceY));
                spawnTimer = 1.1f;
            }
            float swim = swimSpeed();
            for (int i = school.size() - 1; i >= 0; i--) {
                Fish f = school.get(i);
                if (f == caught) {
                    continue;
                }
                f.x += f.dir * swim * f.speedScale * dt;
                f.wobble += dt * 6f;
                if (f.dir > 0f && f.x - f.size > w + 10f * u) {
                    school.remove(i);
                } else if (f.dir < 0f && f.x + f.size < -10f * u) {
                    school.remove(i);
                }
            }

            if (hookState == HOOK_SWING) {
                swingPhase += dt * 1.6f;
                hookX = w / 2f + (float) Math.sin(swingPhase) * w * 0.36f;
                hookY = surfaceY + 8f * u;
            } else if (hookState == HOOK_DROP) {
                hookY += hookSpeed() * dt;
                if (hookY > h - 4f * u) {
                    hookState = HOOK_REEL;
                }
                for (int i = 0; i < school.size(); i++) {
                    Fish f = school.get(i);
                    float dx = f.x - hookX;
                    float dy = f.y - hookY;
                    if (dx * dx + dy * dy < (f.size + 2f * u) * (f.size + 2f * u)) {
                        caught = f;
                        hookState = HOOK_REEL;
                        sfx.play(soundOn, Sfx.POP, f.junk ? 0.8f : 1.1f);
                        break;
                    }
                }
            } else {
                hookY -= hookSpeed() * 1.15f * dt;
                if (caught != null) {
                    caught.x = hookX;
                    caught.y = hookY + caught.size * 0.6f;
                }
                if (hookY <= surfaceY + 8f * u) {
                    hookY = surfaceY + 8f * u;
                    landCatch();
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            boatBob = (float) Math.sin(clock * 1.8f) * 1.6f * u;
            swingPhase += dt * 1.3f;
            hookX = w / 2f + (float) Math.sin(swingPhase) * w * 0.3f;
            hookY = surfaceY + 8f * u;
            for (int i = 0; i < school.size(); i++) {
                Fish f = school.get(i);
                f.x += f.dir * 14f * u * dt;
                f.wobble += dt * 5f;
                if (f.x > w + 12f * u) f.x = -12f * u;
                if (f.x < -12f * u) f.x = w + 12f * u;
            }
        }

        private void spawnFish(float depth) {
            Fish f = new Fish();
            f.junk = random.nextFloat() < junkChance();
            f.size = f.junk ? 5.4f * u : (4.2f + random.nextFloat() * 3.4f) * u;
            f.value = f.junk ? 0 : (int) (5 + (8f * u - f.size) * 2f);
            f.dir = random.nextBoolean() ? 1f : -1f;
            f.speedScale = 0.7f + random.nextFloat() * 0.8f;
            f.x = f.dir > 0f ? -10f * u : w + 10f * u;
            f.y = depth;
            f.kind = random.nextInt(2);
            school.add(f);
        }

        private void landCatch() {
            hookState = HOOK_SWING;
            if (caught == null) {
                return;
            }
            school.remove(caught);
            if (caught.junk) {
                lives--;
                shake = 3.4f * u;
                burst(hookX, hookY, FishHookStyle.DANGER_COLOR, 18);
                sfx.play(soundOn, Sfx.FAIL);
                caught = null;
                if (lives <= 0) {
                    endGame();
                }
                return;
            }
            score += caught.value;
            popText(hookX, hookY - 4f * u, "+" + caught.value);
            burst(hookX, hookY, FishHookStyle.BONUS_COLOR, 14);
            sfx.play(soundOn, Sfx.COIN);
            caught = null;
        }

        // --- game specific drawing ---
        private void drawFish(Canvas canvas, Fish f) {
            canvas.save();
            canvas.translate(f.x, f.y);
            canvas.scale(f.dir > 0f ? 1f : -1f, 1f);
            canvas.rotate((float) Math.sin(f.wobble) * 5f);
            ink.setStrokeWidth(inkFor(f.size * 1.8f));
            if (f.junk) {
                // Desert mirage jellyfish with beaded fringe tendril tips
                fill.setColor(FishHookStyle.lighten(FishHookStyle.DANGER_COLOR, 0.34f));
                tmpRect.set(-f.size, -f.size * 0.8f, f.size, f.size * 0.8f);
                canvas.drawArc(tmpRect, 180f, 180f, true, fill);
                canvas.drawArc(tmpRect, 180f, 180f, true, ink);
                // Tendrils with micro-bead tips
                for (int i = -2; i <= 2; i++) {
                    float tx = i * f.size * 0.38f;
                    tmpPath.reset();
                    tmpPath.moveTo(tx, 0f);
                    float sway = (float) Math.sin(f.wobble + i) * f.size * 0.25f;
                    tmpPath.quadTo(tx + sway, f.size * 0.6f, tx, f.size * 1.2f);
                    canvas.drawPath(tmpPath, ink);
                    fill.setColor(FishHookStyle.TEXT_LIGHT);
                    canvas.drawCircle(tx, f.size * 1.25f, f.size * 0.08f, fill);
                }
                fill.setColor(FishHookStyle.TEXT_LIGHT);
                canvas.drawCircle(-f.size * 0.3f, -f.size * 0.28f, f.size * 0.14f, fill);
                canvas.drawCircle(f.size * 0.3f, -f.size * 0.28f, f.size * 0.14f, fill);
                canvas.restore();
                return;
            }
            int body = f.kind == 0 ? FishHookStyle.PROP_COLOR : FishHookStyle.PROP_ALT;
            // Tail fin
            fill.setColor(FishHookStyle.darken(body, 0.18f));
            tmpPath.reset();
            tmpPath.moveTo(-f.size * 1.1f, 0f);
            tmpPath.lineTo(-f.size * 1.8f, -f.size * 0.55f);
            tmpPath.lineTo(-f.size * 1.5f, 0f);
            tmpPath.lineTo(-f.size * 1.8f, f.size * 0.55f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            canvas.drawPath(tmpPath, ink);

            // Wide low fish body
            fill.setColor(body);
            tmpRect.set(-f.size * 1.25f, -f.size * 0.62f, f.size * 1.25f, f.size * 0.62f);
            canvas.drawOval(tmpRect, fill);

            // Top highlight crescent
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.TEXT_LIGHT, 100));
            tmpRect.set(-f.size * 0.3f, -f.size * 0.52f, f.size * 0.9f, -f.size * 0.1f);
            canvas.drawOval(tmpRect, fill);

            // Micro-detail: 3 etched scale crescents on flank
            ink.setStrokeWidth(0.8f * u);
            for (int s = 0; s < 3; s++) {
                float sx = -f.size * 0.4f + s * f.size * 0.35f;
                tmpRect.set(sx - f.size * 0.14f, -f.size * 0.18f, sx + f.size * 0.14f, f.size * 0.18f);
                canvas.drawArc(tmpRect, -80f, 160f, false, ink);
            }

            ink.setStrokeWidth(inkFor(f.size * 1.8f));
            tmpRect.set(-f.size * 1.25f, -f.size * 0.62f, f.size * 1.25f, f.size * 0.62f);
            canvas.drawOval(tmpRect, ink);

            // Eye
            fill.setColor(FishHookStyle.TEXT_LIGHT);
            canvas.drawCircle(f.size * 0.64f, -f.size * 0.14f, f.size * 0.20f, fill);
            ink.setStrokeWidth(inkFor(f.size * 0.5f));
            canvas.drawCircle(f.size * 0.64f, -f.size * 0.14f, f.size * 0.20f, ink);
            fill.setColor(FishHookStyle.INK_TEXT_DARK);
            canvas.drawCircle(f.size * 0.70f, -f.size * 0.14f, f.size * 0.10f, fill);
            fill.setColor(FishHookStyle.TEXT_LIGHT);
            canvas.drawCircle(f.size * 0.67f, -f.size * 0.17f, f.size * 0.04f, fill);
            canvas.restore();
        }

        private void drawBoat(Canvas canvas) {
            float bx = w / 2f;
            float by = surfaceY + boatBob;
            // Desert skiff hull with low profile
            fill.setColor(FishHookStyle.HERO_COLOR);
            tmpPath.reset();
            tmpPath.moveTo(bx - 20f * u, by - 5f * u);
            tmpPath.lineTo(bx + 20f * u, by - 5f * u);
            tmpPath.lineTo(bx + 13f * u, by + 4f * u);
            tmpPath.lineTo(bx - 13f * u, by + 4f * u);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(1.8f * u);
            canvas.drawPath(tmpPath, ink);

            // Micro-detail: 2 wooden plank grain lines on hull
            ink.setStrokeWidth(0.8f * u);
            canvas.drawLine(bx - 16f * u, by - 2f * u, bx + 16f * u, by - 2f * u, ink);
            canvas.drawLine(bx - 14f * u, by + 1f * u, bx + 14f * u, by + 1f * u, ink);

            // Cabin / Fisherman with desert keffiyeh
            fill.setColor(FishHookStyle.HERO_SHADE);
            tmpRect.set(bx - 6f * u, by - 16f * u, bx + 6f * u, by - 5f * u);
            canvas.drawRoundRect(tmpRect, 3f * u, 3f * u, fill);
            ink.setStrokeWidth(1.5f * u);
            canvas.drawRoundRect(tmpRect, 3f * u, 3f * u, ink);
            // Keffiyeh headband accent
            fill.setColor(FishHookStyle.BONUS_COLOR);
            canvas.drawRect(bx - 6f * u, by - 15f * u, bx + 6f * u, by - 13.5f * u, fill);

            drawEyes(canvas, bx, by - 10f * u, 2.2f * u,
                (hookX - bx) / w * 2f * u, 0f, state == STATE_OVER);
        }


        // ============================================================
        // 7. DRAW
        // ============================================================

        @Override
        protected void onDraw(Canvas canvas) {
            if (w <= 0f) {
                return;
            }
            canvas.save();
            if (shake > 0f) {
                canvas.translate(
                    (random.nextFloat() - 0.5f) * shake,
                    (random.nextFloat() - 0.5f) * shake);
            }
            drawSky(canvas);
            drawScenery(canvas);
            drawWorld(canvas);
            drawParticles(canvas);
            drawFloaters(canvas);
            canvas.restore();
            drawHud(canvas);
            drawOverlay(canvas);
        }

        private void drawSky(Canvas canvas) {
            canvas.drawRect(0f, 0f, w, h, skyPaint);
        }

        private void drawScenery(Canvas canvas) {
            // Low dusk sun disc
            float sunY = surfaceY * 0.45f;
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.BONUS_COLOR, 170));
            canvas.drawCircle(w * 0.72f, sunY, 18f * u, fill);

            // Far desert sand dune ridge above water
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.SCENE_FAR, 140));
            tmpPath.reset();
            tmpPath.moveTo(0f, surfaceY);
            tmpPath.quadTo(w * 0.35f, surfaceY - 14f * u, w * 0.7f, surfaceY - 5f * u);
            tmpPath.quadTo(w * 0.85f, surfaceY - 2f * u, w, surfaceY - 8f * u);
            tmpPath.lineTo(w, surfaceY);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);

            // Micro-detail: 3 small stone pebbles flanking dune
            fill.setColor(FishHookStyle.SCENE_NEAR);
            canvas.drawCircle(w * 0.32f, surfaceY - 6f * u, 1.2f * u, fill);
            canvas.drawCircle(w * 0.36f, surfaceY - 5f * u, 0.8f * u, fill);
            canvas.drawCircle(w * 0.40f, surfaceY - 6.5f * u, 1f * u, fill);

            // Water surface tint
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.TEXT_LIGHT, 35));
            canvas.drawRect(0f, 0f, w, surfaceY, fill);

            // Underwater drifting bubbles / dust motes
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.SCENE_FAR, 130));
            for (int i = 0; i < 5; i++) {
                float bx = w * (0.12f + i * 0.19f);
                float by = h - (float) ((clock * 10f * u + i * 42f * u) % (h - surfaceY));
                canvas.drawCircle(bx, by, 1.8f * u, fill);
            }

            // Layered seabed sand banks with ripples
            fill.setColor(FishHookStyle.SCENE_NEAR);
            tmpRect.set(-10f * u, h - 10f * u, w + 10f * u, h + 10f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.TEXT_LIGHT, 30));
            canvas.drawRect(0f, h - 6f * u, w, h - 4.5f * u, fill);
        }

        private void drawWorld(Canvas canvas) {
            ink.setStrokeWidth(1.6f * u);
            canvas.drawLine(0f, surfaceY, w, surfaceY, ink);
            for (int i = 0; i < school.size(); i++) {
                drawFish(canvas, school.get(i));
            }
            ink.setStrokeWidth(1.1f * u);
            canvas.drawLine(w / 2f, surfaceY - 4f * u, hookX, hookY, ink);
            fill.setColor(FishHookStyle.BONUS_COLOR);
            canvas.drawCircle(hookX, hookY, 2.4f * u, fill);
            ink.setStrokeWidth(1.5f * u);
            tmpRect.set(hookX - 3f * u, hookY, hookX + 3f * u, hookY + 6f * u);
            canvas.drawArc(tmpRect, 0f, 180f, false, ink);
            drawBoat(canvas);
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                fill.setColor(i < lives ? FishHookStyle.DANGER_COLOR
                    : FishHookStyle.withAlpha(FishHookStyle.INK_TEXT_DARK, 90));
                drawHeart(canvas, 7f * u + i * 9f * u, 24f * u, 3.4f * u);
            }
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(FishHookStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            float left = w / 2f - pillWidth / 2f;
            float right = w / 2f + pillWidth / 2f;
            float top = 3.5f * u;
            float bottom = 19f * u;
            // Desert-dusk: Rounded-top only silhouette
            tmpPath.reset();
            tmpPath.moveTo(left, bottom);
            tmpPath.lineTo(left, top + 7f * u);
            tmpPath.quadTo(left, top, left + 7f * u, top);
            tmpPath.lineTo(right - 7f * u, top);
            tmpPath.quadTo(right, top, right, top + 7f * u);
            tmpPath.lineTo(right, bottom);
            tmpPath.close();

            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.INK_TEXT_DARK, 180));
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(1.3f * u);
            canvas.drawPath(tmpPath, ink);

            // Micro-detail: 2 micro sun ticks flanking score
            fill.setColor(FishHookStyle.BONUS_COLOR);
            canvas.drawCircle(left + 3f * u, (top + bottom) / 2f, 1f * u, fill);
            canvas.drawCircle(right - 3f * u, (top + bottom) / 2f, 1f * u, fill);

            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, FishHookStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.INK_TEXT_DARK, 65));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    FishHookStyle.BUTTON_COLOR);
                text.setTypeface(FishHookStyle.BODY);
                text.setColor(FishHookStyle.TEXT_DARK);
                text.setTextSize(4.2f * u);
                text.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(GAME_TAGLINE, w / 2f, h * 0.305f, text);
                drawBestRow(canvas, h * 0.36f);
                for (int i = 0; i < 3; i++) {
                    drawChip(canvas, difficultyChips[i], i == difficulty);
                }
                drawButton(canvas, playButton);
                soundButton.iconRes = soundOn ? R.drawable.ic_sound_on : R.drawable.ic_sound_off;
                drawButton(canvas, soundButton);
            } else if (state == STATE_PAUSED) {
                drawPanel(canvas, h * 0.30f, h * 0.30f);
                drawOutlinedText(canvas, "PAUSED", w / 2f, h * 0.39f, 9f * u,
                    FishHookStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? FishHookStyle.BONUS_COLOR : FishHookStyle.DANGER_COLOR);
                text.setTypeface(FishHookStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(FishHookStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, FishHookStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(FishHookStyle.DISPLAY);
            text.setColor(FishHookStyle.TEXT_DARK);
            text.setTextSize(5.2f * u);
            text.setTextAlign(Paint.Align.LEFT);
            String label = DIFFICULTY_NAMES[difficulty] + "  " + best;
            float textWidth = text.measureText(label);
            float startX = w / 2f - (textWidth + 8f * u) / 2f;
            if (trophy != null) {
                canvas.save();
                canvas.translate(startX, y - 5f * u);
                trophy.draw(canvas);
                canvas.restore();
            }
            canvas.drawText(label, startX + 8f * u, y, text);
        }

        // ============================================================
        // 8. CARTOON TOOLKIT (shared by every template in the catalogue)
        // ============================================================

        private void drawEyes(Canvas canvas, float cx, float cy, float r,
                              float lookX, float lookY, boolean dizzy) {
            float spacing = r * 1.6f;
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * spacing;
                fill.setColor(FishHookStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.20f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.24f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(FishHookStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(FishHookStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.15f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            ink.setStrokeWidth(width * 0.12f);
            tmpPath.reset();
            float curve = width * 0.35f * (mood >= 0f ? 1f : -1f);
            float amount = Math.abs(mood) < 0.25f ? 0.25f : Math.abs(mood);
            tmpPath.moveTo(cx - width / 2f, cy);
            tmpPath.quadTo(cx, cy + curve * amount * 1.6f, cx + width / 2f, cy);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawCloud(Canvas canvas, float cx, float cy, float r) {
            canvas.drawCircle(cx, cy, r, fill);
            canvas.drawCircle(cx - r * 0.85f, cy + r * 0.25f, r * 0.65f, fill);
            canvas.drawCircle(cx + r * 0.9f, cy + r * 0.2f, r * 0.7f, fill);
            tmpRect.set(cx - r * 1.1f, cy, cx + r * 1.2f, cy + r * 0.9f);
            canvas.drawRoundRect(tmpRect, r * 0.45f, r * 0.45f, fill);
        }

        private void drawStarShape(Canvas canvas, float cx, float cy, float r, float rotation,
                                   boolean outline) {
            tmpPath.reset();
            for (int i = 0; i < 10; i++) {
                float radius = (i % 2 == 0) ? r : r * 0.46f;
                double angle = rotation + i * Math.PI / 5d - Math.PI / 2d;
                float px = cx + (float) Math.cos(angle) * radius;
                float py = cy + (float) Math.sin(angle) * radius;
                if (i == 0) {
                    tmpPath.moveTo(px, py);
                } else {
                    tmpPath.lineTo(px, py);
                }
            }
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            if (outline) {
                ink.setStrokeWidth(r * 0.24f);
                canvas.drawPath(tmpPath, ink);
            }
        }

        private void drawHeart(Canvas canvas, float cx, float cy, float r) {
            tmpPath.reset();
            tmpPath.moveTo(cx, cy + r);
            tmpPath.cubicTo(cx - r * 1.6f, cy - r * 0.2f, cx - r * 0.55f, cy - r * 1.3f, cx, cy - r * 0.45f);
            tmpPath.cubicTo(cx + r * 0.55f, cy - r * 1.3f, cx + r * 1.6f, cy - r * 0.2f, cx, cy + r);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(r * 0.30f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            // Desert-dusk: Rounded-top only silhouette
            float r = Math.min(radius, (right - left) * 0.25f);
            tmpPath.reset();
            tmpPath.moveTo(left, bottom);
            tmpPath.lineTo(left, top + r);
            tmpPath.quadTo(left, top, left + r, top);
            tmpPath.lineTo(right - r, top);
            tmpPath.quadTo(right, top, right, top + r);
            tmpPath.lineTo(right, bottom);
            tmpPath.close();

            fill.setColor(color);
            canvas.drawPath(tmpPath, fill);
            fill.setColor(FishHookStyle.withAlpha(FishHookStyle.TEXT_LIGHT, 70));
            canvas.drawRect(left + r * 0.5f, top + 1f * u, right - r * 0.5f, top + (bottom - top) * 0.35f, fill);

            ink.setStrokeWidth(inkFor(Math.min(right - left, bottom - top)));
            canvas.drawPath(tmpPath, ink);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.10f;
            if (width < 0.8f * u) width = 0.8f * u;
            if (width > 1.6f * u) width = 1.6f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float left = margin;
            float right = w - margin;
            float bottom = top + height;
            float topR = 8f * u;
            float botR = 1.5f * u;

            // Shadow
            tmpPath.reset();
            tmpPath.moveTo(left, bottom + 1.8f * u);
            tmpPath.lineTo(left, top + topR + 1.8f * u);
            tmpPath.quadTo(left, top + 1.8f * u, left + topR, top + 1.8f * u);
            tmpPath.lineTo(right - topR, top + 1.8f * u);
            tmpPath.quadTo(right, top + 1.8f * u, right, top + topR + 1.8f * u);
            tmpPath.lineTo(right, bottom + 1.8f * u);
            tmpPath.close();
            fill.setColor(FishHookStyle.darken(FishHookStyle.PANEL_BG, 0.3f));
            canvas.drawPath(tmpPath, fill);

            // Panel body
            tmpPath.reset();
            tmpPath.moveTo(left, bottom);
            tmpPath.lineTo(left, top + topR);
            tmpPath.quadTo(left, top, left + topR, top);
            tmpPath.lineTo(right - topR, top);
            tmpPath.quadTo(right, top, right, top + topR);
            tmpPath.lineTo(right, bottom);
            tmpPath.close();
            fill.setColor(FishHookStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);

            // Micro-detail: 2 subtle corner notch ticks
            ink.setColor(FishHookStyle.withAlpha(FishHookStyle.BUTTON_COLOR, 160));
            ink.setStrokeWidth(1.2f * u);
            canvas.drawLine(left + topR, top + 2.5f * u, left + topR + 4f * u, top + 2.5f * u, ink);
            canvas.drawLine(right - topR - 4f * u, top + 2.5f * u, right - topR, top + 2.5f * u, ink);

            ink.setColor(FishHookStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(1.5f * u);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            float left = b.x;
            float right = b.x + b.width;
            float top = b.y + press;
            float bottom = b.y + b.height + press;
            float r = b.height * 0.38f;

            // Rounded-top only button
            tmpPath.reset();
            tmpPath.moveTo(left, bottom);
            tmpPath.lineTo(left, top + r);
            tmpPath.quadTo(left, top, left + r, top);
            tmpPath.lineTo(right - r, top);
            tmpPath.quadTo(right, top, right, top + r);
            tmpPath.lineTo(right, bottom);
            tmpPath.close();

            fill.setColor(b.primary ? FishHookStyle.BUTTON_COLOR : FishHookStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawPath(tmpPath, ink);

            int contentColor = b.primary ? FishHookStyle.TEXT_LIGHT : FishHookStyle.TEXT_DARK;
            float iconSize = b.height * 0.52f;
            float centerY = b.y + b.height / 2f + press;
            if (b.label.length() == 0) {
                Drawable icon = getIcon(b.iconRes, contentColor, iconSize);
                if (icon != null) {
                    canvas.save();
                    canvas.translate(b.x + b.width / 2f - iconSize / 2f, centerY - iconSize / 2f);
                    icon.draw(canvas);
                    canvas.restore();
                }
                return;
            }
            text.setTypeface(FishHookStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(contentColor);
            text.setTextAlign(Paint.Align.CENTER);
            float labelWidth = text.measureText(b.label);
            float contentLeft = b.x + b.width / 2f - labelWidth / 2f;
            if (b.iconRes != 0) {
                contentLeft -= iconSize * 0.7f;
                Drawable icon = getIcon(b.iconRes, contentColor, iconSize);
                if (icon != null) {
                    canvas.save();
                    canvas.translate(contentLeft - iconSize * 0.4f, centerY - iconSize / 2f);
                    icon.draw(canvas);
                    canvas.restore();
                }
            }
            canvas.drawText(b.label, contentLeft + labelWidth / 2f + (b.iconRes != 0 ? iconSize * 0.5f : 0f),
                centerY + b.height * 0.15f, text);
        }

        private void drawChip(Canvas canvas, Button b, boolean selected) {
            float r = b.height * 0.35f;
            tmpPath.reset();
            tmpPath.moveTo(b.x, b.y + b.height);
            tmpPath.lineTo(b.x, b.y + r);
            tmpPath.quadTo(b.x, b.y, b.x + r, b.y);
            tmpPath.lineTo(b.x + b.width - r, b.y);
            tmpPath.quadTo(b.x + b.width, b.y, b.x + b.width, b.y + r);
            tmpPath.lineTo(b.x + b.width, b.y + b.height);
            tmpPath.close();

            fill.setColor(selected ? FishHookStyle.BUTTON_COLOR
                : FishHookStyle.darken(FishHookStyle.PANEL_BG, 0.08f));
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawPath(tmpPath, ink);

            text.setTypeface(FishHookStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? FishHookStyle.TEXT_LIGHT : FishHookStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(FishHookStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.18f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(FishHookStyle.withAlpha(FishHookStyle.INK_TEXT_DARK, Color.alpha(color)));
            canvas.drawText(value, cx, cy, text);
            text.setStyle(Paint.Style.FILL);
            text.setColor(color);
            canvas.drawText(value, cx, cy, text);
        }

        private Drawable getIcon(int resId, int tint, float size) {
            if (resId == 0) {
                return null;
            }
            Drawable d = getContext().getDrawable(resId);
            if (d == null) {
                return null;
            }
            d = d.mutate();
            d.setTint(tint);
            d.setBounds(0, 0, (int) size, (int) size);
            return d;
        }
        // ============================================================
        // 9. INPUT, FX, STORAGE
        // ============================================================

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (state == STATE_PLAY && !pauseButton.hit(x, y)) {
                        if (hookState == HOOK_SWING) {
                            hookState = HOOK_DROP;
                            sfx.play(soundOn, Sfx.SPLASH);
                        }
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (state == STATE_PLAY) {
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state == STATE_PLAY && !pauseButton.hit(x, y)) {
                    }
                    handleRelease(x, y);
                    pressButtons(x, y, false);
                    return true;
                default:
                    return true;
            }
        }

        private void pressButtons(float x, float y, boolean down) {
            playButton.pressed = down && playButton.hit(x, y);
            resumeButton.pressed = down && resumeButton.hit(x, y);
            restartButton.pressed = down && restartButton.hit(x, y);
            menuButton.pressed = down && menuButton.hit(x, y);
            pauseButton.pressed = down && pauseButton.hit(x, y);
        }

        private void handleRelease(float x, float y) {
            if (state == STATE_PLAY) {
                if (pauseButton.hit(x, y)) {
                    state = STATE_PAUSED;
                    sfx.play(soundOn, Sfx.CLICK);
                }
                return;
            }
            if (state == STATE_MENU) {
                if (playButton.hit(x, y)) {
                    startGame();
                    return;
                }
                if (soundButton.hit(x, y)) {
                    soundOn = !soundOn;
                    saveSettings();
                    sfx.play(soundOn, Sfx.CLICK);
                    return;
                }
                for (int i = 0; i < 3; i++) {
                    if (difficultyChips[i].hitExact(x, y)) {
                        difficulty = i;
                        saveSettings();
                        loadBest();
                        resetWorld();
                        sfx.play(soundOn, Sfx.CLICK);
                        return;
                    }
                }
                return;
            }
            if (state == STATE_PAUSED) {
                if (resumeButton.hit(x, y)) {
                    state = STATE_PLAY;
                } else if (menuButton.hit(x, y)) {
                    state = STATE_MENU;
                    resetWorld();
                }
                return;
            }
            if (state == STATE_OVER) {
                if (restartButton.hit(x, y)) {
                    startGame();
                } else if (menuButton.hit(x, y)) {
                    state = STATE_MENU;
                    resetWorld();
                }
            }
        }

        private void burst(float x, float y, int color, int count) {
            for (int i = 0; i < count; i++) {
                Particle p = new Particle();
                p.x = x;
                p.y = y;
                double angle = random.nextFloat() * Math.PI * 2d;
                float speed = (14f + random.nextFloat() * 40f) * u;
                p.vx = (float) Math.cos(angle) * speed;
                p.vy = (float) Math.sin(angle) * speed;
                p.life = 0.4f + random.nextFloat() * 0.4f;
                p.maxLife = p.life;
                p.size = (0.9f + random.nextFloat() * 1.8f) * u;
                p.color = color;
                particles.add(p);
            }
        }

        private void popText(float x, float y, String label) {
            FloatingText t = new FloatingText();
            t.x = x;
            t.y = y;
            t.life = 1f;
            t.label = label;
            floaters.add(t);
        }

        private void updateParticles(float dt) {
            for (int i = particles.size() - 1; i >= 0; i--) {
                Particle p = particles.get(i);
                p.life -= dt;
                if (p.life <= 0f) {
                    particles.remove(i);
                    continue;
                }
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.vy += 120f * u * dt;
            }
        }

        private void updateFloaters(float dt) {
            for (int i = floaters.size() - 1; i >= 0; i--) {
                FloatingText t = floaters.get(i);
                t.life -= dt;
                t.y -= 16f * u * dt;
                if (t.life <= 0f) {
                    floaters.remove(i);
                }
            }
        }

        private void drawParticles(Canvas canvas) {
            for (int i = 0; i < particles.size(); i++) {
                Particle p = particles.get(i);
                float t = p.life / p.maxLife;
                fill.setColor(FishHookStyle.withAlpha(p.color, (int) (240f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), fill);
                fill.setColor(FishHookStyle.withAlpha(FishHookStyle.TEXT_LIGHT, (int) (200f * t)));
                canvas.drawCircle(p.x, p.y, p.size * 0.22f, fill);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    FishHookStyle.withAlpha(FishHookStyle.BONUS_COLOR, (int) (255 * t.life)));
            }
        }

        private void loadProgress() {
            SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            difficulty = prefs.getInt(KEY_DIFFICULTY, 1);
            soundOn = prefs.getBoolean(KEY_SOUND, true);
            best = prefs.getInt(KEY_BEST + difficulty, 0);
        }

        private void loadBest() {
            SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            best = prefs.getInt(KEY_BEST + difficulty, 0);
        }

        private void saveBest() {
            getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_BEST + difficulty, best).apply();
        }

        private void saveSettings() {
            getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_DIFFICULTY, difficulty)
                .putBoolean(KEY_SOUND, soundOn)
                .apply();
        }
    }

    // ============================================================
    // ENTITIES
    // ============================================================

    private static class Fish {
        float x, y, size, dir, speedScale, wobble;
        int value, kind;
        boolean junk;
    }

    private static class Particle {
        float x, y, vx, vy, life, maxLife, size;
        int color;
    }

    private static class FloatingText {
        float x, y, life;
        String label = "";
    }

    private static class Button {
        float x, y, width, height;
        String label = "";
        int iconRes;
        boolean primary;
        boolean pressed;

        void set(float x, float y, float width, float height, String label, int iconRes,
                 boolean primary) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.label = label;
            this.iconRes = iconRes;
            this.primary = primary;
        }

        boolean hit(float px, float py) {
            return px >= x - width * 0.1f && px <= x + width * 1.1f
                && py >= y - height * 0.25f && py <= y + height * 1.25f;
        }

        /** No forgiving margin: stacked chips would otherwise share touch area. */
        boolean hitExact(float px, float py) {
            return px >= x && px <= x + width && py >= y && py <= y + height;
        }
    }

    /**
     * Cartoon sound engine.
     *
     * Every voice is SYNTHESISED at first launch (pitch sweeps, vibrato, harmonics,
     * filtered noise) into a small WAV in the app cache and played through SoundPool.
     * Nothing is shipped, downloaded or sampled from anywhere, so there is no licence
     * attached to any of it. Each play gets a small random pitch shift so repeated
     * events never sound mechanical.
     */
    private static class Sfx {

        static final int CLICK = 0;
        static final int JUMP = 1;
        static final int LAND = 2;
        static final int POP = 3;
        static final int COIN = 4;
        static final int WHOOSH = 5;
        static final int HIT = 6;
        static final int POWER = 7;
        static final int FAIL = 8;
        static final int SPLASH = 9;
        private static final int VOICES = 10;
        private static final int RATE = 22050;
        private static final String[] NAMES = {
            "click", "jump", "land", "pop", "coin", "whoosh", "hit", "power", "fail", "splash"};
        /** Per voice loudness: UI ticks sit well under the rewarding sounds. */
        private static final float[] VOLUME = {
            0.40f, 0.70f, 0.62f, 0.58f, 0.72f, 0.48f, 0.66f, 0.74f, 0.66f, 0.58f};
        /** Minimum ms between two plays of the SAME voice, so nothing machine-guns. */
        private static final int[] MIN_GAP_MS = {110, 70, 70, 80, 70, 90, 70, 260, 260, 90};

        private SoundPool pool;
        private final int[] soundIds = new int[VOICES];
        private final long[] lastPlayed = new long[VOICES];
        private final boolean[] loaded = new boolean[VOICES];
        private final Random random = new Random();

        void prepare(final Context context) {
            if (pool != null) {
                return;
            }
            try {
                AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
                pool = new SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attributes)
                    .build();
                pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
                    @Override
                    public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                        if (status != 0) {
                            return;
                        }
                        for (int i = 0; i < VOICES; i++) {
                            if (soundIds[i] == sampleId) {
                                loaded[i] = true;
                            }
                        }
                    }
                });
            } catch (Exception ignored) {
                pool = null;
                return;
            }
            final Context app = context.getApplicationContext();
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    buildVoices(app);
                }
            });
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
        }

        void play(boolean enabled, int voice) {
            play(enabled, voice, 1f);
        }

        void play(boolean enabled, int voice, float pitch) {
            if (!enabled || pool == null || voice < 0 || voice >= VOICES || !loaded[voice]) {
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastPlayed[voice] < MIN_GAP_MS[voice]) {
                return;
            }
            lastPlayed[voice] = now;
            float rate = pitch * (0.95f + random.nextFloat() * 0.1f);
            if (rate < 0.5f) rate = 0.5f;
            if (rate > 2f) rate = 2f;
            float volume = VOLUME[voice] * 0.8f;
            try {
                pool.play(soundIds[voice], volume, volume, 1, 0, rate);
            } catch (Exception ignored) {
                // never let audio break the frame loop
            }
        }

        void release() {
            if (pool != null) {
                try {
                    pool.release();
                } catch (Exception ignored) {
                }
                pool = null;
            }
        }

        // ---------- synthesis ----------

        private void buildVoices(Context context) {
            for (int i = 0; i < VOICES; i++) {
                try {
                    File file = new File(context.getCacheDir(), "sfx_" + NAMES[i] + ".wav");
                    if (!file.exists() || file.length() < 64) {
                        writeWav(file, render(i));
                    }
                    if (pool != null) {
                        soundIds[i] = pool.load(file.getAbsolutePath(), 1);
                    }
                } catch (Exception ignored) {
                    // a missing voice simply stays silent
                }
            }
        }

        private short[] render(int voice) {
            switch (voice) {
                case JUMP: return renderBoing();
                case LAND: return renderThud();
                case POP: return renderPop();
                case COIN: return renderCoin();
                case WHOOSH: return renderWhoosh();
                case HIT: return renderHit();
                case POWER: return renderPower();
                case FAIL: return renderFail();
                case SPLASH: return renderSplash();
                default: return renderClick();
            }
        }

        /** Springy cartoon boing: fast rising bend plus a wobble. */
        private short[] renderBoing() {
            double duration = 0.26;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double freq = 250 + 700 * Math.pow(k, 0.42) + Math.sin(2 * Math.PI * 17 * t) * 55 * (1 - k);
                phase += 2 * Math.PI * freq / RATE;
                double wave = Math.sin(phase) * 0.72 + Math.sin(phase * 2) * 0.2 + Math.sin(phase * 3) * 0.08;
                double env = Math.pow(1 - k, 1.7) * Math.min(1, k * 28);
                out[i] = clip(wave * env * 0.9);
            }
            return out;
        }

        /** Soft landing thump, pitch drops fast. */
        private short[] renderThud() {
            double duration = 0.17;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double freq = 200 * Math.pow(1 - k, 1.1) + 52;
                phase += 2 * Math.PI * freq / RATE;
                double body = Math.sin(phase) * 0.85 + Math.sin(phase * 1.5) * 0.15;
                double noise = (random.nextDouble() * 2 - 1) * Math.pow(1 - k, 7) * 0.22;
                double env = Math.pow(1 - k, 1.3) * Math.min(1, k * 60);
                out[i] = clip((body + noise) * env * 0.78);
            }
            return out;
        }

        /** Bubble pop: tiny click then a quick downward blip. */
        private short[] renderPop() {
            double duration = 0.11;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double freq = 1250 * Math.pow(1 - k, 0.75) + 380;
                phase += 2 * Math.PI * freq / RATE;
                double wave = Math.sin(phase) * 0.6 + Math.signum(Math.sin(phase)) * 0.25;
                double noise = (random.nextDouble() * 2 - 1) * Math.pow(1 - k, 14) * 0.22;
                double env = Math.pow(1 - k, 1.2) * Math.min(1, k * 90);
                out[i] = clip((wave + noise) * env * 0.62);
            }
            return out;
        }

        /** Two note pickup, the classic "ding-dling". */
        private short[] renderCoin() {
            double duration = 0.24;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double freq = t < 0.06 ? 1046 : 1568;
                double local = t < 0.06 ? t / 0.06 : (t - 0.06) / (duration - 0.06);
                phase += 2 * Math.PI * freq / RATE;
                double wave = Math.sin(phase) * 0.72 + Math.sin(phase * 2) * 0.2 + Math.sin(phase * 3) * 0.04;
                double env = t < 0.06
                    ? Math.min(1, local * 8) * 0.9
                    : Math.pow(1 - local, 1.5);
                out[i] = clip(wave * env * 0.72);
            }
            return out;
        }

        /**
         * Air swipe. Two lowpass poles with a deliberately low cutoff plus a soft tonal
         * body: the first version kept 61% of its energy above 3 kHz, which reads as
         * hiss and gets tiring fast.
         */
        private short[] renderWhoosh() {
            double duration = 0.20;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double low = 0, low2 = 0, phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = (double) i / n;
                double cutoff = 0.025 + 0.085 * Math.sin(Math.PI * k);
                double noise = random.nextDouble() * 2 - 1;
                low += cutoff * (noise - low);
                low2 += cutoff * (low - low2);
                double freq = 250 + 200 * Math.sin(Math.PI * k);
                phase += 2 * Math.PI * freq / RATE;
                double body = Math.sin(phase) * 0.3;
                double env = Math.sin(Math.PI * Math.pow(k, 0.9));
                out[i] = clip((low2 * 2.6 + body) * env * 0.75);
            }
            return out;
        }

        /** Crunchy hit: noise burst over a low body. */
        private short[] renderHit() {
            double duration = 0.24;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0, low = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double freq = 150 * Math.pow(1 - k, 1.4) + 60;
                phase += 2 * Math.PI * freq / RATE;
                double noise = random.nextDouble() * 2 - 1;
                low += 0.16 * (noise - low);
                double env = Math.pow(1 - k, 1.8) * Math.min(1, k * 120);
                double mix = Math.sin(phase) * 0.78 + low * 0.7 * Math.pow(1 - k, 2.4);
                out[i] = clip(Math.tanh(mix * 1.25) * env * 0.7);
            }
            return out;
        }

        /** Rising four note fanfare for rewards. */
        private short[] renderPower() {
            double duration = 0.52;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double[] notes = {523.25, 659.25, 783.99, 1046.5};
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                int index = (int) (t / (duration / notes.length));
                if (index > notes.length - 1) index = notes.length - 1;
                double local = (t - index * duration / notes.length) / (duration / notes.length);
                double freq = notes[index] * (1 + Math.sin(2 * Math.PI * 6 * t) * 0.006);
                phase += 2 * Math.PI * freq / RATE;
                double wave = Math.sin(phase) * 0.6 + Math.sin(phase * 2) * 0.25 + Math.sin(phase * 4) * 0.1;
                double env = Math.min(1, local * 12) * Math.pow(1 - local, 0.6)
                    * (index == notes.length - 1 ? 1.1 : 0.85);
                out[i] = clip(wave * env * 0.75);
            }
            return out;
        }

        /** Descending "wah wah" for a lost life or game over. */
        private short[] renderFail() {
            double duration = 0.62;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double[] notes = {440, 370, 294};
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                int index = (int) (t / (duration / notes.length));
                if (index > notes.length - 1) index = notes.length - 1;
                double local = (t - index * duration / notes.length) / (duration / notes.length);
                double freq = notes[index] * (1 - 0.12 * local)
                    * (1 + Math.sin(2 * Math.PI * 5.5 * t) * 0.02);
                phase += 2 * Math.PI * freq / RATE;
                double wave = Math.sin(phase) * 0.55 + Math.signum(Math.sin(phase)) * 0.2
                    + Math.sin(phase * 2) * 0.15;
                double env = Math.min(1, local * 10) * Math.pow(1 - local, 0.8) * 0.9;
                out[i] = clip(wave * env * 0.8);
            }
            return out;
        }

        /** Water splash: bright noise collapsing into bubbles. */
        private short[] renderSplash() {
            double duration = 0.34;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double low = 0, phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double noise = random.nextDouble() * 2 - 1;
                double cutoff = 0.24 * Math.pow(1 - k, 1.6) + 0.02;
                low += cutoff * (noise - low);
                double bubbleFreq = 420 + 260 * Math.sin(2 * Math.PI * 7 * t);
                phase += 2 * Math.PI * bubbleFreq / RATE;
                double bubbles = Math.sin(phase) * 0.35 * Math.pow(k, 1.5) * Math.pow(1 - k, 1.2);
                double env = Math.pow(1 - k, 1.4) * Math.min(1, k * 50);
                out[i] = clip((low * 2.2 + bubbles) * env * 0.72);
            }
            return out;
        }

        /** Soft UI blip. */
        private short[] renderClick() {
            double duration = 0.07;
            int n = (int) (RATE * duration);
            short[] out = new short[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / RATE;
                double k = t / duration;
                double freq = 760 * Math.pow(1 - k, 0.5) + 320;
                phase += 2 * Math.PI * freq / RATE;
                double env = Math.pow(1 - k, 2.2) * Math.min(1, k * 40);
                out[i] = clip((Math.sin(phase) * 0.8 + Math.sin(phase * 2) * 0.2) * env * 0.7);
            }
            return out;
        }

        private short clip(double value) {
            double v = Math.tanh(value) * 30000;
            if (v > 32767) v = 32767;
            if (v < -32768) v = -32768;
            return (short) v;
        }

        private void writeWav(File file, short[] data) throws IOException {
            int payload = data.length * 2;
            byte[] out = new byte[44 + payload];
            putAscii(out, 0, "RIFF");
            putInt(out, 4, 36 + payload);
            putAscii(out, 8, "WAVE");
            putAscii(out, 12, "fmt ");
            putInt(out, 16, 16);
            putShort(out, 20, (short) 1);
            putShort(out, 22, (short) 1);
            putInt(out, 24, RATE);
            putInt(out, 28, RATE * 2);
            putShort(out, 32, (short) 2);
            putShort(out, 34, (short) 16);
            putAscii(out, 36, "data");
            putInt(out, 40, payload);
            for (int i = 0; i < data.length; i++) {
                out[44 + i * 2] = (byte) (data[i] & 0xff);
                out[45 + i * 2] = (byte) ((data[i] >> 8) & 0xff);
            }
            FileOutputStream stream = new FileOutputStream(file);
            try {
                stream.write(out);
            } finally {
                stream.close();
            }
        }

        private void putAscii(byte[] target, int offset, String value) {
            for (int i = 0; i < value.length(); i++) {
                target[offset + i] = (byte) value.charAt(i);
            }
        }

        private void putInt(byte[] target, int offset, int value) {
            target[offset] = (byte) (value & 0xff);
            target[offset + 1] = (byte) ((value >> 8) & 0xff);
            target[offset + 2] = (byte) ((value >> 16) & 0xff);
            target[offset + 3] = (byte) ((value >> 24) & 0xff);
        }

        private void putShort(byte[] target, int offset, short value) {
            target[offset] = (byte) (value & 0xff);
            target[offset + 1] = (byte) ((value >> 8) & 0xff);
        }
    }
}
