package com.whack.mole.fly.xbox.seek;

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
 * WHACK MOLE - Tap the moles, never the bombs.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * WhackMoleStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "WHACK MOLE";
    private static final String GAME_TAGLINE = "Tap the moles, never the bombs";
    private static final String PREFS_NAME = "whack_mole_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int HOLES = 9;
    private static final int START_LIVES = 3;
    private static final int MOLE_HIDDEN = 0;
    private static final int MOLE_UP = 1;
    private static final int MOLE_HIT = 2;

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
        private float holeR, boardTop, boardLeft, gridStep;
        private int lives;
        private float spawnTimer, graceTimer;
        private final Mole[] moles = new Mole[HOLES];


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
                WhackMoleStyle.SKY_TOP, WhackMoleStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(WhackMoleStyle.INK_TEXT_DARK);
            gridStep = w * 0.29f;
            holeR = gridStep * 0.36f;
            boardLeft = (w - gridStep * 2f) / 2f;
            boardTop = h * 0.34f;
            for (int i = 0; i < HOLES; i++) {
                if (moles[i] == null) {
                    moles[i] = new Mole();
                }
            }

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
            lives = START_LIVES;
            spawnTimer = 0.6f;
            graceTimer = 0.45f;
            for (int i = 0; i < HOLES; i++) {
                moles[i].state = MOLE_HIDDEN;
                moles[i].rise = 0f;
                moles[i].timer = 0f;
                moles[i].bomb = false;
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
        private float popInterval() {
            float ramp = Math.max(0.45f, 1f - score * 0.004f);
            if (difficulty == 0) return 1.0f * ramp;
            if (difficulty == 2) return 0.52f * ramp;
            return 0.75f * ramp;
        }

        private float upTime() {
            if (difficulty == 0) return 1.5f;
            if (difficulty == 2) return 0.8f;
            return 1.15f;
        }

        private float bombChance() {
            if (difficulty == 0) return 0.1f;
            if (difficulty == 2) return 0.3f;
            return 0.2f;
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
            if (graceTimer > 0f) {
                graceTimer -= dt;
            }
            spawnTimer -= dt;
            if (spawnTimer <= 0f) {
                popMole();
                spawnTimer = popInterval() * (0.7f + random.nextFloat() * 0.6f);
            }
            for (int i = 0; i < HOLES; i++) {
                Mole m = moles[i];
                if (m.state == MOLE_HIDDEN) {
                    m.rise += (0f - m.rise) * 10f * dt;
                    continue;
                }
                if (m.state == MOLE_HIT) {
                    m.rise += (0f - m.rise) * 14f * dt;
                    m.timer -= dt;
                    if (m.timer <= 0f) {
                        m.state = MOLE_HIDDEN;
                    }
                    continue;
                }
                m.rise += (1f - m.rise) * 9f * dt;
                m.timer -= dt;
                if (m.timer <= 0f) {
                    m.state = MOLE_HIDDEN;
                    if (!m.bomb) {
                        streakBreak();
                    }
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            for (int i = 0; i < HOLES; i++) {
                Mole m = moles[i];
                float target = (i == (int) (clock * 1.2f) % HOLES) ? 1f : 0f;
                m.rise += (target - m.rise) * 6f * dt;
                m.bomb = false;
            }
        }

        private float holeX(int index) {
            return boardLeft + (index % 3) * gridStep;
        }

        private float holeY(int index) {
            return boardTop + (index / 3) * gridStep;
        }

        private void popMole() {
            int free = -1;
            for (int tries = 0; tries < 20; tries++) {
                int idx = random.nextInt(HOLES);
                if (moles[idx].state == MOLE_HIDDEN) {
                    free = idx;
                    break;
                }
            }
            if (free < 0) {
                return;
            }
            Mole m = moles[free];
            m.state = MOLE_UP;
            m.bomb = random.nextFloat() < bombChance();
            m.timer = upTime();
        }

        private void streakBreak() {
            shake = 1.2f * u;
        }

        private void whack(float x, float y) {
            if (graceTimer > 0f) {
                return;
            }
            for (int i = 0; i < HOLES; i++) {
                Mole m = moles[i];
                if (m.state != MOLE_UP || m.rise < 0.35f) {
                    continue;
                }
                float cx = holeX(i);
                float cy = holeY(i) - holeR * m.rise;
                float dx = x - cx;
                float dy = y - cy;
                if (dx * dx + dy * dy > holeR * holeR * 1.45f) {
                    continue;
                }
                m.state = MOLE_HIT;
                m.timer = 0.25f;
                if (m.bomb) {
                    lives--;
                    shake = 4f * u;
                    burst(cx, cy, WhackMoleStyle.DANGER_COLOR, 26);
                    sfx.play(soundOn, Sfx.HIT);
                    if (lives <= 0) {
                        endGame();
                    }
                } else {
                    score += 5;
                    popText(cx, cy - holeR, "+5");
                    burst(cx, cy, WhackMoleStyle.HERO_COLOR, 14);
                    sfx.play(soundOn, Sfx.POP);
                }
                return;
            }
        }

        // --- game specific drawing ---
        private void drawMole(Canvas canvas, int index) {
            Mole m = moles[index];
            float cx = holeX(index);
            float cy = holeY(index);
            if (m.rise > 0.02f) {
                canvas.save();
                canvas.clipRect(cx - holeR * 1.2f, cy - holeR * 2.2f, cx + holeR * 1.2f, cy);
                float my = cy - holeR * 0.95f * m.rise;
                // pulse-idle breathing (scale 1.0f +/- 0.04f, phase = index * 0.6f)
                float breathe = 1.0f + 0.04f * (float) Math.sin(clock * 4f + index * 0.6f);
                canvas.scale(breathe, breathe, cx, my);

                if (m.bomb) {
                    // Orbital space mine with radial antenna spikes
                    fill.setColor(WhackMoleStyle.mix(
                        WhackMoleStyle.INK_TEXT_DARK, WhackMoleStyle.DANGER_COLOR, 0.34f));
                    canvas.drawCircle(cx, my, holeR * 0.78f, fill);
                    ink.setStrokeWidth(1.8f * u);
                    canvas.drawCircle(cx, my, holeR * 0.78f, ink);
                    // Radial spikes
                    for (int a = 0; a < 4; a++) {
                        double angle = a * Math.PI / 2d + Math.PI / 4d;
                        float sx1 = cx + (float) Math.cos(angle) * holeR * 0.78f;
                        float sy1 = my + (float) Math.sin(angle) * holeR * 0.78f;
                        float sx2 = cx + (float) Math.cos(angle) * holeR * 1.15f;
                        float sy2 = my + (float) Math.sin(angle) * holeR * 1.15f;
                        canvas.drawLine(sx1, sy1, sx2, sy2, ink);
                    }
                    fill.setColor(WhackMoleStyle.BONUS_COLOR);
                    canvas.drawCircle(cx, my, holeR * 0.22f * (1f + 0.25f * (float) Math.sin(clock * 20f)), fill);
                } else {
                    fill.setColor(WhackMoleStyle.HERO_COLOR);
                    canvas.drawCircle(cx, my, holeR * 0.8f, fill);
                    // Cosmic saucer visor
                    fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.TEXT_LIGHT, 160));
                    tmpRect.set(cx - holeR * 0.55f, my - holeR * 0.35f, cx + holeR * 0.55f, my + holeR * 0.05f);
                    canvas.drawRoundRect(tmpRect, holeR * 0.2f, holeR * 0.2f, fill);
                    ink.setStrokeWidth(inkFor(holeR * 1.6f));
                    canvas.drawCircle(cx, my, holeR * 0.8f, ink);
                    // Antenna beacon
                    ink.setStrokeWidth(1.4f * u);
                    canvas.drawLine(cx, my - holeR * 0.8f, cx, my - holeR * 1.25f, ink);
                    fill.setColor(WhackMoleStyle.BONUS_COLOR);
                    canvas.drawCircle(cx, my - holeR * 1.25f, 2.2f * u, fill);
                    drawEyes(canvas, cx, my - holeR * 0.15f, holeR * 0.16f, 0f, 0f,
                        m.state == MOLE_HIT);
                }
                canvas.restore();
            }
            // Lunar crater airlock with perimeter telemetry ring
            fill.setColor(WhackMoleStyle.PROP_COLOR);
            tmpRect.set(cx - holeR, cy - holeR * 0.42f, cx + holeR, cy + holeR * 0.42f);
            canvas.drawOval(tmpRect, fill);
            ink.setStrokeWidth(inkFor(holeR * 2f));
            canvas.drawOval(tmpRect, ink);
            // Telemetry tick ring
            fill.setColor(WhackMoleStyle.darken(WhackMoleStyle.PROP_COLOR, 0.45f));
            tmpRect.set(cx - holeR * 0.86f, cy - holeR * 0.3f, cx + holeR * 0.86f, cy + holeR * 0.22f);
            canvas.drawOval(tmpRect, fill);
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.BONUS_COLOR, 140));
            canvas.drawCircle(cx - holeR * 0.6f, cy, 1.2f * u, fill);
            canvas.drawCircle(cx + holeR * 0.6f, cy, 1.2f * u, fill);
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
            // Ringed gas giant in SCENE_FAR with planetary equatorial ring
            float px = w * 0.76f;
            float py = h * 0.16f;
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.SCENE_FAR, 140));
            canvas.drawCircle(px, py, 14f * u, fill);
            tmpRect.set(px - 22f * u, py - 4f * u, px + 22f * u, py + 4f * u);
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.BONUS_COLOR, 90));
            canvas.drawOval(tmpRect, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawOval(tmpRect, ink);

            // Constellation star field with telemetry lines
            float[][] stars = {{w * 0.14f, h * 0.12f}, {w * 0.32f, h * 0.08f}, {w * 0.46f, h * 0.15f}, {w * 0.24f, h * 0.22f}};
            ink.setStrokeWidth(0.8f * u);
            for (int i = 0; i < stars.length - 1; i++) {
                canvas.drawLine(stars[i][0], stars[i][1], stars[i+1][0], stars[i+1][1], ink);
            }
            fill.setColor(WhackMoleStyle.TEXT_LIGHT);
            for (float[] s : stars) {
                canvas.drawCircle(s[0], s[1], 1.6f * u, fill);
            }

            fill.setColor(WhackMoleStyle.SCENE_NEAR);
            tmpRect.set(-6f * u, h * 0.24f, w + 6f * u, h + 10f * u);
            canvas.drawRoundRect(tmpRect, 10f * u, 10f * u, fill);
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.SCENE_FAR, 70));
            for (int i = 0; i < 10; i++) {
                float gx = (i * 23f % 100f) * u;
                canvas.drawCircle(gx, h * (0.28f + (i % 4) * 0.17f), 2.4f * u, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            for (int i = 0; i < HOLES; i++) {
                drawMole(canvas, i);
            }
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                fill.setColor(i < lives ? WhackMoleStyle.DANGER_COLOR
                    : WhackMoleStyle.withAlpha(WhackMoleStyle.INK_TEXT_DARK, 90));
                drawHeart(canvas, 7f * u + i * 9f * u, 24f * u, 3.4f * u);
            }
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(WhackMoleStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19f * u);
            // Telemetry bridge badge styling
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.INK_TEXT_DARK, 90));
            canvas.drawRoundRect(tmpRect, 4f * u, 4f * u, fill);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawRoundRect(tmpRect, 4f * u, 4f * u, ink);
            // Lateral tick flanges
            canvas.drawLine(tmpRect.left - 2f * u, 11.25f * u, tmpRect.left, 11.25f * u, ink);
            canvas.drawLine(tmpRect.right, 11.25f * u, tmpRect.right + 2f * u, 11.25f * u, ink);
            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, WhackMoleStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    WhackMoleStyle.BUTTON_COLOR);
                text.setTypeface(WhackMoleStyle.BODY);
                text.setColor(WhackMoleStyle.TEXT_DARK);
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
                    WhackMoleStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? WhackMoleStyle.BONUS_COLOR : WhackMoleStyle.DANGER_COLOR);
                text.setTypeface(WhackMoleStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(WhackMoleStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, WhackMoleStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(WhackMoleStyle.DISPLAY);
            text.setColor(WhackMoleStyle.TEXT_DARK);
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
                fill.setColor(WhackMoleStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.22f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.26f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(WhackMoleStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(WhackMoleStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.15f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            ink.setStrokeWidth(width * 0.14f);
            tmpPath.reset();
            float curve = width * 0.4f * (mood >= 0f ? 1f : -1f);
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
                ink.setStrokeWidth(r * 0.26f);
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
            ink.setStrokeWidth(r * 0.35f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            tmpRect.set(left, top + 1.2f * u, right, bottom + 1.2f * u);
            fill.setColor(WhackMoleStyle.darken(color, 0.3f));
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            tmpRect.set(left, top, right, bottom);
            fill.setColor(color);
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            fill.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.TEXT_LIGHT, 70));
            tmpRect.set(left + radius * 0.5f, top + radius * 0.4f, right - radius * 0.5f,
                top + (bottom - top) * 0.38f);
            canvas.drawRoundRect(tmpRect, radius * 0.6f, radius * 0.6f, fill);
            tmpRect.set(left, top, right, bottom);
            ink.setStrokeWidth(inkFor(Math.min(right - left, bottom - top)));
            canvas.drawRoundRect(tmpRect, radius, radius, ink);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.14f;
            if (width < 0.8f * u) width = 0.8f * u;
            if (width > 2.2f * u) width = 2.2f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            // Shadow
            fill.setColor(WhackMoleStyle.darken(WhackMoleStyle.PANEL_BG, 0.28f));
            tmpRect.offset(0f, 2f * u);
            canvas.drawRoundRect(tmpRect, 5f * u, 5f * u, fill);
            tmpRect.offset(0f, -2f * u);
            fill.setColor(WhackMoleStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 5f * u, 5f * u, fill);
            ink.setStrokeWidth(2.0f * u);
            canvas.drawRoundRect(tmpRect, 5f * u, 5f * u, ink);

            // Telemetry corner lines
            ink.setStrokeWidth(1.0f * u);
            canvas.drawLine(tmpRect.left + 4f * u, tmpRect.top + 2f * u, tmpRect.right - 4f * u, tmpRect.top + 2f * u, ink);
            canvas.drawLine(tmpRect.left + 4f * u, tmpRect.bottom - 2f * u, tmpRect.right - 4f * u, tmpRect.bottom - 2f * u, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            tmpRect.set(b.x, b.y + 2f * u, b.x + b.width, b.y + b.height + 2f * u);
            fill.setColor(WhackMoleStyle.darken(
                b.primary ? WhackMoleStyle.BUTTON_COLOR : WhackMoleStyle.PANEL_BG, 0.35f));
            canvas.drawRoundRect(tmpRect, b.height * 0.38f, b.height * 0.38f, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? WhackMoleStyle.BUTTON_COLOR : WhackMoleStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, b.height * 0.38f, b.height * 0.38f, fill);
            ink.setStrokeWidth(1.8f * u);
            canvas.drawRoundRect(tmpRect, b.height * 0.38f, b.height * 0.38f, ink);

            int contentColor = b.primary ? WhackMoleStyle.TEXT_LIGHT : WhackMoleStyle.TEXT_DARK;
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
            text.setTypeface(WhackMoleStyle.DISPLAY);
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
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? WhackMoleStyle.BUTTON_COLOR
                : WhackMoleStyle.darken(WhackMoleStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, b.height * 0.38f, b.height * 0.38f, fill);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawRoundRect(tmpRect, b.height * 0.38f, b.height * 0.38f, ink);
            text.setTypeface(WhackMoleStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? WhackMoleStyle.TEXT_LIGHT : WhackMoleStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(WhackMoleStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(WhackMoleStyle.withAlpha(WhackMoleStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        whack(x, y);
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
                float sz = p.size * (0.6f + t * 0.6f);
                // Stellar plasma diamond sparkles
                fill.setColor(WhackMoleStyle.withAlpha(p.color, (int) (230f * t)));
                tmpPath.reset();
                tmpPath.moveTo(p.x, p.y - sz * 1.3f);
                tmpPath.lineTo(p.x + sz, p.y);
                tmpPath.lineTo(p.x, p.y + sz * 1.3f);
                tmpPath.lineTo(p.x - sz, p.y);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
                ink.setStrokeWidth(0.7f * u);
                canvas.drawPath(tmpPath, ink);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    WhackMoleStyle.withAlpha(WhackMoleStyle.BONUS_COLOR, (int) (255 * t.life)));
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

    private static class Mole {
        int state;
        float rise, timer;
        boolean bomb;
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
