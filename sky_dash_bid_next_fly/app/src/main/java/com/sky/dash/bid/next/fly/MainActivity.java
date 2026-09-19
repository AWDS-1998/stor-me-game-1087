package com.sky.dash.bid.next.fly;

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
 * SKY DASH - one tap flyer.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * SkyDashStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "SKY DASH";
    private static final String GAME_TAGLINE = "Tap to flap, mind the gates";
    private static final String PREFS_NAME = "sky_dash_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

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

        // --- hero ---
        private float heroX, heroY, heroVY, heroR;
        private float tilt;
        private float wingPhase;
        private float faceMood;

        // --- world ---
        private final List<Gate> gates = new ArrayList<Gate>();
        private final List<Coin> coins = new ArrayList<Coin>();
        private final List<Particle> particles = new ArrayList<Particle>();
        private final List<Cloud> clouds = new ArrayList<Cloud>();
        private float groundScroll;
        private float hillScroll;
        private float spawnTimer;
        private float shake;
        private float groundY;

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
            heroR = 7.0f * u;
            groundY = h - 14f * u;
            skyPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                SkyDashStyle.SKY_TOP, SkyDashStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(SkyDashStyle.INK_TEXT_DARK);
            layoutUi();
            buildClouds();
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

        private void buildClouds() {
            clouds.clear();
            for (int i = 0; i < 6; i++) {
                Cloud c = new Cloud();
                c.x = random.nextFloat() * w;
                c.y = h * (0.08f + random.nextFloat() * 0.42f);
                c.scale = 0.6f + random.nextFloat() * 0.9f;
                c.speed = (5f + random.nextFloat() * 8f) * u;
                clouds.add(c);
            }
        }

        // ============================================================
        // 5. SESSION CONTROL
        // ============================================================

        private void resetWorld() {
            gates.clear();
            coins.clear();
            particles.clear();
            score = 0;
            newRecord = false;
            shake = 0f;
            tilt = 0f;
            faceMood = 0f;
            heroX = w * 0.30f;
            heroY = h * 0.45f;
            heroVY = 0f;
            spawnTimer = 0f;
        }

        private void startGame() {
            resetWorld();
            state = STATE_PLAY;
            flap();
        }

        private void endGame() {
            state = STATE_OVER;
            shake = 3.4f * u;
            faceMood = -1f;
            burst(heroX, heroY, SkyDashStyle.HERO_COLOR, 20);
            if (score > best) {
                best = score;
                newRecord = true;
                saveBest();
            }
            sfx.play(soundOn, Sfx.FAIL);
        }

        private void flap() {
            heroVY = -flapSpeed();
            wingPhase = 0f;
            faceMood = 0.6f;
            burst(heroX - heroR, heroY + heroR * 0.6f, SkyDashStyle.TEXT_LIGHT, 4);
            sfx.play(soundOn, Sfx.JUMP, 1.15f);
        }

        // --- difficulty curve -------------------------------------------------
        private float gravity() {
            float base = 250f * u;
            if (difficulty == 0) return base * 0.85f;
            if (difficulty == 2) return base * 1.2f;
            return base;
        }

        private float flapSpeed() {
            return difficulty == 2 ? 108f * u : 100f * u;
        }

        private float scrollSpeed() {
            float base = 42f * u;
            float ramp = 1f + Math.min(score, 40) * 0.012f;
            if (difficulty == 0) return base * 0.85f * ramp;
            if (difficulty == 2) return base * 1.25f * ramp;
            return base * ramp;
        }

        private float gateGap() {
            if (difficulty == 0) return 34f * u;
            if (difficulty == 2) return 25f * u;
            return 29f * u;
        }

        private float gateInterval() {
            if (difficulty == 0) return 1.55f;
            if (difficulty == 2) return 1.05f;
            return 1.3f;
        }

        // ============================================================
        // 6. UPDATE (game specific)
        // ============================================================

        private void update(float dt) {
            if (w <= 0f) {
                // the first Choreographer frame can fire before onSizeChanged()
                return;
            }
            for (int i = 0; i < clouds.size(); i++) {
                Cloud c = clouds.get(i);
                c.x -= c.speed * dt;
                if (c.x + 20f * u < 0f) {
                    c.x = w + 20f * u;
                    c.y = h * (0.08f + random.nextFloat() * 0.42f);
                }
            }
            updateParticles(dt);
            if (shake > 0f) {
                shake -= shake * 6f * dt;
                if (shake < 0.2f) shake = 0f;
            }
            wingPhase += dt * 12f;

            if (state == STATE_MENU) {
                updateAttract(dt);
                return;
            }
            if (state == STATE_OVER) {
                heroVY += gravity() * dt;
                heroY += heroVY * dt;
                tilt += (1.4f - tilt) * 6f * dt;
                if (heroY > groundY - heroR) {
                    heroY = groundY - heroR;
                    heroVY = 0f;
                }
                return;
            }
            if (state != STATE_PLAY) {
                return;
            }

            float speed = scrollSpeed();
            groundScroll = (groundScroll + speed * dt) % (10f * u);
            hillScroll = (hillScroll + speed * 0.25f * dt) % (40f * u);

            heroVY += gravity() * dt;
            heroY += heroVY * dt;
            float targetTilt = heroVY / (90f * u);
            if (targetTilt > 1.1f) targetTilt = 1.1f;
            if (targetTilt < -0.7f) targetTilt = -0.7f;
            tilt += (targetTilt - tilt) * 8f * dt;
            faceMood += (0f - faceMood) * 3f * dt;

            spawnTimer -= dt;
            if (spawnTimer <= 0f) {
                spawnGate();
                spawnTimer = gateInterval();
            }

            for (int i = gates.size() - 1; i >= 0; i--) {
                Gate g = gates.get(i);
                g.x -= speed * dt;
                if (!g.passed && g.x + g.width / 2f < heroX) {
                    g.passed = true;
                    score++;
                    faceMood = 0.8f;
                    sfx.play(soundOn, Sfx.CLICK, 1.3f);
                }
                if (g.x + g.width < -2f * u) {
                    gates.remove(i);
                    continue;
                }
                if (hitsGate(g)) {
                    endGame();
                    return;
                }
            }

            for (int i = coins.size() - 1; i >= 0; i--) {
                Coin c = coins.get(i);
                c.x -= speed * dt;
                c.spin += dt * 4f;
                float dx = c.x - heroX;
                float dy = c.y - heroY;
                if (dx * dx + dy * dy < (heroR + 4f * u) * (heroR + 4f * u)) {
                    coins.remove(i);
                    score += 2;
                    faceMood = 1f;
                    burst(c.x, c.y, SkyDashStyle.BONUS_COLOR, 10);
                    sfx.play(soundOn, Sfx.COIN);
                } else if (c.x < -4f * u) {
                    coins.remove(i);
                }
            }

            if (heroY + heroR > groundY || heroY - heroR < 0f) {
                heroY = Math.min(heroY, groundY - heroR);
                endGame();
            }
        }

        private boolean hitsGate(Gate g) {
            float left = g.x - g.width / 2f;
            float right = g.x + g.width / 2f;
            if (heroX + heroR * 0.82f < left || heroX - heroR * 0.82f > right) {
                return false;
            }
            float top = g.gapCenter - g.gapSize / 2f;
            float bottom = g.gapCenter + g.gapSize / 2f;
            return heroY - heroR * 0.82f < top || heroY + heroR * 0.82f > bottom;
        }

        private void spawnGate() {
            Gate g = new Gate();
            g.width = 15f * u;
            g.x = w + g.width;
            g.gapSize = gateGap();
            float margin = 14f * u;
            g.gapCenter = margin + g.gapSize / 2f
                + random.nextFloat() * (groundY - margin * 2f - g.gapSize);
            gates.add(g);

            if (random.nextFloat() < 0.45f) {
                Coin c = new Coin();
                c.x = g.x + 24f * u;
                c.y = g.gapCenter;
                coins.add(c);
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            heroY = h * 0.80f + (float) Math.sin(clock * 2.2f) * 5f * u;
            tilt = (float) Math.sin(clock * 2.2f) * 0.18f;
            groundScroll = (groundScroll + 18f * u * dt) % (10f * u);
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
            canvas.restore();
            drawHud(canvas);
            drawOverlay(canvas);
        }

        private void drawSky(Canvas canvas) {
            canvas.drawRect(0f, 0f, w, h, skyPaint);
        }

        private void drawScenery(Canvas canvas) {
            // Floating confetti shapes (sticker-pop)
            for (int i = 0; i < 18; i++) {
                float seed = i * 47.19f;
                float cx = ((seed * 23.7f - groundScroll * 0.45f) % (w + 16f * u) + (w + 16f * u)) % (w + 16f * u) - 8f * u;
                float cy = ((seed * 51.3f) % (groundY * 0.85f));
                float sz = (2.2f + (i % 4) * 0.9f) * u;
                int col = (i % 3 == 0) ? SkyDashStyle.BONUS_COLOR : ((i % 3 == 1) ? SkyDashStyle.HERO_COLOR : SkyDashStyle.PROP_ALT);

                // Outer white sticker rim
                fill.setColor(SkyDashStyle.TEXT_LIGHT);
                if (i % 2 == 0) {
                    canvas.drawCircle(cx, cy, sz + 1.2f * u, fill);
                    fill.setColor(col);
                    canvas.drawCircle(cx, cy, sz, fill);
                } else {
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - (sz + 1.2f * u));
                    tmpPath.lineTo(cx + (sz + 1.2f * u), cy);
                    tmpPath.lineTo(cx, cy + (sz + 1.2f * u));
                    tmpPath.lineTo(cx - (sz + 1.2f * u), cy);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    fill.setColor(col);
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - sz);
                    tmpPath.lineTo(cx + sz, cy);
                    tmpPath.lineTo(cx, cy + sz);
                    tmpPath.lineTo(cx - sz, cy);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                }
            }
        }

        private void drawWorld(Canvas canvas) {
            for (int i = 0; i < gates.size(); i++) {
                drawGate(canvas, gates.get(i));
            }
            for (int i = 0; i < coins.size(); i++) {
                Coin c = coins.get(i);
                float squeeze = Math.abs((float) Math.cos(c.spin));
                float cr = 4.4f * u;
                canvas.save();
                canvas.translate(c.x, c.y);
                canvas.scale(0.25f + squeeze * 0.75f, 1f);
                // White outer sticker contour
                fill.setColor(SkyDashStyle.TEXT_LIGHT);
                canvas.drawCircle(0f, 0f, cr + 1.4f * u, fill);
                fill.setColor(SkyDashStyle.BONUS_COLOR);
                canvas.drawCircle(0f, 0f, cr, fill);
                ink.setStrokeWidth(inkFor(cr * 2f));
                canvas.drawCircle(0f, 0f, cr, ink);
                canvas.restore();
            }
            drawGround(canvas);
            drawHero(canvas);
        }

        private void drawGate(Canvas canvas, Gate g) {
            float left = g.x - g.width / 2f;
            float right = g.x + g.width / 2f;
            float top = g.gapCenter - g.gapSize / 2f;
            float bottom = g.gapCenter + g.gapSize / 2f;
            float capH = 6f * u;
            float stickerBorder = 1.6f * u;

            // upper pillar white sticker backing
            tmpRect.set(left - stickerBorder, -4f * u, right + stickerBorder, top - capH + stickerBorder);
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, 3.5f * u, 3.5f * u, fill);
            tmpRect.set(left - 2.2f * u - stickerBorder, top - capH - stickerBorder, right + 2.2f * u + stickerBorder, top + stickerBorder);
            canvas.drawRoundRect(tmpRect, 3.5f * u, 3.5f * u, fill);

            // upper pillar fill + ink
            tmpRect.set(left, -4f * u, right, top - capH);
            fill.setColor(SkyDashStyle.PROP_COLOR);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);
            ink.setStrokeWidth(inkFor(right - left));
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, ink);
            tmpRect.set(left - 2.2f * u, top - capH, right + 2.2f * u, top);
            fill.setColor(SkyDashStyle.PROP_ALT);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, ink);

            // lower pillar white sticker backing
            tmpRect.set(left - stickerBorder, bottom + capH - stickerBorder, right + stickerBorder, groundY);
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, 3.5f * u, 3.5f * u, fill);
            tmpRect.set(left - 2.2f * u - stickerBorder, bottom - stickerBorder, right + 2.2f * u + stickerBorder, bottom + capH + stickerBorder);
            canvas.drawRoundRect(tmpRect, 3.5f * u, 3.5f * u, fill);

            // lower pillar fill + ink
            tmpRect.set(left, bottom + capH, right, groundY);
            fill.setColor(SkyDashStyle.PROP_COLOR);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, ink);
            tmpRect.set(left - 2.2f * u, bottom, right + 2.2f * u, bottom + capH);
            fill.setColor(SkyDashStyle.PROP_ALT);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, ink);
        }

        private void drawGround(Canvas canvas) {
            fill.setColor(SkyDashStyle.SCENE_NEAR);
            canvas.drawRect(0f, groundY, w, h, fill);
            // White die-cut top edge
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRect(0f, groundY, w, groundY + 1.8f * u, fill);
            ink.setStrokeWidth(inkFor(10f * u));
            canvas.drawLine(0f, groundY + 1.8f * u, w, groundY + 1.8f * u, ink);
            fill.setColor(SkyDashStyle.darken(SkyDashStyle.SCENE_NEAR, 0.18f));
            for (int i = -1; i < 12; i++) {
                float x = i * 10f * u - groundScroll;
                tmpRect.set(x, groundY + 5f * u, x + 5f * u, groundY + 8f * u);
                canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);
            }
        }

        private void drawHero(Canvas canvas) {
            drawShadowEllipse(canvas, heroX, groundY - 1.5f * u, heroR * 0.95f, heroR * 0.28f);
            canvas.save();
            canvas.translate(heroX, heroY);
            canvas.rotate(tilt * 28f);

            float sb = 2.2f * u; // white sticker halo
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawCircle(0f, 0f, heroR + sb, fill);

            // tail
            fill.setColor(SkyDashStyle.HERO_SHADE);
            tmpPath.reset();
            tmpPath.moveTo(-heroR * 0.7f, -heroR * 0.2f);
            tmpPath.lineTo(-heroR * 1.5f, -heroR * 0.6f);
            tmpPath.lineTo(-heroR * 1.45f, heroR * 0.45f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(inkFor(heroR * 2f));
            canvas.drawPath(tmpPath, ink);

            // body
            fill.setColor(SkyDashStyle.HERO_COLOR);
            canvas.drawCircle(0f, 0f, heroR, fill);
            fill.setColor(SkyDashStyle.withAlpha(SkyDashStyle.TEXT_LIGHT, 120));
            canvas.drawCircle(-heroR * 0.3f, -heroR * 0.4f, heroR * 0.28f, fill);

            // sticker cheek blush
            fill.setColor(SkyDashStyle.withAlpha(SkyDashStyle.DANGER_COLOR, 160));
            canvas.drawCircle(heroR * 0.15f, heroR * 0.12f, heroR * 0.18f, fill);

            ink.setStrokeWidth(inkFor(heroR * 2f));
            canvas.drawCircle(0f, 0f, heroR, ink);

            // wing
            float flap = (float) Math.sin(wingPhase) * heroR * 0.42f;
            fill.setColor(SkyDashStyle.HERO_SHADE);
            tmpRect.set(-heroR * 0.55f, heroR * 0.05f + flap, heroR * 0.2f, heroR * 0.62f + flap);
            canvas.drawRoundRect(tmpRect, heroR * 0.4f, heroR * 0.4f, fill);
            ink.setStrokeWidth(inkFor(heroR));
            canvas.drawRoundRect(tmpRect, heroR * 0.4f, heroR * 0.4f, ink);

            // beak
            fill.setColor(SkyDashStyle.BONUS_COLOR);
            tmpPath.reset();
            tmpPath.moveTo(heroR * 0.72f, -heroR * 0.08f);
            tmpPath.lineTo(heroR * 1.5f, heroR * 0.12f);
            tmpPath.lineTo(heroR * 0.72f, heroR * 0.38f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(inkFor(heroR));
            canvas.drawPath(tmpPath, ink);

            drawEyes(canvas, heroR * 0.28f, -heroR * 0.32f, heroR * 0.26f,
                heroR * 0.06f, 0f, state == STATE_OVER);
            canvas.restore();
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            float bannerH = 18f * u;
            // Full width top banner bar (wide-hud)
            fill.setColor(SkyDashStyle.withAlpha(SkyDashStyle.PANEL_BG, 230));
            canvas.drawRect(0f, 0f, w, bannerH, fill);
            // Lower border rim
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRect(0f, bannerH - 1.5f * u, w, bannerH, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawLine(0f, bannerH, w, bannerH, ink);

            // Vertical divider ticks flanking center
            canvas.drawLine(w * 0.36f, 3.5f * u, w * 0.36f, bannerH - 4.5f * u, ink);
            canvas.drawLine(w * 0.64f, 3.5f * u, w * 0.64f, bannerH - 4.5f * u, ink);

            drawScorePill(canvas, String.valueOf(score));
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(SkyDashStyle.SCORE);
            text.setTextSize(10.5f * u);
            text.setTextAlign(Paint.Align.CENTER);
            drawOutlinedText(canvas, value, w / 2f, 13.5f * u, 10.5f * u, SkyDashStyle.BUTTON_COLOR);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(SkyDashStyle.withAlpha(SkyDashStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    SkyDashStyle.BUTTON_COLOR);
                text.setTypeface(SkyDashStyle.BODY);
                text.setColor(SkyDashStyle.TEXT_DARK);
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
                    SkyDashStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? SkyDashStyle.BONUS_COLOR : SkyDashStyle.DANGER_COLOR);
                text.setTypeface(SkyDashStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(SkyDashStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, SkyDashStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(SkyDashStyle.DISPLAY);
            text.setColor(SkyDashStyle.TEXT_DARK);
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
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawCircle(cx, cy, r, fill);
            ink.setStrokeWidth(inkFor(r * 2f));
            canvas.drawCircle(cx, cy, r, ink);
            if (dizzy) {
                ink.setStrokeWidth(inkFor(r * 2.4f));
                canvas.drawLine(cx - r * 0.5f, cy - r * 0.5f, cx + r * 0.5f, cy + r * 0.5f, ink);
                canvas.drawLine(cx - r * 0.5f, cy + r * 0.5f, cx + r * 0.5f, cy - r * 0.5f, ink);
            } else {
                fill.setColor(SkyDashStyle.INK_TEXT_DARK);
                canvas.drawCircle(cx + lookX, cy + lookY, r * 0.52f, fill);
                fill.setColor(SkyDashStyle.TEXT_LIGHT);
                canvas.drawCircle(cx + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.18f, fill);
            }
        }

        private void drawCloud(Canvas canvas, float cx, float cy, float r) {
            canvas.drawCircle(cx, cy, r, fill);
            canvas.drawCircle(cx - r * 0.85f, cy + r * 0.25f, r * 0.65f, fill);
            canvas.drawCircle(cx + r * 0.9f, cy + r * 0.2f, r * 0.7f, fill);
            tmpRect.set(cx - r * 1.1f, cy, cx + r * 1.2f, cy + r * 0.9f);
            canvas.drawRoundRect(tmpRect, r * 0.45f, r * 0.45f, fill);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.11f;
            if (width < 0.8f * u) width = 0.8f * u;
            if (width > 2.2f * u) width = 2.2f * u;
            return width;
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(SkyDashStyle.withAlpha(SkyDashStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float sb = 1.8f * u;
            // White die-cut outer sticker rim
            tmpRect.set(margin - sb, top - sb, w - margin + sb, top + height + sb + 2.5f * u);
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, 10f * u, 10f * u, fill);

            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(SkyDashStyle.darken(SkyDashStyle.PANEL_BG, 0.22f));
            tmpRect.offset(0f, 2.2f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            tmpRect.offset(0f, -2.2f * u);
            fill.setColor(SkyDashStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            ink.setStrokeWidth(inkFor(height));
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.4f * u : 0f;
            float pillRadius = b.height * 0.5f;
            float sb = 1.5f * u;

            // White sticker border
            tmpRect.set(b.x - sb, b.y + press - sb, b.x + b.width + sb, b.y + b.height + press + sb + 2f * u);
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, pillRadius + sb, pillRadius + sb, fill);

            tmpRect.set(b.x, b.y + 2f * u, b.x + b.width, b.y + b.height + 2f * u);
            fill.setColor(SkyDashStyle.darken(
                b.primary ? SkyDashStyle.BUTTON_COLOR : SkyDashStyle.PANEL_BG, 0.3f));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? SkyDashStyle.BUTTON_COLOR : SkyDashStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);

            int contentColor = b.primary ? SkyDashStyle.TEXT_LIGHT : SkyDashStyle.TEXT_DARK;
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
            text.setTypeface(SkyDashStyle.DISPLAY);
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
            float pillRadius = b.height * 0.5f;
            float sb = 1.2f * u;
            tmpRect.set(b.x - sb, b.y - sb, b.x + b.width + sb, b.y + b.height + sb);
            fill.setColor(SkyDashStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, pillRadius + sb, pillRadius + sb, fill);

            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? SkyDashStyle.BUTTON_COLOR
                : SkyDashStyle.darken(SkyDashStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);
            text.setTypeface(SkyDashStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? SkyDashStyle.TEXT_LIGHT : SkyDashStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(SkyDashStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(SkyDashStyle.withAlpha(SkyDashStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        flap();
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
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

        private void drawParticles(Canvas canvas) {
            for (int i = 0; i < particles.size(); i++) {
                Particle p = particles.get(i);
                float t = p.life / p.maxLife;
                fill.setColor(SkyDashStyle.withAlpha(p.color, (int) (255f * t)));
                float pr = p.size * (0.6f + t * 0.4f);
                tmpPath.reset();
                tmpPath.moveTo(p.x, p.y - pr);
                tmpPath.lineTo(p.x + pr, p.y);
                tmpPath.lineTo(p.x, p.y + pr);
                tmpPath.lineTo(p.x - pr, p.y);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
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

    private static class Gate {
        float x, width, gapCenter, gapSize;
        boolean passed;
    }

    private static class Coin {
        float x, y, spin;
    }

    private static class Cloud {
        float x, y, scale, speed;
    }

    private static class Particle {
        float x, y, vx, vy, life, maxLife, size;
        int color;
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
