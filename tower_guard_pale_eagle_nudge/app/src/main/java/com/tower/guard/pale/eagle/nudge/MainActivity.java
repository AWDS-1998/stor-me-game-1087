package com.tower.guard.pale.eagle.nudge;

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
 * TOWER GUARD - Build, upgrade, hold the line.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * TowerGuardStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "TOWER GUARD";
    private static final String GAME_TAGLINE = "Build, upgrade, hold the line";
    private static final String PREFS_NAME = "tower_guard_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int START_LIVES = 12;
    private static final int TOWER_ARROW = 0;
    private static final int TOWER_CANNON = 1;
    private static final int TOWER_FROST = 2;
    private static final int[] TOWER_COST = {40, 70, 55};

    /** Path and build slots in normalised screen space (x, y). */
    private static final float[][] PATH_N = {
        {-0.06f, 0.20f}, {0.74f, 0.20f}, {0.74f, 0.42f}, {0.20f, 0.42f},
        {0.20f, 0.63f}, {0.86f, 0.63f}, {0.86f, 0.82f}, {1.06f, 0.82f}
    };
    private static final float[][] SLOT_N = {
        {0.16f, 0.31f}, {0.46f, 0.31f}, {0.88f, 0.31f},
        {0.08f, 0.53f}, {0.46f, 0.53f}, {0.68f, 0.53f},
        {0.34f, 0.74f}, {0.64f, 0.74f}
    };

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
        private final float[][] path = new float[PATH_N.length][2];
        private final Slot[] slots = new Slot[SLOT_N.length];
        private final List<Creep> creeps = new ArrayList<Creep>();
        private final List<Bolt> bolts = new ArrayList<Bolt>();
        private float pathLength, laneWidth, barTop;
        private int gold, lives, wave, pending, selectedTower;
        private float spawnTimer, waveTimer;
        private boolean waveRunning;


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
                TowerGuardStyle.SKY_TOP, TowerGuardStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(TowerGuardStyle.INK_TEXT_DARK);
            laneWidth = 8.5f * u;
            barTop = h - 21f * u;
            pathLength = 0f;
            for (int i = 0; i < PATH_N.length; i++) {
                path[i][0] = PATH_N[i][0] * w;
                path[i][1] = PATH_N[i][1] * h;
                if (i > 0) {
                    pathLength += distance(path[i - 1], path[i]);
                }
            }
            for (int i = 0; i < SLOT_N.length; i++) {
                if (slots[i] == null) {
                    slots[i] = new Slot();
                }
                slots[i].x = SLOT_N[i][0] * w;
                slots[i].y = SLOT_N[i][1] * h;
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
            creeps.clear();
            bolts.clear();
            for (int i = 0; i < slots.length; i++) {
                slots[i].kind = -1;
                slots[i].level = 0;
                slots[i].cooldown = 0f;
            }
            gold = 140;
            lives = START_LIVES;
            wave = 0;
            pending = 0;
            selectedTower = TOWER_ARROW;
            waveRunning = false;
            waveTimer = 4f;
            spawnTimer = 0f;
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
        /**
         * Wave budget: total hit points a wave carries. Tower damage per second is
         * known (see towerDps), so the curve below is kept under what six upgraded
         * towers can output - the player can always build a winning line.
         */
        private int creepHp() {
            float scale = difficulty == 0 ? 0.8f : difficulty == 2 ? 1.35f : 1f;
            return (int) ((18 + wave * 9) * Math.pow(1.06, wave) * scale);
        }

        private int creepCount() {
            return Math.min(18, 4 + wave);
        }

        private float creepSpeed() {
            float base = difficulty == 0 ? 0.045f : difficulty == 2 ? 0.075f : 0.058f;
            return pathLength * (base + Math.min(wave, 20) * 0.0009f);
        }

        private float towerDps(int kind, int level) {
            float factor = 1f + level * 0.75f;
            if (kind == TOWER_CANNON) return 26f * factor;
            if (kind == TOWER_FROST) return 10f * factor;
            return 18f * factor;
        }

        private float towerRange(int kind, int level) {
            float base = kind == TOWER_CANNON ? 20f : kind == TOWER_FROST ? 18f : 24f;
            return (base + level * 2.5f) * u;
        }

        private float towerInterval(int kind) {
            if (kind == TOWER_CANNON) return 1.05f;
            if (kind == TOWER_FROST) return 0.85f;
            return 0.5f;
        }

        private int upgradeCost(Slot s) {
            return (int) (TOWER_COST[s.kind] * (1.6f + s.level * 0.9f));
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
            if (!waveRunning) {
                waveTimer -= dt;
                if (waveTimer <= 0f) {
                    startWave();
                }
            } else if (pending > 0) {
                spawnTimer -= dt;
                if (spawnTimer <= 0f) {
                    spawnCreep();
                    spawnTimer = 0.65f;
                }
            } else if (creeps.isEmpty()) {
                waveRunning = false;
                waveTimer = 6f;
                int bonus = 30 + wave * 6;
                gold += bonus;
                score += wave * 40;
                popText(w / 2f, h * 0.36f, "WAVE CLEAR +" + bonus);
                sfx.play(soundOn, Sfx.POWER);
            }

            for (int i = creeps.size() - 1; i >= 0; i--) {
                Creep c = creeps.get(i);
                c.slow = Math.max(0f, c.slow - dt);
                float speed = creepSpeed() * (c.slow > 0f ? 0.55f : 1f);
                c.progress += speed * dt;
                if (c.progress >= pathLength) {
                    creeps.remove(i);
                    lives--;
                    shake = 3f * u;
                    sfx.play(soundOn, Sfx.HIT, 0.8f);
                    if (lives <= 0) {
                        endGame();
                        return;
                    }
                    continue;
                }
                positionOnPath(c.progress, c.point);
            }

            for (int i = 0; i < slots.length; i++) {
                Slot s = slots[i];
                if (s.kind < 0) {
                    continue;
                }
                s.cooldown -= dt;
                if (s.cooldown > 0f) {
                    continue;
                }
                Creep target = null;
                float best = -1f;
                float range = towerRange(s.kind, s.level);
                for (int j = 0; j < creeps.size(); j++) {
                    Creep c = creeps.get(j);
                    float dx = c.point[0] - s.x;
                    float dy = c.point[1] - s.y;
                    if (dx * dx + dy * dy > range * range) {
                        continue;
                    }
                    if (c.progress > best) {
                        best = c.progress;
                        target = c;
                    }
                }
                if (target == null) {
                    continue;
                }
                s.cooldown = towerInterval(s.kind);
                s.angle = (float) Math.atan2(target.point[1] - s.y, target.point[0] - s.x);
                Bolt b = new Bolt();
                b.x = s.x;
                b.y = s.y;
                b.target = target;
                b.kind = s.kind;
                b.damage = towerDps(s.kind, s.level) * towerInterval(s.kind);
                bolts.add(b);
                // only the slow cannon is audible; arrows and frost would stack up
                if (s.kind == TOWER_CANNON) {
                    sfx.play(soundOn, Sfx.POP, 0.8f);
                }
            }

            for (int i = bolts.size() - 1; i >= 0; i--) {
                Bolt b = bolts.get(i);
                if (b.target == null || !creeps.contains(b.target)) {
                    bolts.remove(i);
                    continue;
                }
                float dx = b.target.point[0] - b.x;
                float dy = b.target.point[1] - b.y;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float step = 150f * u * dt;
                if (dist <= step) {
                    applyHit(b);
                    bolts.remove(i);
                    continue;
                }
                b.x += dx / dist * step;
                b.y += dy / dist * step;
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] != null && slots[i].kind >= 0) {
                    slots[i].angle += dt;
                }
            }
        }

        private float distance(float[] a, float[] b) {
            float dx = b[0] - a[0];
            float dy = b[1] - a[1];
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private void positionOnPath(float travelled, float[] out) {
            float remaining = travelled;
            for (int i = 1; i < path.length; i++) {
                float segment = distance(path[i - 1], path[i]);
                if (remaining <= segment) {
                    float t = segment == 0f ? 0f : remaining / segment;
                    out[0] = path[i - 1][0] + (path[i][0] - path[i - 1][0]) * t;
                    out[1] = path[i - 1][1] + (path[i][1] - path[i - 1][1]) * t;
                    return;
                }
                remaining -= segment;
            }
            out[0] = path[path.length - 1][0];
            out[1] = path[path.length - 1][1];
        }

        private void startWave() {
            wave++;
            pending = creepCount();
            spawnTimer = 0f;
            waveRunning = true;
            popText(w / 2f, h * 0.3f, "WAVE " + wave);
            sfx.play(soundOn, Sfx.CLICK, 0.7f);
        }

        private void spawnCreep() {
            Creep c = new Creep();
            c.hp = creepHp();
            c.maxHp = c.hp;
            c.progress = 0f;
            c.kind = wave % 4 == 0 && pending == 1 ? 1 : 0;
            if (c.kind == 1) {
                c.hp *= 4;
                c.maxHp = c.hp;
            }
            positionOnPath(0f, c.point);
            creeps.add(c);
            pending--;
        }

        private void applyHit(Bolt b) {
            if (b.kind == TOWER_FROST) {
                b.target.slow = 1.4f;
            }
            hurtCreep(b.target, b.damage);
            burst(b.x, b.y, b.kind == TOWER_CANNON ? TowerGuardStyle.DANGER_COLOR
                : TowerGuardStyle.BONUS_COLOR, 6);
            if (b.kind != TOWER_CANNON) {
                return;
            }
            float splash = 11f * u;
            for (int i = 0; i < creeps.size(); i++) {
                Creep c = creeps.get(i);
                if (c == b.target) {
                    continue;
                }
                float dx = c.point[0] - b.x;
                float dy = c.point[1] - b.y;
                if (dx * dx + dy * dy < splash * splash) {
                    hurtCreep(c, b.damage * 0.5f);
                }
            }
        }

        private void hurtCreep(Creep c, float damage) {
            c.hp -= damage;
            c.flash = 1f;
            if (c.hp > 0) {
                return;
            }
            creeps.remove(c);
            int reward = 6 + wave + (c.kind == 1 ? 40 : 0);
            gold += reward;
            score += reward;
            burst(c.point[0], c.point[1], TowerGuardStyle.PROP_COLOR, c.kind == 1 ? 22 : 10);
            sfx.play(soundOn, Sfx.POP, c.kind == 1 ? 0.8f : 1.2f);
        }

        private void tapWorld(float x, float y) {
            if (y > barTop) {
                int index = (int) (x / (w / 4f));
                if (index >= 0 && index < 3) {
                    selectedTower = index;
                    sfx.play(soundOn, Sfx.CLICK, 1.2f);
                } else if (!waveRunning) {
                    gold += 10;
                    waveTimer = 0f;
                    popText(w / 2f, barTop - 6f * u, "EARLY +10");
                }
                return;
            }
            for (int i = 0; i < slots.length; i++) {
                Slot s = slots[i];
                float dx = x - s.x;
                float dy = y - s.y;
                if (dx * dx + dy * dy > (7f * u) * (7f * u)) {
                    continue;
                }
                if (s.kind < 0) {
                    int cost = TOWER_COST[selectedTower];
                    if (gold < cost) {
                        popText(s.x, s.y - 8f * u, "NO GOLD");
                        sfx.play(soundOn, Sfx.HIT, 0.7f);
                        return;
                    }
                    gold -= cost;
                    s.kind = selectedTower;
                    s.level = 0;
                    s.cooldown = 0f;
                    burst(s.x, s.y, TowerGuardStyle.BONUS_COLOR, 12);
                    sfx.play(soundOn, Sfx.POWER, 1.3f);
                    return;
                }
                int cost = upgradeCost(s);
                if (s.level >= 3) {
                    popText(s.x, s.y - 8f * u, "MAX");
                    return;
                }
                if (gold < cost) {
                    popText(s.x, s.y - 8f * u, "NEED " + cost);
                    sfx.play(soundOn, Sfx.HIT, 0.7f);
                    return;
                }
                gold -= cost;
                s.level++;
                burst(s.x, s.y, TowerGuardStyle.BONUS_COLOR, 16);
                popText(s.x, s.y - 8f * u, "LV " + (s.level + 1));
                sfx.play(soundOn, Sfx.POWER);
                return;
            }
        }

        private int towerColor(int kind) {
            if (kind == TOWER_CANNON) return TowerGuardStyle.DANGER_COLOR;
            if (kind == TOWER_FROST) return TowerGuardStyle.PROP_ALT;
            return TowerGuardStyle.HERO_COLOR;
        }

        // --- game specific drawing ---
        private void drawPath(Canvas canvas) {
            // Soft drop shadow under the path (ink-none depth)
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 50));
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(laneWidth + 1.6f * u);
            fill.setStrokeCap(Paint.Cap.ROUND);
            fill.setStrokeJoin(Paint.Join.ROUND);
            tmpPath.reset();
            tmpPath.moveTo(path[0][0], path[0][1] + 1.4f * u);
            for (int i = 1; i < path.length; i++) {
                tmpPath.lineTo(path[i][0], path[i][1] + 1.4f * u);
            }
            canvas.drawPath(tmpPath, fill);

            // Main path ribbon
            fill.setColor(TowerGuardStyle.SCENE_NEAR);
            fill.setStrokeWidth(laneWidth);
            tmpPath.reset();
            tmpPath.moveTo(path[0][0], path[0][1]);
            for (int i = 1; i < path.length; i++) {
                tmpPath.lineTo(path[i][0], path[i][1]);
            }
            canvas.drawPath(tmpPath, fill);

            // Inner cobblestone midline ribbon
            fill.setColor(TowerGuardStyle.darken(TowerGuardStyle.SCENE_NEAR, 0.22f));
            fill.setStrokeWidth(laneWidth * 0.22f);
            canvas.drawPath(tmpPath, fill);
            fill.setStyle(Paint.Style.FILL);
        }

        private void drawTowerSlot(Canvas canvas, Slot s) {
            if (s.kind < 0) {
                // Empty slot with soft shadow and crisp fill (zero ink)
                drawShadowEllipse(canvas, s.x, s.y + 1f * u, 5.2f * u, 2f * u);
                fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.TEXT_LIGHT, 80));
                canvas.drawCircle(s.x, s.y, 5.2f * u, fill);
                fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 100));
                tmpRect.set(s.x - 2.4f * u, s.y - 0.6f * u, s.x + 2.4f * u, s.y + 0.6f * u);
                canvas.drawRoundRect(tmpRect, 0.6f * u, 0.6f * u, fill);
                tmpRect.set(s.x - 0.6f * u, s.y - 2.4f * u, s.x + 0.6f * u, s.y + 2.4f * u);
                canvas.drawRoundRect(tmpRect, 0.6f * u, 0.6f * u, fill);
                return;
            }
            // Range indicator
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.TEXT_LIGHT, 30));
            canvas.drawCircle(s.x, s.y, towerRange(s.kind, s.level), fill);
            // Plinth shadow
            drawShadowEllipse(canvas, s.x, s.y + 5.5f * u, 5.6f * u, 2f * u);
            // Base pedestal (zero ink, value contrast)
            fill.setColor(TowerGuardStyle.SCENE_FAR);
            canvas.drawCircle(s.x, s.y, 5.4f * u, fill);
            fill.setColor(TowerGuardStyle.darken(TowerGuardStyle.SCENE_FAR, 0.2f));
            canvas.drawCircle(s.x, s.y + 1.2f * u, 4.4f * u, fill);

            // Rotating turret barrel
            canvas.save();
            canvas.translate(s.x, s.y);
            canvas.rotate((float) Math.toDegrees(s.angle));
            fill.setColor(TowerGuardStyle.darken(towerColor(s.kind), 0.25f));
            tmpRect.set(-1.8f * u, -1.8f * u, 7.4f * u, 2.6f * u);
            canvas.drawRoundRect(tmpRect, 1.4f * u, 1.4f * u, fill);
            fill.setColor(towerColor(s.kind));
            tmpRect.set(-1.8f * u, -2.2f * u, 7.4f * u, 1.8f * u);
            canvas.drawRoundRect(tmpRect, 1.4f * u, 1.4f * u, fill);
            canvas.restore();

            // Turret dome
            fill.setColor(towerColor(s.kind));
            canvas.drawCircle(s.x, s.y, 3.4f * u, fill);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.TEXT_LIGHT, 120));
            canvas.drawCircle(s.x - 0.8f * u, s.y - 0.8f * u, 1.4f * u, fill);
            for (int i = 0; i <= s.level; i++) {
                fill.setColor(TowerGuardStyle.BONUS_COLOR);
                canvas.drawCircle(s.x - 3f * u + i * 3f * u, s.y + 7.6f * u, 1.1f * u, fill);
            }
        }

        private void drawCreep(Canvas canvas, Creep c) {
            c.flash *= 0.85f;
            float r = c.kind == 1 ? 6.4f * u : 4.4f * u;
            int body = c.kind == 1 ? TowerGuardStyle.PROP_ALT : TowerGuardStyle.PROP_COLOR;
            if (c.flash > 0.1f) {
                body = TowerGuardStyle.mix(body, TowerGuardStyle.TEXT_LIGHT, c.flash * 0.6f);
            }
            if (c.slow > 0f) {
                body = TowerGuardStyle.mix(body, TowerGuardStyle.PROP_ALT, 0.45f);
            }
            // Soft drop shadow
            drawShadowEllipse(canvas, c.point[0], c.point[1] + r * 0.95f, r * 0.85f, r * 0.3f);
            fill.setColor(body);
            canvas.drawCircle(c.point[0], c.point[1], r, fill);
            // Highlight crescent
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.TEXT_LIGHT, 90));
            canvas.drawCircle(c.point[0] - r * 0.25f, c.point[1] - r * 0.25f, r * 0.35f, fill);
            drawEyes(canvas, c.point[0], c.point[1] - r * 0.08f, r * 0.22f, 0f, 0f, false);

            float ratio = Math.max(0f, c.hp / (float) c.maxHp);
            tmpRect.set(c.point[0] - r, c.point[1] - r * 1.8f, c.point[0] + r, c.point[1] - r * 1.3f);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 140));
            canvas.drawRoundRect(tmpRect, 0.6f * u, 0.6f * u, fill);
            tmpRect.set(c.point[0] - r, c.point[1] - r * 1.8f,
                c.point[0] - r + 2f * r * ratio, c.point[1] - r * 1.3f);
            fill.setColor(ratio > 0.5f ? TowerGuardStyle.BONUS_COLOR : TowerGuardStyle.DANGER_COLOR);
            canvas.drawRoundRect(tmpRect, 0.6f * u, 0.6f * u, fill);
        }

        private void drawBuildBar(Canvas canvas) {
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 140));
            canvas.drawRect(0f, barTop, w, h, fill);
            float cell = w / 4f;
            String[] names = {"ARROW", "CANNON", "FROST"};
            for (int i = 0; i < 3; i++) {
                float cx = cell * i + cell / 2f;
                boolean picked = selectedTower == i;
                // Soft shadow under cell
                fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 60));
                tmpRect.set(cell * i + 1.5f * u, barTop + 2.8f * u, cell * (i + 1) - 1.5f * u, h - 1.2f * u);
                canvas.drawRoundRect(tmpRect, 2.4f * u, 2.4f * u, fill);
                // Card fill (zero ink)
                fill.setColor(picked ? TowerGuardStyle.BUTTON_COLOR
                    : TowerGuardStyle.withAlpha(TowerGuardStyle.PANEL_BG, 210));
                tmpRect.set(cell * i + 1.5f * u, barTop + 2f * u, cell * (i + 1) - 1.5f * u, h - 2f * u);
                canvas.drawRoundRect(tmpRect, 2.4f * u, 2.4f * u, fill);
                fill.setColor(towerColor(i));
                canvas.drawCircle(cx, barTop + 6.5f * u, 2.8f * u, fill);
                text.setTypeface(TowerGuardStyle.DISPLAY);
                text.setTextSize(2.9f * u);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(picked ? TowerGuardStyle.TEXT_LIGHT : TowerGuardStyle.TEXT_DARK);
                canvas.drawText(names[i], cx, barTop + 13f * u, text);
                canvas.drawText(TOWER_COST[i] + "g", cx, barTop + 17.6f * u, text);
            }
            float cx = cell * 3f + cell / 2f;
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 60));
            tmpRect.set(cell * 3f + 1.5f * u, barTop + 2.8f * u, w - 1.5f * u, h - 1.2f * u);
            canvas.drawRoundRect(tmpRect, 2.4f * u, 2.4f * u, fill);
            fill.setColor(waveRunning ? TowerGuardStyle.withAlpha(TowerGuardStyle.PANEL_BG, 120)
                : TowerGuardStyle.BONUS_COLOR);
            tmpRect.set(cell * 3f + 1.5f * u, barTop + 2f * u, w - 1.5f * u, h - 2f * u);
            canvas.drawRoundRect(tmpRect, 2.4f * u, 2.4f * u, fill);
            text.setColor(TowerGuardStyle.TEXT_DARK);
            text.setTextSize(3f * u);
            canvas.drawText(waveRunning ? "WAVE" : "START", cx, barTop + 9f * u, text);
            canvas.drawText(waveRunning ? "" + wave : "EARLY", cx, barTop + 15f * u, text);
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
            // Bold graphic sun disc (SCENE_FAR)
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.SCENE_FAR, 140));
            canvas.drawCircle(w * 0.82f, h * 0.16f, 13f * u, fill);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.SCENE_FAR, 55));
            canvas.drawCircle(w * 0.82f, h * 0.16f, 19f * u, fill);

            // Bold graphic diagonal terrace slopes
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.SCENE_NEAR, 75));
            for (int i = 0; i < 4; i++) {
                tmpPath.reset();
                float yStart = h * (0.22f + i * 0.18f);
                tmpPath.moveTo(0f, yStart);
                tmpPath.lineTo(w, yStart - 12f * u);
                tmpPath.lineTo(w, yStart + 8f * u);
                tmpPath.lineTo(0f, yStart + 28f * u);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            drawPath(canvas);
            for (int i = 0; i < slots.length; i++) {
                drawTowerSlot(canvas, slots[i]);
            }
            for (int i = 0; i < creeps.size(); i++) {
                drawCreep(canvas, creeps.get(i));
            }
            for (int i = 0; i < bolts.size(); i++) {
                Bolt b = bolts.get(i);
                fill.setColor(b.kind == TOWER_CANNON ? TowerGuardStyle.DANGER_COLOR
                    : b.kind == TOWER_FROST ? TowerGuardStyle.PROP_ALT : TowerGuardStyle.BONUS_COLOR);
                canvas.drawCircle(b.x, b.y, b.kind == TOWER_CANNON ? 2.2f * u : 1.5f * u, fill);
            }
            drawBuildBar(canvas);
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            text.setTypeface(TowerGuardStyle.DISPLAY);
            text.setTextAlign(Paint.Align.LEFT);
            drawOutlinedText(canvas, gold + "g", 12f * u, 25f * u, 5f * u, TowerGuardStyle.BONUS_COLOR);
            text.setTextAlign(Paint.Align.RIGHT);
            drawOutlinedText(canvas, "LIVES " + lives, w - 12f * u, 25f * u, 5f * u,
                lives <= 3 ? TowerGuardStyle.DANGER_COLOR : TowerGuardStyle.TEXT_LIGHT);
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(TowerGuardStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 12f * u, 26f * u);
            // Soft drop shadow (ink-none)
            tmpRect.set(w / 2f - pillWidth / 2f, 4.3f * u, w / 2f + pillWidth / 2f, 19.8f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 60));
            canvas.drawRoundRect(tmpRect, 7.75f * u, 7.75f * u, fill);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 110));
            canvas.drawRoundRect(tmpRect, 7.75f * u, 7.75f * u, fill);
            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, TowerGuardStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    TowerGuardStyle.BUTTON_COLOR);
                text.setTypeface(TowerGuardStyle.BODY);
                text.setColor(TowerGuardStyle.TEXT_DARK);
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
                    TowerGuardStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? TowerGuardStyle.BONUS_COLOR : TowerGuardStyle.DANGER_COLOR);
                text.setTypeface(TowerGuardStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(TowerGuardStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, TowerGuardStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(TowerGuardStyle.DISPLAY);
            text.setColor(TowerGuardStyle.TEXT_DARK);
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
                fill.setColor(TowerGuardStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                if (dizzy) {
                    fill.setColor(TowerGuardStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex, cy, r * 0.45f, fill);
                } else {
                    fill.setColor(TowerGuardStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.5f, fill);
                    fill.setColor(TowerGuardStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.16f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            tmpPath.reset();
            float curve = width * 0.4f * (mood >= 0f ? 1f : -1f);
            float amount = Math.abs(mood) < 0.25f ? 0.25f : Math.abs(mood);
            tmpPath.moveTo(cx - width / 2f, cy);
            tmpPath.quadTo(cx, cy + curve * amount * 1.6f, cx + width / 2f, cy);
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
        }

        private void drawHeart(Canvas canvas, float cx, float cy, float r) {
            tmpPath.reset();
            tmpPath.moveTo(cx, cy + r);
            tmpPath.cubicTo(cx - r * 1.6f, cy - r * 0.2f, cx - r * 0.55f, cy - r * 1.3f, cx, cy - r * 0.45f);
            tmpPath.cubicTo(cx + r * 0.55f, cy - r * 1.3f, cx + r * 1.6f, cy - r * 0.2f, cx, cy + r);
            tmpPath.close();
            canvas.drawPath(tmpPath, fill);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 55));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            tmpRect.set(left, top + 1.6f * u, right, bottom + 1.6f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 50));
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            tmpRect.set(left, top, right, bottom);
            fill.setColor(color);
            canvas.drawRoundRect(tmpRect, radius, radius, fill);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.TEXT_LIGHT, 70));
            tmpRect.set(left + radius * 0.5f, top + radius * 0.4f, right - radius * 0.5f,
                top + (bottom - top) * 0.38f);
            canvas.drawRoundRect(tmpRect, radius * 0.6f, radius * 0.6f, fill);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            return 0f;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            tmpRect.set(margin, top + 2.5f * u, w - margin, top + height + 2.5f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 65));
            canvas.drawRoundRect(tmpRect, 6f * u, 6f * u, fill);
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(TowerGuardStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 6f * u, 6f * u, fill);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            tmpRect.set(b.x, b.y + 2.4f * u, b.x + b.width, b.y + b.height + 2.4f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 70));
            canvas.drawRoundRect(tmpRect, b.height * 0.34f, b.height * 0.34f, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? TowerGuardStyle.BUTTON_COLOR : TowerGuardStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, b.height * 0.34f, b.height * 0.34f, fill);

            int contentColor = b.primary ? TowerGuardStyle.TEXT_LIGHT : TowerGuardStyle.TEXT_DARK;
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
            text.setTypeface(TowerGuardStyle.DISPLAY);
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
            tmpRect.set(b.x, b.y + 1f * u, b.x + b.width, b.y + b.height + 1f * u);
            fill.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, 45));
            canvas.drawRoundRect(tmpRect, b.height / 2f, b.height / 2f, fill);
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? TowerGuardStyle.BUTTON_COLOR
                : TowerGuardStyle.darken(TowerGuardStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, b.height / 2f, b.height / 2f, fill);
            text.setTypeface(TowerGuardStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? TowerGuardStyle.TEXT_LIGHT : TowerGuardStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(TowerGuardStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.FILL);
            text.setColor(TowerGuardStyle.withAlpha(TowerGuardStyle.INK_TEXT_DARK, (int) (140 * (Color.alpha(color) / 255f))));
            canvas.drawText(value, cx + 0.6f * u, cy + 0.6f * u, text);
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
                        tapWorld(x, y);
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
                fill.setColor(TowerGuardStyle.withAlpha(p.color, (int) (255f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), fill);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    TowerGuardStyle.withAlpha(TowerGuardStyle.BONUS_COLOR, (int) (255 * t.life)));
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

    private static class Slot {
        float x, y, cooldown, angle;
        int kind = -1;
        int level;
    }

    private static class Creep {
        final float[] point = new float[2];
        float progress, flash, slow;
        float hp, maxHp;
        int kind;
    }

    private static class Bolt {
        float x, y, damage;
        int kind;
        Creep target;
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
