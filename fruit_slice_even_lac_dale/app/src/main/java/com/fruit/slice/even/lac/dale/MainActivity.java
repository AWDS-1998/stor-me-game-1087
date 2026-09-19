package com.fruit.slice.even.lac.dale;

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
 * FRUIT SLICE - swipe the flying snacks, never the bombs.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * FruitSliceStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "FRUIT SLICE";
    private static final String GAME_TAGLINE = "Swipe fast, dodge the bombs";
    private static final String PREFS_NAME = "fruit_slice_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};
    private static final int START_LIVES = 3;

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
        private int lives;

        // --- world ---
        private final List<Fruit> fruits = new ArrayList<Fruit>();
        private final List<Half> halves = new ArrayList<Half>();
        private final List<Particle> particles = new ArrayList<Particle>();
        private final List<Trail> trail = new ArrayList<Trail>();
        private final List<FloatingText> floaters = new ArrayList<FloatingText>();
        private float spawnTimer;
        private float shake;
        private float comboTimer;
        private int comboCount;

        // --- input ---
        private boolean slicing;
        private float lastTouchX, lastTouchY;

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
                FruitSliceStyle.SKY_TOP, FruitSliceStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(FruitSliceStyle.INK_TEXT_DARK);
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
            fruits.clear();
            halves.clear();
            particles.clear();
            trail.clear();
            floaters.clear();
            score = 0;
            lives = START_LIVES;
            newRecord = false;
            shake = 0f;
            comboTimer = 0f;
            comboCount = 0;
            spawnTimer = 0.6f;
            slicing = false;
        }

        private void startGame() {
            resetWorld();
            state = STATE_PLAY;
            sfx.play(soundOn, Sfx.POWER);
        }

        private void endGame() {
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
        private float gravity() {
            return 105f * u;
        }

        private float spawnInterval() {
            float ramp = 1f - Math.min(score, 120) * 0.0035f;
            if (difficulty == 0) return 1.25f * ramp;
            if (difficulty == 2) return 0.68f * ramp;
            return 0.95f * ramp;
        }

        private int burstSize() {
            if (difficulty == 0) return 1 + random.nextInt(2);
            if (difficulty == 2) return 2 + random.nextInt(3);
            return 1 + random.nextInt(3);
        }

        private float bombChance() {
            if (difficulty == 0) return 0.08f;
            if (difficulty == 2) return 0.22f;
            return 0.14f;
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
            updateTrail(dt);
            updateFloaters(dt);
            if (shake > 0f) {
                shake -= shake * 6f * dt;
                if (shake < 0.2f) shake = 0f;
            }
            for (int i = halves.size() - 1; i >= 0; i--) {
                Half half = halves.get(i);
                half.vy += gravity() * dt;
                half.x += half.vx * dt;
                half.y += half.vy * dt;
                half.spin += half.spinSpeed * dt;
                half.life -= dt;
                if (half.life <= 0f || half.y > h + 20f * u) {
                    halves.remove(i);
                }
            }

            if (state == STATE_MENU) {
                updateAttract(dt);
                return;
            }
            if (state != STATE_PLAY) {
                return;
            }

            if (comboTimer > 0f) {
                comboTimer -= dt;
                if (comboTimer <= 0f) {
                    flushCombo();
                }
            }

            spawnTimer -= dt;
            if (spawnTimer <= 0f) {
                int count = burstSize();
                for (int i = 0; i < count; i++) {
                    spawnFruit();
                }
                spawnTimer = spawnInterval();
            }

            for (int i = fruits.size() - 1; i >= 0; i--) {
                Fruit f = fruits.get(i);
                f.vy += gravity() * dt;
                f.x += f.vx * dt;
                f.y += f.vy * dt;
                f.spin += f.spinSpeed * dt;
                if (f.y - f.radius > h + 6f * u) {
                    fruits.remove(i);
                    if (!f.bomb) {
                        loseLife();
                        if (state == STATE_OVER) {
                            return;
                        }
                    }
                }
            }
        }

        private void spawnFruit() {
            Fruit f = new Fruit();
            f.bomb = random.nextFloat() < bombChance();
            f.radius = (f.bomb ? 6.2f : 6.8f + random.nextFloat() * 1.8f) * u;
            f.kind = random.nextInt(3);
            f.x = (10f + random.nextFloat() * 80f) * u;
            f.y = h + f.radius;
            float apex = h * (0.16f + random.nextFloat() * 0.26f);
            f.vy = -(float) Math.sqrt(2f * gravity() * (f.y - apex));
            f.vx = (w / 2f - f.x) * 0.35f + (random.nextFloat() - 0.5f) * 26f * u;
            f.spinSpeed = (random.nextFloat() - 0.5f) * 5f;
            fruits.add(f);
        }

        private void sliceAt(float x1, float y1, float x2, float y2) {
            for (int i = fruits.size() - 1; i >= 0; i--) {
                Fruit f = fruits.get(i);
                if (!segmentHitsCircle(x1, y1, x2, y2, f.x, f.y, f.radius)) {
                    continue;
                }
                fruits.remove(i);
                if (f.bomb) {
                    burst(f.x, f.y, FruitSliceStyle.DANGER_COLOR, 34);
                    shake = 5f * u;
                    lives = 0;
                    endGame();
                    return;
                }
                float angle = (float) Math.atan2(y2 - y1, x2 - x1);
                spawnHalves(f, angle);
                burst(f.x, f.y, fruitColor(f.kind), 16);
                comboCount++;
                comboTimer = 0.42f;
                score += 1;
                sfx.play(soundOn, Sfx.WHOOSH);
            }
        }

        private void spawnHalves(Fruit f, float angle) {
            for (int side = -1; side <= 1; side += 2) {
                Half half = new Half();
                half.x = f.x;
                half.y = f.y;
                half.radius = f.radius;
                half.kind = f.kind;
                half.rotation = angle;
                half.side = side;
                float push = 26f * u;
                half.vx = (float) Math.cos(angle + Math.PI / 2d * side) * push + f.vx * 0.5f;
                half.vy = (float) Math.sin(angle + Math.PI / 2d * side) * push + f.vy * 0.5f;
                half.spinSpeed = (random.nextFloat() - 0.5f) * 4f;
                half.life = 1.6f;
                halves.add(half);
            }
        }

        private void flushCombo() {
            if (comboCount >= 3) {
                int bonus = comboCount * 2;
                score += bonus;
                FloatingText t = new FloatingText();
                t.x = w / 2f;
                t.y = h * 0.34f;
                t.life = 1f;
                t.label = comboCount + "x COMBO  +" + bonus;
                floaters.add(t);
                sfx.play(soundOn, Sfx.POWER);
            }
            comboCount = 0;
        }

        private void loseLife() {
            lives--;
            shake = 2.6f * u;
            sfx.play(soundOn, Sfx.HIT);
            if (lives <= 0) {
                endGame();
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            spawnTimer -= dt;
            if (spawnTimer <= 0f) {
                spawnFruit();
                spawnTimer = 0.9f;
            }
            for (int i = fruits.size() - 1; i >= 0; i--) {
                Fruit f = fruits.get(i);
                f.vy += gravity() * dt;
                f.x += f.vx * dt;
                f.y += f.vy * dt;
                f.spin += f.spinSpeed * dt;
                if (f.y - f.radius > h + 6f * u) {
                    fruits.remove(i);
                }
            }
        }

        private boolean segmentHitsCircle(float x1, float y1, float x2, float y2,
                                          float cx, float cy, float r) {
            float dx = x2 - x1;
            float dy = y2 - y1;
            float lengthSq = dx * dx + dy * dy;
            float t = lengthSq == 0f ? 0f : ((cx - x1) * dx + (cy - y1) * dy) / lengthSq;
            if (t < 0f) t = 0f;
            if (t > 1f) t = 1f;
            float px = x1 + dx * t;
            float py = y1 + dy * t;
            float distX = cx - px;
            float distY = cy - py;
            return distX * distX + distY * distY <= r * r;
        }

        private int fruitColor(int kind) {
            if (kind == 0) return FruitSliceStyle.PROP_COLOR;
            if (kind == 1) return FruitSliceStyle.PROP_ALT;
            return FruitSliceStyle.BONUS_COLOR;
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
            drawBlade(canvas);
            canvas.restore();
            drawHud(canvas);
            drawOverlay(canvas);
        }

        private void drawSky(Canvas canvas) {
            canvas.drawRect(0f, 0f, w, h, skyPaint);
        }

        private void drawScenery(Canvas canvas) {
            // Layered jungle leaves (jungle-block)
            fill.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.SCENE_FAR, 120));
            for (int i = 0; i < 6; i++) {
                float lx = w * (0.05f + i * 0.18f);
                float ly = -4f * u + (float) Math.sin(clock * 0.5f + i) * 3f * u;
                float lw = 12f * u;
                float lh = 20f * u;
                tmpPath.reset();
                tmpPath.moveTo(lx, ly);
                tmpPath.quadTo(lx + lw, ly + lh * 0.5f, lx + lw * 0.5f, ly + lh);
                tmpPath.quadTo(lx, ly + lh * 0.6f, lx - lw * 0.5f, ly + lh);
                tmpPath.quadTo(lx - lw, ly + lh * 0.5f, lx, ly);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
            }

            fill.setColor(FruitSliceStyle.SCENE_NEAR);
            tmpRect.set(-10f * u, h * 0.86f, w + 10f * u, h + 10f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            // Foliage leaf crests along ground border
            for (int i = 0; i < 7; i++) {
                float gx = w * (0.08f + i * 0.15f);
                float gy = h * 0.86f;
                tmpRect.set(gx - 4.5f * u, gy - 3.5f * u, gx + 4.5f * u, gy + 3.5f * u);
                canvas.drawOval(tmpRect, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            for (int i = 0; i < halves.size(); i++) {
                drawHalf(canvas, halves.get(i));
            }
            for (int i = 0; i < fruits.size(); i++) {
                drawFruit(canvas, fruits.get(i));
            }
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                text.setTypeface(FruitSliceStyle.DISPLAY);
                text.setTextAlign(Paint.Align.CENTER);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6.4f * u,
                    FruitSliceStyle.withAlpha(FruitSliceStyle.BONUS_COLOR, (int) (255 * t.life)));
            }
        }

        private void drawFruit(Canvas canvas, Fruit f) {
            canvas.save();
            canvas.translate(f.x, f.y);
            canvas.rotate((float) Math.toDegrees(f.spin));
            if (f.bomb) {
                fill.setColor(FruitSliceStyle.mix(
                    FruitSliceStyle.INK_TEXT_DARK, FruitSliceStyle.DANGER_COLOR, 0.34f));
                canvas.drawCircle(0f, 0f, f.radius, fill);

                // Heavy outer contour
                ink.setStrokeWidth(inkFor(f.radius * 2f) * 1.8f);
                canvas.drawCircle(0f, 0f, f.radius, ink);
                // Inner contour
                ink.setStrokeWidth(inkFor(f.radius * 2f));
                canvas.drawCircle(0f, 0f, f.radius, ink);

                ink.setStrokeWidth(1.6f * u);
                tmpPath.reset();
                tmpPath.moveTo(f.radius * 0.3f, -f.radius * 0.85f);
                tmpPath.quadTo(f.radius * 1.1f, -f.radius * 1.5f, f.radius * 0.5f, -f.radius * 1.9f);
                canvas.drawPath(tmpPath, ink);
                fill.setColor(FruitSliceStyle.BONUS_COLOR);
                canvas.drawCircle(f.radius * 0.5f, -f.radius * 2f, f.radius * 0.28f
                    * (1f + 0.2f * (float) Math.sin(clock * 22f)), fill);
                fill.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.TEXT_LIGHT, 90));
                canvas.drawCircle(-f.radius * 0.32f, -f.radius * 0.34f, f.radius * 0.22f, fill);
                canvas.restore();
                return;
            }
            fill.setColor(fruitColor(f.kind));
            canvas.drawCircle(0f, 0f, f.radius, fill);

            // Shading pulp ring
            fill.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.TEXT_LIGHT, 95));
            canvas.drawCircle(-f.radius * 0.28f, -f.radius * 0.34f, f.radius * 0.25f, fill);

            // Double contour (ink-heavy)
            ink.setStrokeWidth(inkFor(f.radius * 2f) * 1.8f);
            canvas.drawCircle(0f, 0f, f.radius, ink);
            ink.setStrokeWidth(inkFor(f.radius * 2f));
            canvas.drawCircle(0f, 0f, f.radius, ink);

            // Botanical jungle leaf stem
            fill.setColor(FruitSliceStyle.SCENE_NEAR);
            tmpRect.set(f.radius * 0.12f, -f.radius * 1.34f, f.radius * 0.95f, -f.radius * 0.82f);
            canvas.drawOval(tmpRect, fill);
            ink.setStrokeWidth(inkFor(f.radius * 0.8f));
            canvas.drawOval(tmpRect, ink);
            canvas.restore();
        }

        private void drawHalf(Canvas canvas, Half half) {
            canvas.save();
            canvas.translate(half.x, half.y);
            canvas.rotate((float) Math.toDegrees(half.rotation + half.spin));
            tmpRect.set(-half.radius, -half.radius, half.radius, half.radius);
            tmpPath.reset();
            tmpPath.addArc(tmpRect, half.side > 0 ? 0f : 180f, 180f);
            tmpPath.close();
            fill.setColor(fruitColor(half.kind));
            canvas.drawPath(tmpPath, fill);

            fill.setColor(FruitSliceStyle.lighten(fruitColor(half.kind), 0.45f));
            tmpRect.set(-half.radius * 0.72f, -half.radius * 0.72f,
                half.radius * 0.72f, half.radius * 0.72f);
            tmpPath.reset();
            tmpPath.addArc(tmpRect, half.side > 0 ? 0f : 180f, 180f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);

            // Double ink contour (ink-heavy)
            ink.setStrokeWidth(inkFor(half.radius * 2f) * 1.8f);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(inkFor(half.radius * 2f));
            canvas.drawPath(tmpPath, ink);
            canvas.restore();
        }

        private void drawBlade(Canvas canvas) {
            if (trail.size() < 2) {
                return;
            }
            for (int i = 1; i < trail.size(); i++) {
                Trail a = trail.get(i - 1);
                Trail b = trail.get(i);
                float t = (float) i / trail.size();
                ink.setStrokeWidth(4.6f * u * t);
                int color = FruitSliceStyle.withAlpha(FruitSliceStyle.HERO_COLOR, (int) (220 * t * b.life));
                Paint blade = fill;
                blade.setColor(color);
                blade.setStyle(Paint.Style.STROKE);
                blade.setStrokeCap(Paint.Cap.ROUND);
                blade.setStrokeWidth(4.6f * u * t);
                canvas.drawLine(a.x, a.y, b.x, b.y, blade);
                blade.setStrokeWidth(1.8f * u * t);
                blade.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.TEXT_LIGHT, (int) (230 * t * b.life)));
                canvas.drawLine(a.x, a.y, b.x, b.y, blade);
                blade.setStyle(Paint.Style.FILL);
            }
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                float hx = 7f * u + i * 9f * u;
                float hy = 22f * u;
                fill.setColor(i < lives ? FruitSliceStyle.DANGER_COLOR
                    : FruitSliceStyle.withAlpha(FruitSliceStyle.INK_TEXT_DARK, 90));
                drawHeart(canvas, hx, hy, 3.4f * u);
            }
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        private void drawHeart(Canvas canvas, float cx, float cy, float r) {
            tmpPath.reset();
            tmpPath.moveTo(cx, cy + r);
            tmpPath.cubicTo(cx - r * 1.6f, cy - r * 0.2f, cx - r * 0.55f, cy - r * 1.3f, cx, cy - r * 0.45f);
            tmpPath.cubicTo(cx + r * 0.55f, cy - r * 1.3f, cx + r * 1.6f, cy - r * 0.2f, cx, cy + r);
            tmpPath.close();
            fill.setColor(FruitSliceStyle.DANGER_COLOR);
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(inkFor(r * 2f));
            canvas.drawPath(tmpPath, ink);
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(FruitSliceStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19.5f * u);
            fill.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.INK_TEXT_DARK, 85));
            canvas.drawRoundRect(tmpRect, 6f * u, 6f * u, fill);
            // Double outline for score pill
            ink.setStrokeWidth(inkFor(16f * u) * 1.8f);
            canvas.drawRoundRect(tmpRect, 6f * u, 6f * u, ink);
            ink.setStrokeWidth(inkFor(16f * u));
            canvas.drawRoundRect(tmpRect, 6f * u, 6f * u, ink);
            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, FruitSliceStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    FruitSliceStyle.BUTTON_COLOR);
                text.setTypeface(FruitSliceStyle.BODY);
                text.setColor(FruitSliceStyle.TEXT_DARK);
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
                    FruitSliceStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? FruitSliceStyle.BONUS_COLOR : FruitSliceStyle.DANGER_COLOR);
                text.setTypeface(FruitSliceStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(FruitSliceStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, FruitSliceStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(FruitSliceStyle.DISPLAY);
            text.setColor(FruitSliceStyle.TEXT_DARK);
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

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.21f;
            if (width < 1.1f * u) width = 1.1f * u;
            if (width > 3.2f * u) width = 3.2f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float corner = 7f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(FruitSliceStyle.darken(FruitSliceStyle.PANEL_BG, 0.22f));
            tmpRect.offset(0f, 2.2f * u);
            canvas.drawRoundRect(tmpRect, corner, corner, fill);
            tmpRect.offset(0f, -2.2f * u);
            fill.setColor(FruitSliceStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, corner, corner, fill);

            // Double contour (ink-heavy)
            ink.setStrokeWidth(inkFor(height) * 1.8f);
            canvas.drawRoundRect(tmpRect, corner, corner, ink);
            ink.setStrokeWidth(inkFor(height));
            canvas.drawRoundRect(tmpRect, corner, corner, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.4f * u : 0f;
            float corner = b.height * 0.38f;
            tmpRect.set(b.x, b.y + 2.6f * u, b.x + b.width, b.y + b.height + 2.6f * u);
            fill.setColor(FruitSliceStyle.darken(
                b.primary ? FruitSliceStyle.BUTTON_COLOR : FruitSliceStyle.PANEL_BG, 0.3f));
            canvas.drawRoundRect(tmpRect, corner, corner, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? FruitSliceStyle.BUTTON_COLOR : FruitSliceStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, corner, corner, fill);

            // Double contour
            ink.setStrokeWidth(inkFor(b.height) * 1.8f);
            canvas.drawRoundRect(tmpRect, corner, corner, ink);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, corner, corner, ink);

            int contentColor = b.primary ? FruitSliceStyle.TEXT_LIGHT : FruitSliceStyle.TEXT_DARK;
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
            text.setTypeface(FruitSliceStyle.DISPLAY);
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
            float corner = b.height * 0.38f;
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? FruitSliceStyle.BUTTON_COLOR
                : FruitSliceStyle.darken(FruitSliceStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, corner, corner, fill);
            ink.setStrokeWidth(inkFor(b.height) * 1.8f);
            canvas.drawRoundRect(tmpRect, corner, corner, ink);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, corner, corner, ink);
            text.setTypeface(FruitSliceStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? FruitSliceStyle.TEXT_LIGHT : FruitSliceStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(FruitSliceStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(FruitSliceStyle.withAlpha(FruitSliceStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                    lastTouchX = x;
                    lastTouchY = y;
                    slicing = state == STATE_PLAY && !pauseButton.hit(x, y);
                    if (slicing) {
                        pushTrail(x, y);
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (slicing) {
                        pushTrail(x, y);
                        sliceAt(lastTouchX, lastTouchY, x, y);
                    }
                    lastTouchX = x;
                    lastTouchY = y;
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    slicing = false;
                    handleRelease(x, y);
                    pressButtons(x, y, false);
                    return true;
                default:
                    return true;
            }
        }

        private void pushTrail(float x, float y) {
            Trail t = new Trail();
            t.x = x;
            t.y = y;
            t.life = 1f;
            trail.add(t);
            if (trail.size() > 14) {
                trail.remove(0);
            }
        }

        private void updateTrail(float dt) {
            for (int i = trail.size() - 1; i >= 0; i--) {
                Trail t = trail.get(i);
                t.life -= dt * 3.4f;
                if (t.life <= 0f) {
                    trail.remove(i);
                }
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
                float speed = (14f + random.nextFloat() * 44f) * u;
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
                fill.setColor(FruitSliceStyle.withAlpha(p.color, (int) (255f * t)));
                float pr = p.size * (0.6f + t * 0.4f);
                // Leaf flecks
                tmpPath.reset();
                tmpPath.moveTo(p.x, p.y - pr);
                tmpPath.quadTo(p.x + pr * 1.2f, p.y, p.x, p.y + pr);
                tmpPath.quadTo(p.x - pr * 1.2f, p.y, p.x, p.y - pr);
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

    private static class Fruit {
        float x, y, vx, vy, radius, spin, spinSpeed;
        int kind;
        boolean bomb;
    }

    private static class Half {
        float x, y, vx, vy, radius, rotation, spin, spinSpeed, life;
        int kind, side;
    }

    private static class Trail {
        float x, y, life;
    }

    private static class FloatingText {
        float x, y, life;
        String label = "";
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
