package com.sling.shot.hub.gecko.slow;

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
 * SLING SHOT - Pull, aim, bring the towers down.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * SlingShotStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "SLING SHOT";
    private static final String GAME_TAGLINE = "Pull, aim, bring the towers down";
    private static final String PREFS_NAME = "sling_shot_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int START_LIVES = 3;
    private static final int AMMO_PER_LEVEL = 3;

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
        private float groundY, slingX, slingY, maxDrag, shotR;
        private float shotX, shotY, shotVX, shotVY, aimX, aimY;
        private boolean aiming, flying, settled;
        private float restTimer;
        private int ammo, lives, levelNumber, enemiesLeft;
        private final List<Body> bodies = new ArrayList<Body>();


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
                SlingShotStyle.SKY_TOP, SlingShotStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.MITER);
            ink.setStrokeCap(Paint.Cap.SQUARE);
            ink.setColor(SlingShotStyle.INK_TEXT_DARK);
            groundY = h * 0.80f;
            slingX = w * 0.14f;
            slingY = groundY - 10f * u;
            maxDrag = 22f * u;
            shotR = 3.4f * u;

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
            levelNumber = 1;
            buildLevel();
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
        private float gravity() {
            return 200f * u;
        }

        /**
         * Launch speed is derived from the physics, not guessed: at 45 degrees a
         * projectile travels v^2 / g, so v is set from the farthest spot a target can
         * occupy (0.88w) plus 15% margin. Every structure the generator places is
         * therefore reachable - no unwinnable shot exists.
         */
        private float maxLaunchSpeed() {
            float reach = (0.88f * w - slingX) * 1.15f;
            return (float) Math.sqrt(gravity() * reach);
        }

        private int towersForLevel() {
            int extra = difficulty == 0 ? 0 : difficulty == 2 ? 1 : 0;
            return Math.min(3, 1 + (levelNumber - 1) / 2 + extra);
        }

        private int blockHp() {
            return difficulty == 0 ? 2 : difficulty == 2 ? 4 : 3;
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
            float g = gravity();
            if (flying) {
                for (int step = 0; step < 3; step++) {
                    shotVY += g * dt / 3f;
                    shotX += shotVX * dt / 3f;
                    shotY += shotVY * dt / 3f;
                    hitBodies();
                    if (!flying) {
                        break;
                    }
                }
                if (shotY + shotR > groundY) {
                    shotY = groundY - shotR;
                    shotVY = -shotVY * 0.35f;
                    shotVX *= 0.6f;
                    burst(shotX, groundY, SlingShotStyle.SCENE_NEAR, 6);
                    sfx.play(soundOn, Sfx.LAND, 1.2f);
                    if (Math.abs(shotVY) < 12f * u) {
                        flying = false;
                        restTimer = 0.5f;
                    }
                }
                if (shotX > w + 20f * u || shotX < -20f * u) {
                    flying = false;
                    restTimer = 0.3f;
                }
            }

            boolean moving = false;
            for (int i = 0; i < bodies.size(); i++) {
                Body b = bodies.get(i);
                if (!b.alive) {
                    continue;
                }
                b.vy += g * dt;
                b.x += b.vx * dt;
                b.y += b.vy * dt;
                if (b.y + b.height / 2f > groundY) {
                    if (b.vy > 60f * u) {
                        damage(b, (b.vy / (40f * u)));
                    }
                    b.y = groundY - b.height / 2f;
                    b.vy = 0f;
                    b.vx *= 0.55f;
                }
                if (Math.abs(b.vx) > 1f * u || Math.abs(b.vy) > 1f * u) {
                    moving = true;
                }
            }
            resolveStack(dt);

            if (!flying && !moving) {
                restTimer -= dt;
                if (restTimer <= 0f) {
                    settleShot();
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            aimX = slingX - 10f * u - (float) Math.sin(clock * 1.4f) * 5f * u;
            aimY = slingY - 6f * u + (float) Math.cos(clock * 1.4f) * 4f * u;
        }

        private void buildLevel() {
            bodies.clear();
            ammo = AMMO_PER_LEVEL;
            enemiesLeft = 0;
            flying = false;
            aiming = false;
            settled = true;
            restTimer = 0f;
            resetShot();

            int towers = towersForLevel();
            float firstX = w * 0.52f;
            float spacing = (w * 0.88f - firstX) / Math.max(1, towers);
            for (int t = 0; t < towers; t++) {
                float baseX = firstX + spacing * t + spacing * 0.25f;
                float beamW = 3.2f * u;
                float beamH = 13f * u;
                float span = 11f * u;
                addBlock(baseX - span / 2f, groundY - beamH / 2f, beamW, beamH);
                addBlock(baseX + span / 2f, groundY - beamH / 2f, beamW, beamH);
                addBlock(baseX, groundY - beamH - 1.6f * u, span + beamW, 3.2f * u);
                if (levelNumber > 2) {
                    addBlock(baseX - span / 2f, groundY - beamH * 2f - 3.2f * u, beamW, beamH * 0.7f);
                    addBlock(baseX + span / 2f, groundY - beamH * 2f - 3.2f * u, beamW, beamH * 0.7f);
                }
                addEnemy(baseX, groundY - beamH - 6.5f * u);
                if (t == 0 && levelNumber > 1) {
                    addEnemy(baseX - span / 2f, groundY - 4f * u);
                }
            }
        }

        private void addBlock(float cx, float cy, float bw, float bh) {
            Body b = new Body();
            b.x = cx;
            b.y = cy;
            b.width = bw;
            b.height = bh;
            b.hp = blockHp();
            b.maxHp = b.hp;
            bodies.add(b);
        }

        private void addEnemy(float cx, float cy) {
            Body b = new Body();
            b.x = cx;
            b.y = cy;
            b.width = 8f * u;
            b.height = 8f * u;
            b.enemy = true;
            b.hp = 2;
            b.maxHp = 2;
            bodies.add(b);
            enemiesLeft++;
        }

        private void resetShot() {
            shotX = slingX;
            shotY = slingY;
            shotVX = 0f;
            shotVY = 0f;
            aimX = slingX;
            aimY = slingY;
        }

        private void launch() {
            float dx = slingX - aimX;
            float dy = slingY - aimY;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 3f * u) {
                resetShot();
                return;
            }
            float power = Math.min(1f, length / maxDrag);
            float speed = maxLaunchSpeed() * power;
            shotVX = dx / length * speed;
            shotVY = dy / length * speed;
            shotX = slingX;
            shotY = slingY;
            flying = true;
            ammo--;
            sfx.play(soundOn, Sfx.WHOOSH, 0.9f);
        }

        private void hitBodies() {
            for (int i = 0; i < bodies.size(); i++) {
                Body b = bodies.get(i);
                if (!b.alive) {
                    continue;
                }
                float dx = Math.abs(shotX - b.x) - (b.width / 2f + shotR);
                float dy = Math.abs(shotY - b.y) - (b.height / 2f + shotR);
                if (dx > 0f || dy > 0f) {
                    continue;
                }
                float speed = (float) Math.sqrt(shotVX * shotVX + shotVY * shotVY);
                damage(b, speed / (30f * u));
                b.vx += shotVX * 0.28f;
                b.vy += shotVY * 0.22f;
                if (dx > dy) {
                    shotVX = -shotVX * 0.4f;
                } else {
                    shotVY = -shotVY * 0.4f;
                }
                shotVX *= 0.75f;
                shotVY *= 0.75f;
                burst(shotX, shotY, b.enemy ? SlingShotStyle.DANGER_COLOR : SlingShotStyle.PROP_COLOR, 12);
                sfx.play(soundOn, Sfx.HIT, b.enemy ? 1.2f : 0.95f);
                if (speed < 18f * u) {
                    flying = false;
                    restTimer = 0.6f;
                }
                return;
            }
        }

        private void damage(Body b, float amount) {
            if (!b.alive || amount < 0.6f) {
                return;
            }
            b.hp -= Math.max(1, (int) amount);
            b.flash = 1f;
            if (b.hp > 0) {
                return;
            }
            b.alive = false;
            burst(b.x, b.y, b.enemy ? SlingShotStyle.DANGER_COLOR : SlingShotStyle.PROP_ALT, 22);
            if (b.enemy) {
                enemiesLeft--;
                score += 100;
                popText(b.x, b.y - 6f * u, "+100");
                sfx.play(soundOn, Sfx.POP, 0.85f);
            } else {
                score += 15;
                sfx.play(soundOn, Sfx.POP, 1.3f);
            }
        }

        /** Cheap but believable stacking: separate overlaps, heaviest axis first. */
        private void resolveStack(float dt) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < bodies.size(); i++) {
                    Body a = bodies.get(i);
                    if (!a.alive) continue;
                    for (int j = i + 1; j < bodies.size(); j++) {
                        Body b = bodies.get(j);
                        if (!b.alive) continue;
                        float overlapX = (a.width + b.width) / 2f - Math.abs(a.x - b.x);
                        float overlapY = (a.height + b.height) / 2f - Math.abs(a.y - b.y);
                        if (overlapX <= 0f || overlapY <= 0f) {
                            continue;
                        }
                        if (overlapY < overlapX) {
                            float push = overlapY / 2f;
                            if (a.y < b.y) {
                                a.y -= push;
                                b.y += push;
                            } else {
                                a.y += push;
                                b.y -= push;
                            }
                            float relative = Math.abs(a.vy - b.vy);
                            if (relative > 70f * u) {
                                damage(a, relative / (50f * u));
                                damage(b, relative / (50f * u));
                            }
                            a.vy *= 0.4f;
                            b.vy *= 0.4f;
                        } else {
                            float push = overlapX / 2f;
                            if (a.x < b.x) {
                                a.x -= push;
                                b.x += push;
                            } else {
                                a.x += push;
                                b.x -= push;
                            }
                            a.vx *= 0.5f;
                            b.vx *= 0.5f;
                        }
                    }
                }
            }
        }

        private void settleShot() {
            if (enemiesLeft <= 0) {
                int bonus = ammo * 50;
                score += bonus;
                levelNumber++;
                popText(w / 2f, h * 0.4f, "CLEARED +" + bonus);
                sfx.play(soundOn, Sfx.POWER);
                buildLevel();
                return;
            }
            if (ammo <= 0) {
                lives--;
                shake = 3.6f * u;
                sfx.play(soundOn, Sfx.FAIL);
                if (lives <= 0) {
                    endGame();
                    return;
                }
                popText(w / 2f, h * 0.4f, "RETRY LEVEL");
                buildLevel();
                return;
            }
            resetShot();
            restTimer = 0f;
        }

        // --- game specific drawing ---
        private void drawBody(Canvas canvas, Body b) {
            if (!b.alive) {
                return;
            }
            b.flash *= 0.88f;
            float left = b.x - b.width / 2f;
            float top = b.y - b.height / 2f;
            if (b.enemy) {
                fill.setColor(SlingShotStyle.DANGER_COLOR);
                tmpRect.set(left, top, left + b.width, top + b.height);
                canvas.drawRect(tmpRect, fill);
                fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.TEXT_LIGHT, 110));
                canvas.drawRect(left + 2f * u, top + 2f * u, left + b.width * 0.45f, top + 4f * u, fill);
                ink.setStrokeWidth(inkFor(b.width));
                canvas.drawRect(tmpRect, ink);
                drawEyes(canvas, b.x, b.y - b.width * 0.08f, b.width * 0.14f, 0f, 0f, false);
                drawSmile(canvas, b.x, b.y + b.width * 0.22f, b.width * 0.38f,
                    b.hp < b.maxHp ? -0.8f : 0.5f);
            } else {
                int color = b.maxHp - b.hp > 0 ? SlingShotStyle.PROP_ALT : SlingShotStyle.PROP_COLOR;
                drawBlock(canvas, left, top, left + b.width, top + b.height, color, 0f);
            }
            if (b.flash > 0.05f) {
                fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.TEXT_LIGHT, (int) (140 * b.flash)));
                tmpRect.set(left, top, left + b.width, top + b.height);
                canvas.drawRect(tmpRect, fill);
            }
        }

        private void drawSling(Canvas canvas) {
            ink.setStrokeWidth(1.8f * u);
            fill.setColor(SlingShotStyle.HERO_SHADE);
            tmpRect.set(slingX - 1.8f * u, slingY, slingX + 1.8f * u, groundY);
            canvas.drawRect(tmpRect, fill);
            canvas.drawRect(tmpRect, ink);
            canvas.drawLine(slingX - 4f * u, slingY - 4f * u, aiming ? aimX : slingX,
                aiming ? aimY : slingY - 2f * u, ink);
            canvas.drawLine(slingX + 4f * u, slingY - 4f * u, aiming ? aimX : slingX,
                aiming ? aimY : slingY - 2f * u, ink);
            fill.setColor(SlingShotStyle.HERO_COLOR);
            tmpRect.set(slingX - 5.5f * u, slingY - 5.5f * u, slingX - 2.5f * u, slingY - 2.5f * u);
            canvas.drawRect(tmpRect, fill);
            canvas.drawRect(tmpRect, ink);
            tmpRect.set(slingX + 2.5f * u, slingY - 5.5f * u, slingX + 5.5f * u, slingY - 2.5f * u);
            canvas.drawRect(tmpRect, fill);
            canvas.drawRect(tmpRect, ink);
        }

        private void drawAimGuide(Canvas canvas) {
            float dx = slingX - aimX;
            float dy = slingY - aimY;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 3f * u) {
                return;
            }
            float power = Math.min(1f, length / maxDrag);
            float speed = maxLaunchSpeed() * power;
            float vx = dx / length * speed;
            float vy = dy / length * speed;
            float px = slingX;
            float py = slingY;
            float step = 0.055f;
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.TEXT_LIGHT, 170));
            for (int i = 0; i < 16; i += 2) {
                px += vx * step * 2f;
                py += vy * step * 2f;
                vy += gravity() * step * 2f;
                if (py > groundY) {
                    break;
                }
                float sz = (1.2f - i * 0.04f) * u;
                tmpRect.set(px - sz, py - sz, px + sz, py + sz);
                canvas.drawRect(tmpRect, fill);
            }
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
            // Neon arcade perspective grid (halved count: 4 horizontal scanlines, 5 radiating perspective lines)
            ink.setColor(SlingShotStyle.withAlpha(SlingShotStyle.SCENE_FAR, 140));
            ink.setStrokeWidth(1.2f * u);
            float horizonY = groundY * 0.65f;
            for (int i = 0; i < 4; i++) {
                float gy = horizonY + (groundY - horizonY) * (i + 1) / 4f;
                canvas.drawLine(0f, gy, w, gy, ink);
            }
            for (int i = 0; i < 5; i++) {
                float gx = w * (0.1f + i * 0.2f);
                canvas.drawLine(w / 2f + (gx - w / 2f) * 0.25f, horizonY, gx, groundY, ink);
            }
            // Minimalist retro arcade horizon sun disc
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.BONUS_COLOR, 150));
            canvas.drawCircle(w / 2f, horizonY - 14f * u, 12f * u, fill);
            fill.setColor(SlingShotStyle.SKY_BOTTOM);
            canvas.drawRect(w / 2f - 14f * u, horizonY - 15f * u, w / 2f + 14f * u, horizonY - 13f * u, fill);
        }

        private void drawWorld(Canvas canvas) {
            fill.setColor(SlingShotStyle.SCENE_NEAR);
            canvas.drawRect(0f, groundY, w, h, fill);
            ink.setStrokeWidth(2f * u);
            canvas.drawLine(0f, groundY, w, groundY, ink);
            // Halved count terrain tick blocks (5 instead of 11)
            fill.setColor(SlingShotStyle.darken(SlingShotStyle.SCENE_NEAR, 0.22f));
            for (int i = 0; i < 6; i++) {
                tmpRect.set(i * 18f * u, groundY + 3f * u, i * 18f * u + 8f * u, groundY + 6f * u);
                canvas.drawRect(tmpRect, fill);
            }
            for (int i = 0; i < bodies.size(); i++) {
                drawBody(canvas, bodies.get(i));
            }
            drawSling(canvas);
            if (aiming) {
                drawAimGuide(canvas);
            }
            float bx = flying ? shotX : (aiming ? aimX : slingX);
            float by = flying ? shotY : (aiming ? aimY : slingY - 2f * u);
            fill.setColor(SlingShotStyle.HERO_COLOR);
            tmpRect.set(bx - shotR, by - shotR, bx + shotR, by + shotR);
            canvas.drawRect(tmpRect, fill);
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.TEXT_LIGHT, 140));
            canvas.drawRect(bx - shotR + 1.2f * u, by - shotR + 1.2f * u, bx + shotR - 1.2f * u, by - shotR * 0.3f, fill);
            ink.setStrokeWidth(inkFor(shotR * 2f));
            canvas.drawRect(tmpRect, ink);
            drawEyes(canvas, bx + shotR * 0.15f, by - shotR * 0.08f, shotR * 0.28f, 0f, 0f, false);
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                fill.setColor(i < lives ? SlingShotStyle.DANGER_COLOR
                    : SlingShotStyle.withAlpha(SlingShotStyle.INK_TEXT_DARK, 90));
                drawHeart(canvas, 7f * u + i * 9f * u, 24f * u, 3.4f * u);
            }
            for (int i = 0; i < ammo; i++) {
                fill.setColor(SlingShotStyle.HERO_COLOR);
                tmpRect.set(w - 11f * u - i * 8f * u, 21.2f * u, w - 5.4f * u - i * 8f * u, 26.8f * u);
                canvas.drawRect(tmpRect, fill);
                ink.setStrokeWidth(1.2f * u);
                canvas.drawRect(tmpRect, ink);
            }
            text.setTypeface(SlingShotStyle.DISPLAY);
            text.setTextAlign(Paint.Align.CENTER);
            drawOutlinedText(canvas, "LEVEL " + levelNumber, w / 2f, 25f * u, 4.6f * u,
                SlingShotStyle.TEXT_LIGHT);
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(SlingShotStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 12f * u, 26f * u);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19f * u);
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.INK_TEXT_DARK, 180));
            canvas.drawRect(tmpRect, fill);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawRect(tmpRect, ink);
            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, SlingShotStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.INK_TEXT_DARK, 75));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    SlingShotStyle.BUTTON_COLOR);
                text.setTypeface(SlingShotStyle.BODY);
                text.setColor(SlingShotStyle.TEXT_DARK);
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
                    SlingShotStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? SlingShotStyle.BONUS_COLOR : SlingShotStyle.DANGER_COLOR);
                text.setTypeface(SlingShotStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(SlingShotStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, SlingShotStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(SlingShotStyle.DISPLAY);
            text.setColor(SlingShotStyle.TEXT_DARK);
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
            float visorW = r * 3.2f;
            float visorH = r * 1.1f;
            tmpRect.set(cx - visorW / 2f, cy - visorH / 2f, cx + visorW / 2f, cy + visorH / 2f);
            fill.setColor(SlingShotStyle.INK_TEXT_DARK);
            canvas.drawRect(tmpRect, fill);
            if (dizzy) {
                ink.setStrokeWidth(r * 0.35f);
                canvas.drawLine(cx - visorW * 0.35f, cy, cx + visorW * 0.35f, cy, ink);
            } else {
                fill.setColor(SlingShotStyle.TEXT_LIGHT);
                canvas.drawRect(cx - visorW * 0.35f + lookX, cy - visorH * 0.25f,
                    cx + visorW * 0.35f + lookX, cy + visorH * 0.25f, fill);
            }
            ink.setStrokeWidth(r * 0.26f);
            canvas.drawRect(tmpRect, ink);
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            ink.setStrokeWidth(width * 0.14f);
            tmpPath.reset();
            float curve = width * 0.35f * (mood >= 0f ? 1f : -1f);
            float amount = Math.abs(mood) < 0.25f ? 0.25f : Math.abs(mood);
            tmpPath.moveTo(cx - width / 2f, cy);
            tmpPath.lineTo(cx, cy + curve * amount);
            tmpPath.lineTo(cx + width / 2f, cy);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawCloud(Canvas canvas, float cx, float cy, float r) {
            tmpRect.set(cx - r, cy - r * 0.35f, cx + r, cy + r * 0.35f);
            canvas.drawRect(tmpRect, fill);
        }

        private void drawStarShape(Canvas canvas, float cx, float cy, float r, float rotation,
                                   boolean outline) {
            tmpPath.reset();
            tmpPath.moveTo(cx, cy - r);
            tmpPath.lineTo(cx + r, cy);
            tmpPath.lineTo(cx, cy + r);
            tmpPath.lineTo(cx - r, cy);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            if (outline) {
                ink.setStrokeWidth(r * 0.26f);
                canvas.drawPath(tmpPath, ink);
            }
        }

        private void drawHeart(Canvas canvas, float cx, float cy, float r) {
            tmpPath.reset();
            tmpPath.moveTo(cx, cy - r);
            tmpPath.lineTo(cx + r, cy);
            tmpPath.lineTo(cx, cy + r);
            tmpPath.lineTo(cx - r, cy);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(r * 0.32f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            // Mega-simple: shadows zeroed
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            tmpRect.set(left, top, right, bottom);
            fill.setColor(color);
            canvas.drawRect(tmpRect, fill);
            fill.setColor(SlingShotStyle.withAlpha(SlingShotStyle.TEXT_LIGHT, 80));
            canvas.drawRect(left + 1.4f * u, top + 1.4f * u, right - 1.4f * u, top + 3.2f * u, fill);
            ink.setStrokeWidth(inkFor(Math.min(right - left, bottom - top)));
            canvas.drawRect(tmpRect, ink);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.12f;
            if (width < 0.8f * u) width = 0.8f * u;
            if (width > 2.0f * u) width = 2.0f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(SlingShotStyle.PANEL_BG);
            canvas.drawRect(tmpRect, fill);
            ink.setStrokeWidth(2f * u);
            canvas.drawRect(tmpRect, ink);
            ink.setStrokeWidth(0.8f * u);
            canvas.drawRect(tmpRect.left + 2f * u, tmpRect.top + 2f * u, tmpRect.right - 2f * u, tmpRect.bottom - 2f * u, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? SlingShotStyle.BUTTON_COLOR : SlingShotStyle.PANEL_BG);
            canvas.drawRect(tmpRect, fill);
            ink.setStrokeWidth(1.8f * u);
            canvas.drawRect(tmpRect, ink);

            int contentColor = b.primary ? SlingShotStyle.TEXT_LIGHT : SlingShotStyle.TEXT_DARK;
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
            text.setTypeface(SlingShotStyle.DISPLAY);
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
            fill.setColor(selected ? SlingShotStyle.BUTTON_COLOR
                : SlingShotStyle.darken(SlingShotStyle.PANEL_BG, 0.08f));
            canvas.drawRect(tmpRect, fill);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawRect(tmpRect, ink);
            text.setTypeface(SlingShotStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? SlingShotStyle.TEXT_LIGHT : SlingShotStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(SlingShotStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            text.setColor(SlingShotStyle.withAlpha(SlingShotStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        if (!flying && ammo > 0) {
                            aiming = true;
                            aimX = x;
                            aimY = y;
                        }
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (state == STATE_PLAY) {
                        if (aiming) {
                            float dx = x - slingX;
                            float dy = y - slingY;
                            float len = (float) Math.sqrt(dx * dx + dy * dy);
                            if (len > maxDrag) {
                                dx = dx / len * maxDrag;
                                dy = dy / len * maxDrag;
                            }
                            aimX = slingX + dx;
                            aimY = slingY + dy;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state == STATE_PLAY && !pauseButton.hit(x, y)) {
                        if (aiming) {
                            aiming = false;
                            launch();
                        }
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
            int actualCount = Math.max(1, count / 2);
            for (int i = 0; i < actualCount; i++) {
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
                fill.setColor(SlingShotStyle.withAlpha(p.color, (int) (255f * t)));
                float sz = p.size * (0.5f + t * 0.5f);
                canvas.drawRect(p.x - sz, p.y - sz, p.x + sz, p.y + sz, fill);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    SlingShotStyle.withAlpha(SlingShotStyle.BONUS_COLOR, (int) (255 * t.life)));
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

    private static class Body {
        float x, y, width, height, vx, vy, flash;
        int hp, maxHp;
        boolean alive = true;
        boolean enemy;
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
