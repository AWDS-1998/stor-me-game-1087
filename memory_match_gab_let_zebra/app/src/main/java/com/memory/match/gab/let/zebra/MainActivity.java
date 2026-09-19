package com.memory.match.gab.let.zebra;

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
 * MEMORY MATCH - Flip two, remember the rest.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * MemoryMatchStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "MEMORY MATCH";
    private static final String GAME_TAGLINE = "Flip two, remember the rest";
    private static final String PREFS_NAME = "memory_match_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int START_LIVES = 5;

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
        private int cols, rows, lives, roundNumber, firstPick, secondPick;
        private float cardW, cardH, boardLeft, boardTop, revealTimer, peekTimer;
        private int[] symbols;
        private boolean[] matched;
        private float[] flip;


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
                MemoryMatchStyle.SKY_TOP, MemoryMatchStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
            layoutBoard();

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
            roundNumber = 1;
            lives = START_LIVES;
            dealBoard();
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
        private int boardColumns() {
            return difficulty == 0 ? 3 : 4;
        }

        private int boardRows() {
            if (difficulty == 0) return 4;
            if (difficulty == 2) return 5;
            return 4;
        }

        private float peekTime() {
            if (difficulty == 0) return 2.2f;
            if (difficulty == 2) return 0.9f;
            return 1.5f;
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
            if (peekTimer > 0f) {
                peekTimer -= dt;
                for (int i = 0; i < symbols.length; i++) {
                    flip[i] += (1f - flip[i]) * 8f * dt;
                }
                return;
            }
            for (int i = 0; i < symbols.length; i++) {
                boolean faceUp = matched[i] || i == firstPick || i == secondPick;
                float target = faceUp ? 1f : 0f;
                flip[i] += (target - flip[i]) * 12f * dt;
            }
            if (revealTimer > 0f) {
                revealTimer -= dt;
                if (revealTimer <= 0f) {
                    if (firstPick >= 0 && secondPick >= 0
                        && symbols[firstPick] == symbols[secondPick]) {
                        matched[firstPick] = true;
                        matched[secondPick] = true;
                        score += 20;
                        popText((cardX(firstPick) + cardX(secondPick)) / 2f + cardW / 2f,
                            cardY(firstPick), "+20");
                        burst(cardX(firstPick) + cardW / 2f, cardY(firstPick) + cardH / 2f,
                            MemoryMatchStyle.BONUS_COLOR, 14);
                        sfx.play(soundOn, Sfx.COIN);
                        if (allMatched()) {
                            roundNumber++;
                            score += 40;
                            popText(w / 2f, h * 0.5f, "ROUND " + roundNumber);
                            dealBoard();
                        }
                    } else {
                        lives--;
                        shake = 2.4f * u;
                        sfx.play(soundOn, Sfx.HIT, 0.9f);
                        if (lives <= 0) {
                            endGame();
                        }
                    }
                    firstPick = -1;
                    secondPick = -1;
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            for (int i = 0; i < symbols.length; i++) {
                float target = ((int) (clock * 1.6f) % symbols.length) == i ? 1f : 0f;
                flip[i] += (target - flip[i]) * 5f * dt;
            }
        }

        private void layoutBoard() {
            cols = boardColumns();
            rows = boardRows();
            float availableW = w * 0.9f;
            float availableH = h * 0.56f;
            cardW = Math.min(availableW / cols, availableH / rows * 0.82f);
            cardH = cardW * 1.22f;
            boardLeft = (w - cardW * cols - 2f * u * (cols - 1)) / 2f;
            boardTop = h * 0.22f;
        }

        private void dealBoard() {
            layoutBoard();
            int count = cols * rows;
            if (count % 2 != 0) {
                count--;
            }
            symbols = new int[count];
            matched = new boolean[count];
            flip = new float[count];
            firstPick = -1;
            secondPick = -1;
            revealTimer = 0f;
            int pairs = count / 2;
            for (int i = 0; i < pairs; i++) {
                symbols[i * 2] = i % 8;
                symbols[i * 2 + 1] = i % 8;
            }
            for (int i = count - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                int tmp = symbols[i];
                symbols[i] = symbols[j];
                symbols[j] = tmp;
            }
            peekTimer = peekTime();
        }

        private boolean allMatched() {
            for (int i = 0; i < matched.length; i++) {
                if (!matched[i]) {
                    return false;
                }
            }
            return true;
        }

        private float cardX(int index) {
            return boardLeft + (index % cols) * (cardW + 2f * u);
        }

        private float cardY(int index) {
            return boardTop + (index / cols) * (cardH + 2f * u);
        }

        private void pickCard(float x, float y) {
            if (peekTimer > 0f || revealTimer > 0f) {
                return;
            }
            for (int i = 0; i < symbols.length; i++) {
                if (matched[i] || i == firstPick) {
                    continue;
                }
                float cx = cardX(i);
                float cy = cardY(i);
                if (x < cx || x > cx + cardW || y < cy || y > cy + cardH) {
                    continue;
                }
                sfx.play(soundOn, Sfx.CLICK, 1.1f);
                if (firstPick < 0) {
                    firstPick = i;
                } else {
                    secondPick = i;
                    revealTimer = 0.65f;
                }
                return;
            }
        }

        // --- game specific drawing ---
        private void drawSymbol(Canvas canvas, int symbol, float cx, float cy, float size) {
            switch (symbol) {
                case 0:
                    // Cyber reticle orb
                    fill.setColor(MemoryMatchStyle.PROP_COLOR);
                    canvas.drawCircle(cx, cy, size * 0.48f, fill);
                    ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 200));
                    ink.setStrokeWidth(size * 0.08f);
                    canvas.drawCircle(cx, cy, size * 0.32f, ink);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.12f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    canvas.drawCircle(cx, cy, size * 0.48f, ink);
                    break;
                case 1:
                    // Neon 4-point cyber star
                    fill.setColor(MemoryMatchStyle.BONUS_COLOR);
                    drawStarShape(canvas, cx, cy, size * 0.55f, 0f, true);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.15f, fill);
                    break;
                case 2:
                    // Digital cyber heart node
                    fill.setColor(MemoryMatchStyle.DANGER_COLOR);
                    drawHeart(canvas, cx, cy, size * 0.42f);
                    fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 220));
                    canvas.drawCircle(cx, cy - size * 0.05f, size * 0.12f, fill);
                    break;
                case 3:
                    // Circuit microchip IC
                    fill.setColor(MemoryMatchStyle.PROP_ALT);
                    tmpRect.set(cx - size * 0.42f, cy - size * 0.42f, cx + size * 0.42f, cy + size * 0.42f);
                    canvas.drawRoundRect(tmpRect, size * 0.08f, size * 0.08f, fill);
                    fill.setColor(MemoryMatchStyle.darken(MemoryMatchStyle.PROP_ALT, 0.3f));
                    tmpRect.set(cx - size * 0.22f, cy - size * 0.22f, cx + size * 0.22f, cy + size * 0.22f);
                    canvas.drawRoundRect(tmpRect, size * 0.04f, size * 0.04f, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.08f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    tmpRect.set(cx - size * 0.42f, cy - size * 0.42f, cx + size * 0.42f, cy + size * 0.42f);
                    canvas.drawRoundRect(tmpRect, size * 0.08f, size * 0.08f, ink);
                    break;
                case 4:
                    // Cyber triangle prism
                    fill.setColor(MemoryMatchStyle.HERO_COLOR);
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - size * 0.52f);
                    tmpPath.lineTo(cx + size * 0.48f, cy + size * 0.4f);
                    tmpPath.lineTo(cx - size * 0.48f, cy + size * 0.4f);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy + size * 0.1f, size * 0.12f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    canvas.drawPath(tmpPath, ink);
                    break;
                case 5:
                    // Neon diamond shard
                    fill.setColor(MemoryMatchStyle.SCENE_FAR);
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - size * 0.54f);
                    tmpPath.lineTo(cx + size * 0.44f, cy);
                    tmpPath.lineTo(cx, cy + size * 0.54f);
                    tmpPath.lineTo(cx - size * 0.44f, cy);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.12f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    canvas.drawPath(tmpPath, ink);
                    break;
                case 6:
                    // Neon flux teardrop
                    fill.setColor(MemoryMatchStyle.HERO_SHADE);
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - size * 0.54f);
                    tmpPath.quadTo(cx + size * 0.48f, cy, cx, cy + size * 0.48f);
                    tmpPath.quadTo(cx - size * 0.48f, cy, cx, cy - size * 0.54f);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.12f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    canvas.drawPath(tmpPath, ink);
                    break;
                default:
                    // Cyber target beacon
                    fill.setColor(MemoryMatchStyle.BUTTON_COLOR);
                    canvas.drawCircle(cx, cy, size * 0.48f, fill);
                    fill.setColor(MemoryMatchStyle.PANEL_BG);
                    canvas.drawCircle(cx, cy, size * 0.32f, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(cx, cy, size * 0.15f, fill);
                    ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    ink.setStrokeWidth(size * 0.12f);
                    canvas.drawCircle(cx, cy, size * 0.48f, ink);
                    break;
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
            // Neon arcade dark grid + horizon lines
            ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.SCENE_FAR, 65));
            ink.setStrokeWidth(1f * u);
            for (int i = 0; i < 8; i++) {
                float y = h * (0.15f + i * 0.10f);
                canvas.drawLine(0f, y, w, y, ink);
            }
            for (int i = 0; i < 6; i++) {
                float x = w * (0.1f + i * 0.16f);
                canvas.drawLine(x, 0f, x, h, ink);
            }
            // 4 floating neon diamond circuit nodes drifting vertically
            fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.PROP_ALT, 120));
            for (int i = 0; i < 4; i++) {
                float cx = w * (0.18f + (i % 2) * 0.64f);
                float cy = h * (0.22f + (i / 2) * 0.56f) + (float) Math.sin(clock * 1.5f + i) * 3f * u;
                float size = 8f * u;
                tmpPath.reset();
                tmpPath.moveTo(cx, cy - size);
                tmpPath.lineTo(cx + size, cy);
                tmpPath.lineTo(cx, cy + size);
                tmpPath.lineTo(cx - size, cy);
                tmpPath.close();
                canvas.drawPath(tmpPath, fill);
                ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 180));
                ink.setStrokeWidth(0.8f * u);
                canvas.drawPath(tmpPath, ink);
                // Micro-detail: 3 small vector circuit ticks / hairline crosshair accents per node
                for (int m = 0; m < 3; m++) {
                    float tickOffset = (m + 1) * 3.2f * u;
                    canvas.drawPoint(cx + tickOffset, cy, ink);
                    canvas.drawPoint(cx - tickOffset, cy, ink);
                    canvas.drawPoint(cx, cy + tickOffset, ink);
                }
            }
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
        }

        private void drawWorld(Canvas canvas) {
            if (symbols == null) {
                return;
            }
            for (int i = 0; i < symbols.length; i++) {
                float cx = cardX(i);
                float cy = cardY(i);
                float f = flip[i];
                float squeeze = Math.abs(f - 0.5f) * 2f;
                float halfW = cardW * 0.5f * (0.12f + 0.88f * squeeze);
                float centerX = cx + cardW / 2f;
                if (matched[i]) {
                    fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.BONUS_COLOR, 80));
                    tmpRect.set(cx, cy, cx + cardW, cy + cardH);
                    canvas.drawRoundRect(tmpRect, 3f * u, 3f * u, fill);
                }
                int face = f > 0.5f ? MemoryMatchStyle.PANEL_BG : MemoryMatchStyle.PROP_COLOR;
                drawBlock(canvas, centerX - halfW, cy, centerX + halfW, cy + cardH, face, 2.5f * u);
                if (f > 0.5f) {
                    drawSymbol(canvas, symbols[i], centerX, cy + cardH / 2f, cardW * 0.5f);
                } else if (halfW > cardW * 0.25f) {
                    // Card back cyber pattern: neon diamond + inner micro-core
                    fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 140));
                    float r = cardW * 0.22f;
                    tmpPath.reset();
                    tmpPath.moveTo(centerX, cy + cardH / 2f - r);
                    tmpPath.lineTo(centerX + r * 0.7f, cy + cardH / 2f);
                    tmpPath.lineTo(centerX, cy + cardH / 2f + r);
                    tmpPath.lineTo(centerX - r * 0.7f, cy + cardH / 2f);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.PROP_COLOR, 220));
                    canvas.drawCircle(centerX, cy + cardH / 2f, r * 0.35f, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawCircle(centerX, cy + cardH / 2f, r * 0.15f, fill);
                }
            }
            if (peekTimer > 0f) {
                text.setTypeface(MemoryMatchStyle.DISPLAY);
                text.setTextAlign(Paint.Align.CENTER);
                drawOutlinedText(canvas, "MEMORISE!", w / 2f, h * 0.16f, 7f * u,
                    MemoryMatchStyle.BONUS_COLOR);
            }
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            for (int i = 0; i < START_LIVES; i++) {
                // Cyber power battery / cell indicator
                float bx = 6f * u + i * 8.5f * u;
                float by = 22f * u;
                float bw = 6f * u;
                float bh = 4f * u;
                tmpRect.set(bx, by, bx + bw, by + bh);
                fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.INK_TEXT_DARK, 140));
                canvas.drawRect(tmpRect, fill);
                if (i < lives) {
                    fill.setColor(MemoryMatchStyle.DANGER_COLOR);
                    tmpRect.set(bx + 0.6f * u, by + 0.6f * u, bx + bw - 0.6f * u, by + bh - 0.6f * u);
                    canvas.drawRect(tmpRect, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                    canvas.drawRect(bx + 1.2f * u, by + 1.2f * u, bx + bw * 0.5f, by + bh - 1.2f * u, fill);
                }
                ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                ink.setStrokeWidth(0.8f * u);
                tmpRect.set(bx, by, bx + bw, by + bh);
                canvas.drawRect(tmpRect, ink);
                // Battery cathode tip
                fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                canvas.drawRect(bx + bw, by + 1f * u, bx + bw + 0.8f * u, by + bh - 1f * u, fill);
            }
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(MemoryMatchStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            float left = w / 2f - pillWidth / 2f;
            float top = 3.5f * u;
            float right = w / 2f + pillWidth / 2f;
            float bottom = 19f * u;
            float cut = 2.5f * u;

            // Cyber-visor chamfered hexagonal pill
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top);
            tmpPath.lineTo(right - cut, top);
            tmpPath.lineTo(right, top + cut);
            tmpPath.lineTo(right, bottom - cut);
            tmpPath.lineTo(right - cut, bottom);
            tmpPath.lineTo(left + cut, bottom);
            tmpPath.lineTo(left, bottom - cut);
            tmpPath.lineTo(left, top + cut);
            tmpPath.close();

            fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.INK_TEXT_DARK, 180));
            canvas.drawPath(tmpPath, fill);

            // Inner neon hairline
            ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.BUTTON_COLOR, 220));
            ink.setStrokeWidth(1.2f * u);
            canvas.drawPath(tmpPath, ink);

            // Micro-detail: 2 micro circuit ticks flanking the score
            fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
            canvas.drawRect(left + 2f * u, top + 5f * u, left + 3.2f * u, bottom - 5f * u, fill);
            canvas.drawRect(right - 3.2f * u, top + 5f * u, right - 2f * u, bottom - 5f * u, fill);

            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, MemoryMatchStyle.TEXT_LIGHT);
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.INK_TEXT_DARK, 75));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    MemoryMatchStyle.BUTTON_COLOR);
                text.setTypeface(MemoryMatchStyle.BODY);
                text.setColor(MemoryMatchStyle.TEXT_DARK);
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
                    MemoryMatchStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? MemoryMatchStyle.BONUS_COLOR : MemoryMatchStyle.DANGER_COLOR);
                text.setTypeface(MemoryMatchStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(MemoryMatchStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, MemoryMatchStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(MemoryMatchStyle.DISPLAY);
            text.setColor(MemoryMatchStyle.TEXT_DARK);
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
                fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.18f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.22f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(MemoryMatchStyle.TEXT_LIGHT);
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
                float radius = (i % 2 == 0) ? r : r * 0.42f;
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
                ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
                ink.setStrokeWidth(r * 0.22f);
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
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(r * 0.28f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            float bw = right - left;
            float bh = bottom - top;
            float chamfer = Math.min(2.5f * u, Math.min(bw, bh) * 0.2f);
            
            // Base shadow offset down 1.2u
            tmpPath.reset();
            tmpPath.moveTo(left + chamfer, top + 1.2f * u);
            tmpPath.lineTo(right - chamfer, top + 1.2f * u);
            tmpPath.lineTo(right, top + chamfer + 1.2f * u);
            tmpPath.lineTo(right, bottom - chamfer + 1.2f * u);
            tmpPath.lineTo(right - chamfer, bottom + 1.2f * u);
            tmpPath.lineTo(left + chamfer, bottom + 1.2f * u);
            tmpPath.lineTo(left, bottom - chamfer + 1.2f * u);
            tmpPath.lineTo(left, top + chamfer + 1.2f * u);
            tmpPath.close();
            fill.setColor(MemoryMatchStyle.darken(color, 0.45f));
            canvas.drawPath(tmpPath, fill);

            // Card face chamfered polygon
            tmpPath.reset();
            tmpPath.moveTo(left + chamfer, top);
            tmpPath.lineTo(right - chamfer, top);
            tmpPath.lineTo(right, top + chamfer);
            tmpPath.lineTo(right, bottom - chamfer);
            tmpPath.lineTo(right - chamfer, bottom);
            tmpPath.lineTo(left + chamfer, bottom);
            tmpPath.lineTo(left, bottom - chamfer);
            tmpPath.lineTo(left, top + chamfer);
            tmpPath.close();
            fill.setColor(color);
            canvas.drawPath(tmpPath, fill);

            // Outer contour
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(inkFor(Math.min(bw, bh)));
            canvas.drawPath(tmpPath, ink);

            // Inner neon glow hairline trace (neon-arcade)
            if (bw > 4f * u && bh > 4f * u) {
                float inset = 1.2f * u;
                tmpPath.reset();
                tmpPath.moveTo(left + chamfer + inset * 0.5f, top + inset);
                tmpPath.lineTo(right - chamfer - inset * 0.5f, top + inset);
                tmpPath.lineTo(right - inset, top + chamfer + inset * 0.5f);
                tmpPath.lineTo(right - inset, bottom - chamfer - inset * 0.5f);
                tmpPath.lineTo(right - chamfer - inset * 0.5f, bottom - inset);
                tmpPath.lineTo(left + chamfer + inset * 0.5f, bottom - inset);
                tmpPath.lineTo(left + inset, bottom - chamfer - inset * 0.5f);
                tmpPath.lineTo(left + inset, top + chamfer + inset * 0.5f);
                tmpPath.close();
                ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 120));
                ink.setStrokeWidth(0.6f * u);
                canvas.drawPath(tmpPath, ink);

                // Micro-detail: 4 micro circuit pads / corner rivets at card corners
                fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 200));
                float padR = 0.65f * u;
                canvas.drawCircle(left + chamfer + padR, top + chamfer + padR, padR, fill);
                canvas.drawCircle(right - chamfer - padR, top + chamfer + padR, padR, fill);
                canvas.drawCircle(left + chamfer + padR, bottom - chamfer - padR, padR, fill);
                canvas.drawCircle(right - chamfer - padR, bottom - chamfer - padR, padR, fill);
            }
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.08f;
            if (width < 0.7f * u) width = 0.7f * u;
            if (width > 1.4f * u) width = 1.4f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float left = margin;
            float right = w - margin;
            float bottom = top + height;
            float cut = 5f * u;

            // Base shadow
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top + 2f * u);
            tmpPath.lineTo(right - cut, top + 2f * u);
            tmpPath.lineTo(right, top + cut + 2f * u);
            tmpPath.lineTo(right, bottom - cut + 2f * u);
            tmpPath.lineTo(right - cut, bottom + 2f * u);
            tmpPath.lineTo(left + cut, bottom + 2f * u);
            tmpPath.lineTo(left, bottom - cut + 2f * u);
            tmpPath.lineTo(left, top + cut + 2f * u);
            tmpPath.close();
            fill.setColor(MemoryMatchStyle.darken(MemoryMatchStyle.PANEL_BG, 0.35f));
            canvas.drawPath(tmpPath, fill);

            // Panel body
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top);
            tmpPath.lineTo(right - cut, top);
            tmpPath.lineTo(right, top + cut);
            tmpPath.lineTo(right, bottom - cut);
            tmpPath.lineTo(right - cut, bottom);
            tmpPath.lineTo(left + cut, bottom);
            tmpPath.lineTo(left, bottom - cut);
            tmpPath.lineTo(left, top + cut);
            tmpPath.close();
            fill.setColor(MemoryMatchStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);

            // Outer contour
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawPath(tmpPath, ink);

            // Inner neon glow hairline
            float inset = 1.6f * u;
            tmpPath.reset();
            tmpPath.moveTo(left + cut + inset * 0.5f, top + inset);
            tmpPath.lineTo(right - cut - inset * 0.5f, top + inset);
            tmpPath.lineTo(right - inset, top + cut + inset * 0.5f);
            tmpPath.lineTo(right - inset, bottom - cut - inset * 0.5f);
            tmpPath.lineTo(right - cut - inset * 0.5f, bottom - inset);
            tmpPath.lineTo(left + cut + inset * 0.5f, bottom - inset);
            tmpPath.lineTo(left + inset, bottom - cut - inset * 0.5f);
            tmpPath.lineTo(left + inset, top + cut + inset * 0.5f);
            tmpPath.close();
            ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.BUTTON_COLOR, 140));
            ink.setStrokeWidth(1.2f * u);
            canvas.drawPath(tmpPath, ink);

            // Micro-detail: 4 corner bracket micro-ticks
            ink.setColor(MemoryMatchStyle.TEXT_LIGHT);
            ink.setStrokeWidth(1.4f * u);
            float tickLen = 4f * u;
            canvas.drawLine(left + cut, top + 2f * u, left + cut + tickLen, top + 2f * u, ink);
            canvas.drawLine(right - cut - tickLen, top + 2f * u, right - cut, top + 2f * u, ink);
            canvas.drawLine(left + cut, bottom - 2f * u, left + cut + tickLen, bottom - 2f * u, ink);
            canvas.drawLine(right - cut - tickLen, bottom - 2f * u, right - cut, bottom - 2f * u, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            float left = b.x;
            float top = b.y + press;
            float right = b.x + b.width;
            float bottom = b.y + b.height + press;
            float cut = b.height * 0.22f;

            // Shadow
            tmpPath.reset();
            tmpPath.moveTo(left + cut, b.y + 2.2f * u);
            tmpPath.lineTo(right - cut, b.y + 2.2f * u);
            tmpPath.lineTo(right, b.y + cut + 2.2f * u);
            tmpPath.lineTo(right, b.y + b.height - cut + 2.2f * u);
            tmpPath.lineTo(right - cut, b.y + b.height + 2.2f * u);
            tmpPath.lineTo(left + cut, b.y + b.height + 2.2f * u);
            tmpPath.lineTo(left, b.y + b.height - cut + 2.2f * u);
            tmpPath.lineTo(left, b.y + cut + 2.2f * u);
            tmpPath.close();
            fill.setColor(MemoryMatchStyle.darken(
                b.primary ? MemoryMatchStyle.BUTTON_COLOR : MemoryMatchStyle.PANEL_BG, 0.4f));
            canvas.drawPath(tmpPath, fill);

            // Body
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top);
            tmpPath.lineTo(right - cut, top);
            tmpPath.lineTo(right, top + cut);
            tmpPath.lineTo(right, bottom - cut);
            tmpPath.lineTo(right - cut, bottom);
            tmpPath.lineTo(left + cut, bottom);
            tmpPath.lineTo(left, bottom - cut);
            tmpPath.lineTo(left, top + cut);
            tmpPath.close();
            fill.setColor(b.primary ? MemoryMatchStyle.BUTTON_COLOR : MemoryMatchStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);

            // Inner neon trace ring
            ink.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 120));
            ink.setStrokeWidth(0.8f * u);
            canvas.drawPath(tmpPath, ink);

            // Outer contour
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawPath(tmpPath, ink);

            // Micro-detail: corner micro-indicator notch
            fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, 200));
            canvas.drawRect(left + cut, top + 1f * u, left + cut + 3f * u, top + 2.2f * u, fill);

            int contentColor = b.primary ? MemoryMatchStyle.TEXT_LIGHT : MemoryMatchStyle.TEXT_DARK;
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
            text.setTypeface(MemoryMatchStyle.DISPLAY);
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
            float cut = b.height * 0.25f;
            tmpPath.reset();
            tmpPath.moveTo(b.x + cut, b.y);
            tmpPath.lineTo(b.x + b.width - cut, b.y);
            tmpPath.lineTo(b.x + b.width, b.y + cut);
            tmpPath.lineTo(b.x + b.width, b.y + b.height - cut);
            tmpPath.lineTo(b.x + b.width - cut, b.y + b.height);
            tmpPath.lineTo(b.x + cut, b.y + b.height);
            tmpPath.lineTo(b.x, b.y + b.height - cut);
            tmpPath.lineTo(b.x, b.y + cut);
            tmpPath.close();

            fill.setColor(selected ? MemoryMatchStyle.BUTTON_COLOR
                : MemoryMatchStyle.darken(MemoryMatchStyle.PANEL_BG, 0.08f));
            canvas.drawPath(tmpPath, fill);
            ink.setColor(selected ? MemoryMatchStyle.TEXT_LIGHT : MemoryMatchStyle.INK_TEXT_DARK);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawPath(tmpPath, ink);

            text.setTypeface(MemoryMatchStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? MemoryMatchStyle.TEXT_LIGHT : MemoryMatchStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
            ink.setColor(MemoryMatchStyle.INK_TEXT_DARK);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(MemoryMatchStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        pickCard(x, y);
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
                fill.setColor(MemoryMatchStyle.withAlpha(p.color, (int) (255f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), fill);
                fill.setColor(MemoryMatchStyle.withAlpha(MemoryMatchStyle.TEXT_LIGHT, (int) (220f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.25f + t * 0.25f), fill);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    MemoryMatchStyle.withAlpha(MemoryMatchStyle.BONUS_COLOR, (int) (255 * t.life)));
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
