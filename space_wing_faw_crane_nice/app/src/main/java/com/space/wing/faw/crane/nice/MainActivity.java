package com.space.wing.faw.crane.nice;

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
 * SPACE WING - Waves, power-ups, boss fights.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * SpaceWingStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "SPACE WING";
    private static final String GAME_TAGLINE = "Waves, power-ups, boss fights";
    private static final String PREFS_NAME = "space_wing_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int START_LIVES = 3;
    private static final int POWER_SPREAD = 0;
    private static final int POWER_RAPID = 1;
    private static final int POWER_SHIELD = 2;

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
        private float shipX, shipY, shipR, targetX, targetY, fireTimer, starScroll;
        private int lives, wave, weapon, shield;
        private float weaponTimer, waveTimer, bossFlash;
        private boolean steering, bossActive;
        private final List<Foe> foes = new ArrayList<Foe>();
        private final List<Shot> shots = new ArrayList<Shot>();
        private final List<Drop> drops = new ArrayList<Drop>();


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
                SpaceWingStyle.SKY_TOP, SpaceWingStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(SpaceWingStyle.INK_TEXT_DARK);
            shipR = 6.4f * u;
            shipY = h * 0.78f;
            targetY = shipY;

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
            foes.clear();
            shots.clear();
            drops.clear();
            lives = START_LIVES;
            wave = 0;
            weapon = 0;
            shield = 0;
            weaponTimer = 0f;
            bossActive = false;
            bossFlash = 0f;
            shipX = w / 2f;
            targetX = w / 2f;
            shipY = h * 0.78f;
            targetY = shipY;
            fireTimer = 0f;
            waveTimer = 1.2f;
            steering = false;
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
        private float foeSpeed() {
            float ramp = 1f + Math.min(wave, 20) * 0.04f;
            if (difficulty == 0) return 13f * u * ramp;
            if (difficulty == 2) return 22f * u * ramp;
            return 17f * u * ramp;
        }

        /**
         * Enemy shots are deliberately slower than the ship can slide, so every bullet
         * is dodgeable; difficulty raises the rate of fire, never the unavoidable speed.
         */
        private float foeShotSpeed() {
            return 46f * u;
        }

        private float foeFireChance() {
            if (difficulty == 0) return 0.18f;
            if (difficulty == 2) return 0.55f;
            return 0.34f;
        }

        private float fireInterval() {
            float base = weapon == POWER_RAPID && weaponTimer > 0f ? 0.12f : 0.22f;
            return base;
        }

        private int foeHp() {
            return 1 + Math.min(2, wave / 6) + (difficulty == 2 ? 1 : 0);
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
            starScroll = (starScroll + 26f * u * dt) % h;
            if (weaponTimer > 0f) {
                weaponTimer -= dt;
            }
            bossFlash *= 0.9f;

            shipX += (targetX - shipX) * 13f * dt;
            shipY += (targetY - shipY) * 13f * dt;
            if (shipX < shipR) shipX = shipR;
            if (shipX > w - shipR) shipX = w - shipR;
            if (shipY < h * 0.45f) shipY = h * 0.45f;
            if (shipY > h - shipR * 2f) shipY = h - shipR * 2f;

            fireTimer -= dt;
            if (fireTimer <= 0f) {
                fireTimer = fireInterval();
                firePlayer();
            }

            if (foes.isEmpty()) {
                waveTimer -= dt;
                if (waveTimer <= 0f) {
                    spawnWave();
                }
            }

            for (int i = foes.size() - 1; i >= 0; i--) {
                Foe f = foes.get(i);
                f.phase += dt;
                if (f.boss) {
                    f.x = w / 2f + (float) Math.sin(f.phase * 0.8f) * w * 0.32f;
                    f.y = Math.min(h * 0.22f, f.y + foeSpeed() * 0.4f * dt);
                    f.fireTimer -= dt;
                    if (f.fireTimer <= 0f) {
                        f.fireTimer = 0.55f;
                        for (int k = -2; k <= 2; k++) {
                            addShot(f.x + k * 4f * u, f.y + f.radius, k * 14f * u, foeShotSpeed(), false);
                        }
                        sfx.play(soundOn, Sfx.POP, 0.7f);
                    }
                } else {
                    f.y += foeSpeed() * dt;
                    f.x = f.baseX + (float) Math.sin(f.phase * 1.6f + f.wobble) * f.sway;
                    f.fireTimer -= dt;
                    if (f.fireTimer <= 0f) {
                        f.fireTimer = 1.1f + random.nextFloat();
                        if (random.nextFloat() < foeFireChance()) {
                            addShot(f.x, f.y + f.radius, 0f, foeShotSpeed(), false);
                        }
                    }
                    if (f.y - f.radius > h) {
                        foes.remove(i);
                        continue;
                    }
                }
                float dx = f.x - shipX;
                float dy = f.y - shipY;
                float reach = f.radius + shipR * 0.7f;
                if (dx * dx + dy * dy < reach * reach) {
                    hurtPlayer();
                    if (!f.boss) {
                        killFoe(i, false);
                    }
                    if (state != STATE_PLAY) {
                        return;
                    }
                }
            }

            for (int i = shots.size() - 1; i >= 0; i--) {
                Shot s = shots.get(i);
                s.x += s.vx * dt;
                s.y += s.vy * dt;
                if (s.y < -4f * u || s.y > h + 4f * u || s.x < -4f * u || s.x > w + 4f * u) {
                    shots.remove(i);
                    continue;
                }
                if (s.fromPlayer) {
                    for (int j = foes.size() - 1; j >= 0; j--) {
                        Foe f = foes.get(j);
                        float dx = f.x - s.x;
                        float dy = f.y - s.y;
                        if (dx * dx + dy * dy > f.radius * f.radius) {
                            continue;
                        }
                        shots.remove(i);
                        f.hp--;
                        f.flash = 1f;
                        burst(s.x, s.y, SpaceWingStyle.BONUS_COLOR, 5);
                        if (f.hp <= 0) {
                            killFoe(j, true);
                        }
                        break;
                    }
                } else {
                    float dx = shipX - s.x;
                    float dy = shipY - s.y;
                    if (dx * dx + dy * dy < shipR * shipR * 0.55f) {
                        shots.remove(i);
                        hurtPlayer();
                        if (state != STATE_PLAY) {
                            return;
                        }
                    }
                }
            }

            for (int i = drops.size() - 1; i >= 0; i--) {
                Drop d = drops.get(i);
                d.y += 28f * u * dt;
                d.spin += dt * 3f;
                if (d.y > h + 4f * u) {
                    drops.remove(i);
                    continue;
                }
                float dx = d.x - shipX;
                float dy = d.y - shipY;
                if (dx * dx + dy * dy < (shipR + 4f * u) * (shipR + 4f * u)) {
                    drops.remove(i);
                    applyPower(d.kind);
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            starScroll = (starScroll + 14f * u * dt) % h;
            shipX = w / 2f + (float) Math.sin(clock * 1.2f) * 14f * u;
        }

        private void firePlayer() {
            boolean spread = weapon == POWER_SPREAD && weaponTimer > 0f;
            addShot(shipX, shipY - shipR, 0f, -120f * u, true);
            if (spread) {
                addShot(shipX, shipY - shipR * 0.6f, -46f * u, -110f * u, true);
                addShot(shipX, shipY - shipR * 0.6f, 46f * u, -110f * u, true);
            }
        }

        private void addShot(float x, float y, float vx, float vy, boolean fromPlayer) {
            Shot s = new Shot();
            s.x = x;
            s.y = y;
            s.vx = vx;
            s.vy = vy;
            s.fromPlayer = fromPlayer;
            shots.add(s);
        }

        private void spawnWave() {
            wave++;
            waveTimer = 1.4f;
            bossActive = wave % 5 == 0;
            if (bossActive) {
                Foe boss = new Foe();
                boss.boss = true;
                boss.x = w / 2f;
                boss.baseX = w / 2f;
                boss.y = -14f * u;
                boss.radius = 16f * u;
                boss.hp = 26 + wave * 4;
                boss.maxHp = boss.hp;
                boss.fireTimer = 1.2f;
                foes.add(boss);
                popText(w / 2f, h * 0.3f, "BOSS");
                sfx.play(soundOn, Sfx.FAIL, 1.4f);
                return;
            }
            int pattern = wave % 3;
            int count = 5 + Math.min(4, wave / 2);
            for (int i = 0; i < count; i++) {
                Foe f = new Foe();
                f.radius = 5.4f * u;
                f.hp = foeHp();
                f.maxHp = f.hp;
                f.fireTimer = 0.8f + random.nextFloat();
                f.wobble = i * 0.6f;
                if (pattern == 0) {
                    f.baseX = w * (0.15f + 0.7f * i / Math.max(1, count - 1));
                    f.y = -6f * u - (i % 2) * 8f * u;
                    f.sway = 5f * u;
                } else if (pattern == 1) {
                    f.baseX = w / 2f + (i - count / 2f) * 9f * u;
                    f.y = -6f * u - Math.abs(i - count / 2f) * 7f * u;
                    f.sway = 3f * u;
                } else {
                    f.baseX = w * 0.5f;
                    f.y = -6f * u - i * 11f * u;
                    f.sway = w * 0.3f;
                }
                f.x = f.baseX;
                foes.add(f);
            }
            popText(w / 2f, h * 0.28f, "WAVE " + wave);
            sfx.play(soundOn, Sfx.CLICK, 0.8f);
        }

        private void killFoe(int index, boolean byShot) {
            Foe f = foes.get(index);
            burst(f.x, f.y, f.boss ? SpaceWingStyle.DANGER_COLOR : SpaceWingStyle.PROP_COLOR,
                f.boss ? 40 : 14);
            foes.remove(index);
            if (byShot) {
                score += f.boss ? 500 : 25;
                popText(f.x, f.y, f.boss ? "+500" : "+25");
            }
            sfx.play(soundOn, f.boss ? Sfx.POWER : Sfx.POP, f.boss ? 1f : 1.1f);
            if (f.boss) {
                bossActive = false;
                dropPower(f.x, f.y, POWER_SHIELD);
                return;
            }
            if (random.nextFloat() < 0.14f) {
                dropPower(f.x, f.y, random.nextInt(3));
            }
        }

        private void dropPower(float x, float y, int kind) {
            Drop d = new Drop();
            d.x = x;
            d.y = y;
            d.kind = kind;
            drops.add(d);
        }

        private void applyPower(int kind) {
            if (kind == POWER_SHIELD) {
                shield = 1;
                popText(shipX, shipY - 10f * u, "SHIELD");
            } else {
                weapon = kind;
                weaponTimer = 9f;
                popText(shipX, shipY - 10f * u, kind == POWER_SPREAD ? "SPREAD" : "RAPID");
            }
            sfx.play(soundOn, Sfx.POWER, 1.2f);
        }

        private void hurtPlayer() {
            if (shield > 0) {
                shield = 0;
                shake = 2.6f * u;
                burst(shipX, shipY, SpaceWingStyle.HERO_SHADE, 18);
                sfx.play(soundOn, Sfx.HIT, 1.3f);
                return;
            }
            lives--;
            shake = 4.4f * u;
            weapon = 0;
            weaponTimer = 0f;
            burst(shipX, shipY, SpaceWingStyle.DANGER_COLOR, 26);
            sfx.play(soundOn, Sfx.HIT);
            if (lives <= 0) {
                endGame();
            }
        }

        // --- game specific drawing ---
        private void drawShip(Canvas canvas) {
            canvas.save();
            canvas.translate(shipX, shipY);
            float tilt = (targetX - shipX) / (16f * u);
            if (tilt > 1f) tilt = 1f;
            if (tilt < -1f) tilt = -1f;
            canvas.rotate(tilt * 10f);

            // Dual vapor thruster plumes
            fill.setColor(SpaceWingStyle.BONUS_COLOR);
            for (int side = -1; side <= 1; side += 2) {
                float tx = side * shipR * 0.35f;
                tmpPath.reset();
                tmpPath.moveTo(tx - shipR * 0.18f, shipR * 0.65f);
                tmpPath.lineTo(tx, shipR * (1.25f + 0.25f * (float) Math.sin(clock * 28f + side)));
                tmpPath.lineTo(tx + shipR * 0.18f, shipR * 0.65f);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
            }

            // Swept wings (sunset-vapor streamlined stadium shape)
            fill.setColor(SpaceWingStyle.HERO_SHADE);
            tmpPath.reset();
            tmpPath.moveTo(-shipR * 1.15f, shipR * 0.6f);
            tmpPath.quadTo(-shipR * 0.6f, -shipR * 0.1f, -shipR * 0.25f, shipR * 0.65f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            tmpPath.reset();
            tmpPath.moveTo(shipR * 1.15f, shipR * 0.6f);
            tmpPath.quadTo(shipR * 0.6f, -shipR * 0.1f, shipR * 0.25f, shipR * 0.65f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(inkFor(shipR));
            canvas.drawPath(tmpPath, ink);

            // Fuselage body (curved aerodynamic fuselage)
            fill.setColor(SpaceWingStyle.HERO_COLOR);
            tmpPath.reset();
            tmpPath.moveTo(0f, -shipR * 1.25f);
            tmpPath.quadTo(shipR * 0.75f, shipR * 0.15f, shipR * 0.4f, shipR * 0.72f);
            tmpPath.lineTo(-shipR * 0.4f, shipR * 0.72f);
            tmpPath.quadTo(-shipR * 0.75f, shipR * 0.15f, 0f, -shipR * 1.25f);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(inkFor(shipR * 1.6f));
            canvas.drawPath(tmpPath, ink);

            // Cockpit dome (stadium capsule visor with gloss highlight streak)
            tmpRect.set(-shipR * 0.28f, -shipR * 0.55f, shipR * 0.28f, 0f);
            fill.setColor(SpaceWingStyle.TEXT_LIGHT);
            canvas.drawRoundRect(tmpRect, shipR * 0.28f, shipR * 0.28f, fill);
            fill.setColor(SpaceWingStyle.INK_TEXT_DARK);
            canvas.drawRoundRect(tmpRect, shipR * 0.28f, shipR * 0.28f, fill);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 180));
            canvas.drawCircle(-shipR * 0.08f, -shipR * 0.35f, shipR * 0.1f, fill);
            ink.setStrokeWidth(inkFor(shipR * 0.6f));
            canvas.drawRoundRect(tmpRect, shipR * 0.28f, shipR * 0.28f, ink);

            canvas.restore();
            if (shield > 0) {
                fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.PROP_ALT,
                    (int) (90 + 60 * Math.sin(clock * 8f))));
                canvas.drawCircle(shipX, shipY, shipR * 1.55f, fill);
            }
        }

        private void drawFoe(Canvas canvas, Foe f) {
            f.flash *= 0.85f;
            int body = f.boss ? SpaceWingStyle.DANGER_COLOR : SpaceWingStyle.PROP_COLOR;
            if (f.flash > 0.1f) {
                body = SpaceWingStyle.mix(body, SpaceWingStyle.TEXT_LIGHT, f.flash * 0.6f);
            }
            fill.setColor(body);
            tmpRect.set(f.x - f.radius, f.y - f.radius * 0.75f, f.x + f.radius, f.y + f.radius * 0.75f);
            canvas.drawRoundRect(tmpRect, f.radius * 0.75f, f.radius * 0.75f, fill);
            // Outrigger pods
            fill.setColor(SpaceWingStyle.PROP_ALT);
            canvas.drawCircle(f.x - f.radius * 0.72f, f.y + f.radius * 0.25f, f.radius * 0.26f, fill);
            canvas.drawCircle(f.x + f.radius * 0.72f, f.y + f.radius * 0.25f, f.radius * 0.26f, fill);
            ink.setStrokeWidth(inkFor(f.radius * 1.5f));
            canvas.drawRoundRect(tmpRect, f.radius * 0.75f, f.radius * 0.75f, ink);
            drawEyes(canvas, f.x, f.y - f.radius * 0.1f, f.radius * 0.22f, 0f, 0f, false);
            if (f.boss) {
                float barW = w * 0.5f;
                float ratio = Math.max(0f, (float) f.hp / f.maxHp);
                tmpRect.set(w / 2f - barW / 2f, 34f * u, w / 2f + barW / 2f, 38f * u);
                fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, 120));
                canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
                tmpRect.set(w / 2f - barW / 2f, 34f * u, w / 2f - barW / 2f + barW * ratio, 38f * u);
                fill.setColor(SpaceWingStyle.DANGER_COLOR);
                canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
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
            // Sunset vapor striped sun in background
            float sunCx = w * 0.76f;
            float sunCy = h * 0.22f;
            float sunR = 14f * u;
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.SCENE_FAR, 170));
            canvas.drawCircle(sunCx, sunCy, sunR, fill);
            // Sunset vapor scanline stripes cutting across sun
            fill.setColor(SpaceWingStyle.SKY_TOP);
            for (int i = 0; i < 4; i++) {
                float sy = sunCy + (i - 1) * 3.2f * u;
                canvas.drawRect(sunCx - sunR, sy, sunCx + sunR, sy + 1.2f * u, fill);
            }
            // Drifting dusk vapor dust motes
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 120));
            for (int i = 0; i < 22; i++) {
                float sx = (i * 41f % 100f) * u;
                float sy = ((i * 67f % 100f) * u + starScroll) % h;
                float twinkle = 0.5f + 0.5f * (float) Math.sin(clock * 2f + i);
                canvas.drawCircle(sx, sy, 0.7f * u * twinkle + 0.3f * u, fill);
            }
            // Distant dusk orb
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.SCENE_NEAR, 110));
            canvas.drawCircle(w * 0.22f, h * 0.44f, 8f * u, fill);
        }

        private void drawWorld(Canvas canvas) {
            for (int i = 0; i < shots.size(); i++) {
                Shot s = shots.get(i);
                fill.setColor(SpaceWingStyle.withAlpha(s.fromPlayer ? SpaceWingStyle.BONUS_COLOR : SpaceWingStyle.DANGER_COLOR, 80));
                tmpRect.set(s.x - 2.2f * u, s.y - 4.2f * u, s.x + 2.2f * u, s.y + 4.2f * u);
                canvas.drawRoundRect(tmpRect, 2.2f * u, 2.2f * u, fill);
                fill.setColor(s.fromPlayer ? SpaceWingStyle.BONUS_COLOR : SpaceWingStyle.DANGER_COLOR);
                tmpRect.set(s.x - 1.2f * u, s.y - 3.2f * u, s.x + 1.2f * u, s.y + 3.2f * u);
                canvas.drawRoundRect(tmpRect, 1.2f * u, 1.2f * u, fill);
            }
            for (int i = 0; i < drops.size(); i++) {
                Drop d = drops.get(i);
                int color = d.kind == POWER_SHIELD ? SpaceWingStyle.PROP_ALT
                    : d.kind == POWER_SPREAD ? SpaceWingStyle.BONUS_COLOR : SpaceWingStyle.HERO_COLOR;
                fill.setColor(SpaceWingStyle.withAlpha(color, 90));
                canvas.drawCircle(d.x, d.y, 4.8f * u, fill);
                fill.setColor(color);
                drawStarShape(canvas, d.x, d.y, 3.8f * u, d.spin, true);
            }
            for (int i = 0; i < foes.size(); i++) {
                drawFoe(canvas, foes.get(i));
            }
            drawShip(canvas);
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                fill.setColor(i < lives ? SpaceWingStyle.DANGER_COLOR
                    : SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, 90));
                drawHeart(canvas, 7f * u + i * 9f * u, 24f * u, 3.4f * u);
            }
            text.setTypeface(SpaceWingStyle.DISPLAY);
            text.setTextAlign(Paint.Align.RIGHT);
            drawOutlinedText(canvas, "WAVE " + wave, w - 8f * u, 25f * u, 4.6f * u,
                SpaceWingStyle.TEXT_LIGHT);
            if (weaponTimer > 0f) {
                text.setTextAlign(Paint.Align.CENTER);
                drawOutlinedText(canvas, weapon == POWER_SPREAD ? "SPREAD" : "RAPID",
                    w / 2f, 25f * u, 4.2f * u, SpaceWingStyle.BONUS_COLOR);
            }
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(SpaceWingStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19f * u);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, 140));
            canvas.drawRoundRect(tmpRect, 7.75f * u, 7.75f * u, fill);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 50));
            canvas.drawRoundRect(tmpRect.left + 2f * u, tmpRect.top + 1.5f * u,
                tmpRect.right - 2f * u, tmpRect.top + 5f * u, 3f * u, 3f * u, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawRoundRect(tmpRect, 7.75f * u, 7.75f * u, ink);
            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, SpaceWingStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    SpaceWingStyle.BUTTON_COLOR);
                text.setTypeface(SpaceWingStyle.BODY);
                text.setColor(SpaceWingStyle.TEXT_DARK);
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
                    SpaceWingStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? SpaceWingStyle.BONUS_COLOR : SpaceWingStyle.DANGER_COLOR);
                text.setTypeface(SpaceWingStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(SpaceWingStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, SpaceWingStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(SpaceWingStyle.DISPLAY);
            text.setColor(SpaceWingStyle.TEXT_DARK);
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
                fill.setColor(SpaceWingStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.22f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.26f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(SpaceWingStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(SpaceWingStyle.TEXT_LIGHT);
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
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            tmpRect.set(left, top + 1.2f * u, right, bottom + 1.2f * u);
            fill.setColor(SpaceWingStyle.darken(color, 0.3f));
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            tmpRect.set(left, top, right, bottom);
            fill.setColor(color);
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 70));
            tmpRect.set(left + radius * 0.5f, top + radius * 0.4f, right - radius * 0.5f,
                top + (bottom - top) * 0.38f);
            canvas.drawRoundRect(tmpRect, radius * 0.6f, radius * 0.6f, fill);
            tmpRect.set(left, top, right, bottom);
            ink.setStrokeWidth(inkFor(Math.min(right - left, bottom - top)));
            canvas.drawRoundRect(tmpRect, radius, radius, ink);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.13f;
            if (width < 0.7f * u) width = 0.7f * u;
            if (width > 1.9f * u) width = 1.9f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 7f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(SpaceWingStyle.darken(SpaceWingStyle.PANEL_BG, 0.18f));
            tmpRect.offset(0f, 2f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            tmpRect.offset(0f, -2f * u);
            fill.setColor(SpaceWingStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 65));
            canvas.drawRoundRect(tmpRect.left + 3f * u, tmpRect.top + 2f * u,
                tmpRect.right - 3f * u, tmpRect.top + 8f * u, 4f * u, 4f * u, fill);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            float r = b.height * 0.5f;
            tmpRect.set(b.x, b.y + 2f * u, b.x + b.width, b.y + b.height + 2f * u);
            fill.setColor(SpaceWingStyle.darken(
                b.primary ? SpaceWingStyle.BUTTON_COLOR : SpaceWingStyle.PANEL_BG, 0.28f));
            canvas.drawRoundRect(tmpRect, r, r, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? SpaceWingStyle.BUTTON_COLOR : SpaceWingStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, r, r, fill);
            fill.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.TEXT_LIGHT, 55));
            canvas.drawRoundRect(b.x + 2f * u, b.y + press + 1.2f * u,
                b.x + b.width - 2f * u, b.y + press + b.height * 0.45f, r * 0.7f, r * 0.7f, fill);
            ink.setStrokeWidth(1.5f * u);
            canvas.drawRoundRect(tmpRect, r, r, ink);

            int contentColor = b.primary ? SpaceWingStyle.TEXT_LIGHT : SpaceWingStyle.TEXT_DARK;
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
            text.setTypeface(SpaceWingStyle.DISPLAY);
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
            float r = b.height * 0.5f;
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? SpaceWingStyle.BUTTON_COLOR
                : SpaceWingStyle.darken(SpaceWingStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, r, r, fill);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawRoundRect(tmpRect, r, r, ink);
            text.setTypeface(SpaceWingStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? SpaceWingStyle.TEXT_LIGHT : SpaceWingStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(SpaceWingStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            text.setColor(SpaceWingStyle.withAlpha(SpaceWingStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        steering = true;
                        targetX = x;
                        targetY = y;
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (state == STATE_PLAY) {
                        if (steering) {
                            targetX = x;
                            targetY = y;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state == STATE_PLAY && !pauseButton.hit(x, y)) {
                        steering = false;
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
            // burst-trails: 1 expanding ring per event
            Particle ring = new Particle();
            ring.x = x;
            ring.y = y;
            ring.life = 0.45f;
            ring.maxLife = 0.45f;
            ring.size = -2.5f * u;
            ring.color = color;
            particles.add(ring);

            // burst-trails: count x2
            int actualCount = count * 2;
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
                if (p.size < 0f) {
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
                if (p.size < 0f) {
                    float ringR = (-p.size) + (1f - t) * 16f * u;
                    ink.setColor(SpaceWingStyle.withAlpha(p.color, (int) (200f * t)));
                    ink.setStrokeWidth(1.8f * u * t);
                    canvas.drawCircle(p.x, p.y, ringR, ink);
                } else {
                    fill.setColor(SpaceWingStyle.withAlpha(p.color, (int) (60f * t)));
                    canvas.drawCircle(p.x - p.vx * 0.05f, p.y - p.vy * 0.05f, p.size * (0.28f + t * 0.28f), fill);
                    fill.setColor(SpaceWingStyle.withAlpha(p.color, (int) (120f * t)));
                    canvas.drawCircle(p.x - p.vx * 0.025f, p.y - p.vy * 0.025f, p.size * (0.38f + t * 0.38f), fill);
                    fill.setColor(SpaceWingStyle.withAlpha(p.color, (int) (255f * t)));
                    canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), fill);
                }
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    SpaceWingStyle.withAlpha(SpaceWingStyle.BONUS_COLOR, (int) (255 * t.life)));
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

    private static class Foe {
        float x, y, baseX, radius, phase, sway, wobble, fireTimer, flash;
        int hp, maxHp;
        boolean boss;
    }

    private static class Shot {
        float x, y, vx, vy;
        boolean fromPlayer;
    }

    private static class Drop {
        float x, y, spin;
        int kind;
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
