package com.jelly.jump.unite.yacht.hit;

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
 * JELLY JUMP - endless vertical jumper.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * JellyJumpStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "JELLY JUMP";
    private static final String GAME_TAGLINE = "Bounce as high as you can";
    private static final String PREFS_NAME = "jelly_jump_save";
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
        private float heroX, heroY, heroVX, heroVY, heroR;
        private float squash;
        private float faceMood;

        // --- world ---
        private final List<Platform> platforms = new ArrayList<Platform>();
        private final List<Star> stars = new ArrayList<Star>();
        private final List<Particle> particles = new ArrayList<Particle>();
        private final List<Cloud> clouds = new ArrayList<Cloud>();
        private float cameraY;
        private float highestY;
        private float nextSpawnY;
        private float shake;
        private float deathTimer;

        // --- input ---
        private boolean steering;
        private float steerX;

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
            heroR = 5.6f * u;
            skyPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                JellyJumpStyle.SKY_TOP, JellyJumpStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(JellyJumpStyle.INK_TEXT_DARK);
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
            for (int i = 0; i < 7; i++) {
                Cloud c = new Cloud();
                c.x = random.nextFloat() * w;
                c.y = random.nextFloat() * h;
                c.scale = 0.6f + random.nextFloat() * 0.9f;
                c.speed = (4f + random.nextFloat() * 7f) * u;
                clouds.add(c);
            }
        }

        // ============================================================
        // 5. SESSION CONTROL
        // ============================================================

        private void resetWorld() {
            platforms.clear();
            stars.clear();
            particles.clear();
            score = 0;
            newRecord = false;
            shake = 0f;
            deathTimer = 0f;
            faceMood = 0f;
            squash = 0f;
            cameraY = 0f;
            heroX = w / 2f;
            heroY = h * 0.70f;
            heroVX = 0f;
            heroVY = 0f;
            highestY = heroY;
            steering = false;

            Platform ground = new Platform();
            ground.x = w / 2f;
            ground.y = h * 0.80f;
            ground.width = 34f * u;
            ground.kind = Platform.NORMAL;
            platforms.add(ground);

            nextSpawnY = ground.y - gapForDifficulty();
            while (nextSpawnY > cameraY - h * 0.6f) {
                spawnPlatform(nextSpawnY);
                nextSpawnY -= gapForDifficulty();
            }
        }

        private void startGame() {
            resetWorld();
            state = STATE_PLAY;
            heroVY = -jumpSpeed();
            sfx.play(soundOn, Sfx.POWER);
        }

        private void endGame() {
            state = STATE_OVER;
            deathTimer = 0f;
            shake = 3.2f * u;
            faceMood = -1f;
            burst(heroX, heroY, JellyJumpStyle.HERO_COLOR, 22);
            if (score > best) {
                best = score;
                newRecord = true;
                saveBest();
            }
            sfx.play(soundOn, Sfx.FAIL);
        }

        // --- difficulty curve -------------------------------------------------
        private float gravity() {
            float base = 300f * u;
            if (difficulty == 0) return base * 0.88f;
            if (difficulty == 2) return base * 1.18f;
            return base;
        }

        private float jumpSpeed() {
            return 140f * u;
        }

        /** A jump rises v^2 / (2g). Everything else is derived from that number. */
        private float maxJumpRise() {
            return jumpSpeed() * jumpSpeed() / (2f * gravity());
        }

        /**
         * Vertical spacing is a fraction of the actual jump height, so no platform can
         * ever be placed out of reach: hard mode only tightens the margin (78% of the
         * jump) instead of asking for a jump the hero cannot make.
         */
        private float gapForDifficulty() {
            float reach = maxJumpRise();
            if (difficulty == 0) return reach * 0.55f;
            if (difficulty == 2) return reach * 0.78f;
            return reach * 0.66f;
        }

        private float movingChance() {
            return difficulty == 0 ? 0.12f : difficulty == 1 ? 0.28f : 0.42f;
        }

        private float fragileChance() {
            return difficulty == 0 ? 0.05f : difficulty == 1 ? 0.13f : 0.22f;
        }

        private float spikeChance() {
            return difficulty == 0 ? 0f : difficulty == 1 ? 0.07f : 0.15f;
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
                c.x += c.speed * dt * 0.25f;
                if (c.x - 20f * u > w) {
                    c.x = -20f * u;
                    c.y = random.nextFloat() * h;
                }
            }
            updateParticles(dt);
            if (shake > 0f) {
                shake -= shake * 6f * dt;
                if (shake < 0.2f) shake = 0f;
            }

            if (state == STATE_MENU) {
                updateAttract(dt);
                return;
            }
            if (state == STATE_OVER) {
                deathTimer += dt;
                heroVY += gravity() * dt;
                heroY += heroVY * dt;
                squash *= 0.9f;
                return;
            }
            if (state != STATE_PLAY) {
                return;
            }

            // horizontal steering
            float target = steering ? steerX : heroX;
            heroVX = (target - heroX) * 12f;
            float maxVX = 90f * u;
            if (heroVX > maxVX) heroVX = maxVX;
            if (heroVX < -maxVX) heroVX = -maxVX;
            heroX += heroVX * dt;
            if (heroX < -heroR) heroX = w + heroR;
            if (heroX > w + heroR) heroX = -heroR;

            // vertical physics
            float previousBottom = heroY + heroR;
            heroVY += gravity() * dt;
            heroY += heroVY * dt;
            squash *= 0.86f;
            faceMood += (0f - faceMood) * 4f * dt;

            // platforms
            for (int i = 0; i < platforms.size(); i++) {
                Platform p = platforms.get(i);
                p.update(dt, w, u);
                if (!p.alive) {
                    continue;
                }
                if (heroVY <= 0f) {
                    continue;
                }
                float bottom = heroY + heroR;
                boolean crossing = previousBottom <= p.y && bottom >= p.y;
                boolean aligned = Math.abs(heroX - p.x) < p.width / 2f + heroR * 0.55f;
                if (!crossing || !aligned) {
                    continue;
                }
                if (p.kind == Platform.SPIKE) {
                    endGame();
                    return;
                }
                bounceOn(p);
            }

            // stars
            for (int i = stars.size() - 1; i >= 0; i--) {
                Star s = stars.get(i);
                s.spin += dt * 3.4f;
                float dx = s.x - heroX;
                float dy = s.y - heroY;
                if (dx * dx + dy * dy < (heroR + 4f * u) * (heroR + 4f * u)) {
                    stars.remove(i);
                    score += 5;
                    faceMood = 1f;
                    burst(s.x, s.y, JellyJumpStyle.BONUS_COLOR, 12);
                    sfx.play(soundOn, Sfx.COIN);
                }
            }

            // camera + score
            if (heroY < cameraY + h * 0.42f) {
                cameraY = heroY - h * 0.42f;
            }
            if (heroY < highestY) {
                highestY = heroY;
                int climbed = (int) ((h * 0.70f - highestY) / (4f * u));
                if (climbed > score) {
                    score = climbed;
                }
            }

            while (nextSpawnY > cameraY - h * 0.6f) {
                spawnPlatform(nextSpawnY);
                nextSpawnY -= gapForDifficulty();
            }
            for (int i = platforms.size() - 1; i >= 0; i--) {
                if (platforms.get(i).y > cameraY + h + 10f * u) {
                    platforms.remove(i);
                }
            }
            for (int i = stars.size() - 1; i >= 0; i--) {
                if (stars.get(i).y > cameraY + h + 10f * u) {
                    stars.remove(i);
                }
            }

            if (heroY - cameraY > h + heroR * 2f) {
                endGame();
            }
        }

        private void bounceOn(Platform p) {
            heroY = p.y - heroR;
            float power = p.kind == Platform.SPRING ? 1.55f : 1f;
            heroVY = -jumpSpeed() * power;
            squash = p.kind == Platform.SPRING ? 0.34f : 0.24f;
            faceMood = p.kind == Platform.SPRING ? 1f : 0.5f;
            p.squash = 0.6f;
            burst(heroX, p.y, JellyJumpStyle.SCENE_NEAR, p.kind == Platform.SPRING ? 12 : 6);
            if (p.kind == Platform.FRAGILE) {
                p.alive = false;
                burst(p.x, p.y, JellyJumpStyle.PROP_ALT, 14);
            }
            sfx.play(soundOn, Sfx.JUMP, p.kind == Platform.SPRING ? 1.25f : 1f);
        }

        private void spawnPlatform(float y) {
            Platform p = new Platform();
            p.width = (18f + random.nextFloat() * 8f) * u;
            p.x = p.width / 2f + random.nextFloat() * (w - p.width);
            p.y = y;
            float roll = random.nextFloat();
            if (roll < spikeChance()) {
                p.kind = Platform.SPIKE;
            } else if (roll < spikeChance() + fragileChance()) {
                p.kind = Platform.FRAGILE;
            } else if (roll < spikeChance() + fragileChance() + movingChance()) {
                p.kind = Platform.MOVING;
                p.speed = (14f + random.nextFloat() * 14f) * u * (random.nextBoolean() ? 1f : -1f);
            } else if (roll > 0.93f) {
                p.kind = Platform.SPRING;
            } else {
                p.kind = Platform.NORMAL;
            }
            platforms.add(p);

            if (p.kind != Platform.SPIKE && random.nextFloat() < 0.16f) {
                Star s = new Star();
                s.x = p.x;
                s.y = p.y - 11f * u;
                stars.add(s);
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            heroVY += gravity() * 0.55f * dt;
            heroY += heroVY * dt;
            squash *= 0.88f;
            float floor = h * 0.80f - heroR;
            if (heroY > floor) {
                heroY = floor;
                // small hop: a full jump would clip the menu panel above
                heroVY = -jumpSpeed() * 0.34f;
                squash = 0.22f;
            }
            heroX = w / 2f + (float) Math.sin(clock * 1.1f) * 12f * u;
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
            // Upper radial sheen glow
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 42));
            canvas.drawCircle(w * 0.5f, -h * 0.08f, w * 0.72f, fill);

            float drift = -cameraY * 0.24f; // doubled drift for pulse-idle
            for (int i = 0; i < 14; i++) {
                float seed = i * 73.13f;
                float bx = ((seed * 19.3f) % w + w) % w;
                float baseY = (seed * 37.7f) % h;
                float by = ((baseY + drift) % (h + 20f * u) + h + 20f * u) % (h + 20f * u) - 10f * u;
                float br = (3.2f + (i % 5) * 1.3f) * u;
                float sway = (float) Math.sin(clock * 1.8f + i * 0.6f) * 3f * u;

                fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 55 + (i % 4) * 20));
                canvas.drawCircle(bx + sway, by, br, fill);
                fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 160));
                canvas.drawCircle(bx + sway - br * 0.32f, by - br * 0.32f, br * 0.24f, fill);
            }

            float hillDrift = -cameraY * 0.10f;
            float base = h + ((hillDrift % (h * 0.5f)) + h * 0.5f) % (h * 0.5f);
            fill.setColor(JellyJumpStyle.SCENE_FAR);
            canvas.drawCircle(w * 0.22f, base - h * 0.06f, h * 0.16f, fill);
            canvas.drawCircle(w * 0.78f, base - h * 0.04f, h * 0.13f, fill);
            fill.setColor(JellyJumpStyle.SCENE_NEAR);
            canvas.drawCircle(w * 0.5f, base + h * 0.03f, h * 0.18f, fill);
            // Curved top sheen on near candy mound
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 65));
            canvas.drawCircle(w * 0.5f, base + h * 0.01f, h * 0.165f, fill);
        }

        private void drawWorld(Canvas canvas) {
            canvas.save();
            canvas.translate(0f, -cameraY);
            for (int i = 0; i < platforms.size(); i++) {
                drawPlatform(canvas, platforms.get(i));
            }
            for (int i = 0; i < stars.size(); i++) {
                Star s = stars.get(i);
                fill.setColor(JellyJumpStyle.BONUS_COLOR);
                drawStarShape(canvas, s.x, s.y, 4.6f * u, s.spin, true);
            }
            drawHero(canvas);
            canvas.restore();
        }

        private void drawPlatform(Canvas canvas, Platform p) {
            if (!p.alive) {
                return;
            }
            float half = p.width / 2f;
            float thickness = 4.8f * u * (1f - p.squash * 0.35f);
            int body = JellyJumpStyle.PROP_COLOR;
            if (p.kind == Platform.FRAGILE) body = JellyJumpStyle.PROP_ALT;
            if (p.kind == Platform.SPRING) body = JellyJumpStyle.BONUS_COLOR;
            if (p.kind == Platform.SPIKE) body = JellyJumpStyle.DANGER_COLOR;

            float pillRadius = thickness * 0.5f;
            tmpRect.set(p.x - half, p.y, p.x + half, p.y + thickness * 2f);
            fill.setColor(JellyJumpStyle.darken(body, 0.28f));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            tmpRect.set(p.x - half, p.y - thickness * 0.4f, p.x + half, p.y + thickness);
            fill.setColor(body);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            // Upper curved gloss highlight ribbon
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 140));
            tmpRect.set(p.x - half + pillRadius * 0.6f, p.y - thickness * 0.35f,
                        p.x + half - pillRadius * 0.6f, p.y);
            canvas.drawRoundRect(tmpRect, pillRadius * 0.5f, pillRadius * 0.5f, fill);

            ink.setStrokeWidth(inkFor(thickness));
            tmpRect.set(p.x - half, p.y - thickness * 0.4f, p.x + half, p.y + thickness);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);

            if (p.kind == Platform.SPIKE) {
                fill.setColor(JellyJumpStyle.TEXT_LIGHT);
                int teeth = (int) (p.width / (4f * u));
                for (int i = 0; i < teeth; i++) {
                    float sx = p.x - half + (i + 0.5f) * (p.width / teeth);
                    tmpPath.reset();
                    tmpPath.moveTo(sx - 1.8f * u, p.y - thickness * 0.4f);
                    tmpPath.lineTo(sx, p.y - 4.4f * u);
                    tmpPath.lineTo(sx + 1.8f * u, p.y - thickness * 0.4f);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    ink.setStrokeWidth(inkFor(3.6f * u));
                    canvas.drawPath(tmpPath, ink);
                }
            } else if (p.kind == Platform.SPRING) {
                fill.setColor(JellyJumpStyle.HERO_COLOR);
                tmpRect.set(p.x - 3.2f * u, p.y - 5.4f * u, p.x + 3.2f * u, p.y - 0.4f * u);
                canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);
                fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 150));
                canvas.drawCircle(p.x - 1f * u, p.y - 3.8f * u, 1f * u, fill);
                ink.setStrokeWidth(inkFor(5f * u));
                canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, ink);
            } else if (p.kind == Platform.FRAGILE) {
                ink.setStrokeWidth(inkFor(thickness));
                canvas.drawLine(p.x - half * 0.3f, p.y, p.x - half * 0.1f, p.y + thickness, ink);
                canvas.drawLine(p.x + half * 0.35f, p.y, p.x + half * 0.15f, p.y + thickness, ink);
            }
            p.squash *= 0.88f;
        }

        private void drawHero(Canvas canvas) {
            float stretch = squash;
            float pulse = 1f + (float) Math.sin(clock * 4.5f) * 0.04f; // pulse-idle breathing
            float sx = (1f + stretch * 0.75f) * pulse;
            float sy = (1f - stretch * 0.75f) * pulse;
            if (state == STATE_OVER) {
                sx = 1.15f;
                sy = 0.85f;
            }
            drawShadowEllipse(canvas, heroX, heroY + heroR * 1.1f, heroR * 0.95f, heroR * 0.3f);
            canvas.save();
            canvas.translate(heroX, heroY);
            canvas.scale(sx, sy);

            fill.setColor(JellyJumpStyle.HERO_COLOR);
            canvas.drawCircle(0f, 0f, heroR, fill);

            // Shading crescent
            fill.setColor(JellyJumpStyle.HERO_SHADE);
            canvas.save();
            canvas.clipRect(-heroR, heroR * 0.35f, heroR, heroR);
            canvas.drawCircle(0f, 0f, heroR, fill);
            canvas.restore();

            // Candy upper gloss highlight dome
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 140));
            canvas.drawCircle(-heroR * 0.32f, -heroR * 0.40f, heroR * 0.30f, fill);
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 220));
            canvas.drawCircle(-heroR * 0.38f, -heroR * 0.46f, heroR * 0.12f, fill);

            // Rosy candy swirl blush cheeks
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.BONUS_COLOR, 150));
            canvas.drawCircle(-heroR * 0.52f, heroR * 0.22f, heroR * 0.18f, fill);
            canvas.drawCircle(heroR * 0.52f, heroR * 0.22f, heroR * 0.18f, fill);

            ink.setStrokeWidth(inkFor(heroR * 2f));
            canvas.drawCircle(0f, 0f, heroR, ink);

            float look = heroVX / (60f * u);
            if (look > 1f) look = 1f;
            if (look < -1f) look = -1f;
            drawEyes(canvas, 0f, -heroR * 0.10f, heroR * 0.30f, look * heroR * 0.10f,
                heroVY < 0f ? -heroR * 0.05f : heroR * 0.05f, state == STATE_OVER);
            drawSmile(canvas, 0f, heroR * 0.42f, heroR * 0.46f, faceMood);
            canvas.restore();
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(JellyJumpStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            float pillHeight = 15.5f * u;
            float pillRadius = pillHeight * 0.5f;
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 3.5f * u + pillHeight);

            // Halo glow
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.PANEL_BG, 70));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            // Pill body
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.INK_TEXT_DARK, 110));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            // Top gloss reflection strip
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 85));
            tmpRect.set(w / 2f - pillWidth / 2f + 2f * u, 4.5f * u,
                        w / 2f + pillWidth / 2f - 2f * u, 4.5f * u + pillHeight * 0.42f);
            canvas.drawRoundRect(tmpRect, pillRadius * 0.4f, pillRadius * 0.4f, fill);

            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, JellyJumpStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    JellyJumpStyle.BUTTON_COLOR);
                text.setTypeface(JellyJumpStyle.BODY);
                text.setColor(JellyJumpStyle.TEXT_DARK);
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
                    JellyJumpStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? JellyJumpStyle.BONUS_COLOR : JellyJumpStyle.DANGER_COLOR);
                text.setTypeface(JellyJumpStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(JellyJumpStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, JellyJumpStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(JellyJumpStyle.DISPLAY);
            text.setColor(JellyJumpStyle.TEXT_DARK);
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
            float spacing = r * 1.45f;
            for (int side = -1; side <= 1; side += 2) {
                float ex = cx + side * spacing;
                fill.setColor(JellyJumpStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(inkFor(r * 2f));
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(inkFor(r * 2.4f));
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(JellyJumpStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.48f, fill);
                    // Dual sparkling candy glints
                    fill.setColor(JellyJumpStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.20f, fill);
                    canvas.drawCircle(ex + lookX + r * 0.14f, cy + lookY + r * 0.16f, r * 0.10f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            ink.setStrokeWidth(inkFor(width * 1.4f));
            tmpPath.reset();
            float curve = width * 0.45f * (mood >= 0f ? 1f : -1f);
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
                ink.setStrokeWidth(inkFor(r * 2f));
                canvas.drawPath(tmpPath, ink);
            }
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.08f;
            if (width < 0.4f * u) width = 0.4f * u;
            if (width > 1.2f * u) width = 1.2f * u;
            return width;
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float pillRadius = 9f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(JellyJumpStyle.darken(JellyJumpStyle.PANEL_BG, 0.22f));
            tmpRect.offset(0f, 2.2f * u);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);
            tmpRect.offset(0f, -2.2f * u);
            fill.setColor(JellyJumpStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            // Upper gloss highlight strip
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 90));
            tmpRect.set(margin + 2.5f * u, top + 2f * u, w - margin - 2.5f * u, top + 5f * u);
            canvas.drawRoundRect(tmpRect, 2.5f * u, 2.5f * u, fill);

            tmpRect.set(margin, top, w - margin, top + height);
            ink.setStrokeWidth(inkFor(height));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.4f * u : 0f;
            float pillRadius = b.height * 0.5f;
            tmpRect.set(b.x, b.y + 2.2f * u, b.x + b.width, b.y + b.height + 2.2f * u);
            fill.setColor(JellyJumpStyle.darken(
                b.primary ? JellyJumpStyle.BUTTON_COLOR : JellyJumpStyle.PANEL_BG, 0.3f));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? JellyJumpStyle.BUTTON_COLOR : JellyJumpStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            // Top gloss band
            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, 85));
            tmpRect.set(b.x + 2f * u, b.y + press + 1.2f * u,
                        b.x + b.width - 2f * u, b.y + press + b.height * 0.38f);
            canvas.drawRoundRect(tmpRect, pillRadius * 0.4f, pillRadius * 0.4f, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);

            int contentColor = b.primary ? JellyJumpStyle.TEXT_LIGHT : JellyJumpStyle.TEXT_DARK;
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
            text.setTypeface(JellyJumpStyle.DISPLAY);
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
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? JellyJumpStyle.BUTTON_COLOR
                : JellyJumpStyle.darken(JellyJumpStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, fill);

            fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, selected ? 80 : 40));
            tmpRect.set(b.x + 1.5f * u, b.y + 1f * u, b.x + b.width - 1.5f * u, b.y + b.height * 0.38f);
            canvas.drawRoundRect(tmpRect, pillRadius * 0.4f, pillRadius * 0.4f, fill);

            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            ink.setStrokeWidth(inkFor(b.height));
            canvas.drawRoundRect(tmpRect, pillRadius, pillRadius, ink);
            text.setTypeface(JellyJumpStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? JellyJumpStyle.TEXT_LIGHT : JellyJumpStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(JellyJumpStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                    if (state == STATE_PLAY) {
                        if (pauseButton.hit(x, y)) {
                            pauseButton.pressed = true;
                            return true;
                        }
                        steering = true;
                        steerX = x;
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (steering) {
                        steerX = x;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    steering = false;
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
            if (!down) {
                pauseButton.pressed = false;
            }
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
                p.worldSpace = true;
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
            canvas.save();
            canvas.translate(0f, -cameraY);
            for (int i = 0; i < particles.size(); i++) {
                Particle p = particles.get(i);
                float t = p.life / p.maxLife;
                fill.setColor(JellyJumpStyle.withAlpha(p.color, (int) (255f * t)));
                float pr = p.size * (0.6f + t * 0.4f);
                canvas.drawCircle(p.x, p.y, pr, fill);
                // Sparkle glint on particles
                fill.setColor(JellyJumpStyle.withAlpha(JellyJumpStyle.TEXT_LIGHT, (int) (220f * t)));
                canvas.drawCircle(p.x - pr * 0.3f, p.y - pr * 0.3f, pr * 0.28f, fill);
            }
            canvas.restore();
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

    private static class Platform {
        static final int NORMAL = 0;
        static final int MOVING = 1;
        static final int FRAGILE = 2;
        static final int SPRING = 3;
        static final int SPIKE = 4;

        float x, y, width, speed, squash;
        int kind = NORMAL;
        boolean alive = true;

        void update(float dt, float screenWidth, float unit) {
            if (kind != MOVING) {
                return;
            }
            x += speed * dt;
            float half = width / 2f;
            if (x - half < 2f * unit) {
                x = half + 2f * unit;
                speed = -speed;
            } else if (x + half > screenWidth - 2f * unit) {
                x = screenWidth - half - 2f * unit;
                speed = -speed;
            }
        }
    }

    private static class Star {
        float x, y, spin;
    }

    private static class Cloud {
        float x, y, scale, speed;
    }

    private static class Particle {
        float x, y, vx, vy, life, maxLife, size;
        int color;
        boolean worldSpace;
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
