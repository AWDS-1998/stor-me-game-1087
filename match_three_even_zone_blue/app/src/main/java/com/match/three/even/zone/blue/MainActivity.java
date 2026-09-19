package com.match.three.even.zone.blue;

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
 * MATCH THREE - Swap, cascade, hit the goal.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * MatchThreeStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "MATCH THREE";
    private static final String GAME_TAGLINE = "Swap, cascade, hit the goal";
    private static final String PREFS_NAME = "match_three_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int COLS = 8;
    private static final int ROWS = 9;
    private static final int BOMB = 9;

    private static final int PHASE_IDLE = 0;
    private static final int PHASE_SWAP = 1;
    private static final int PHASE_CLEAR = 2;
    private static final int PHASE_FALL = 3;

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
        private final int[][] gems = new int[ROWS][COLS];
        private final float[][] fallOffset = new float[ROWS][COLS];
        private final float[][] popScale = new float[ROWS][COLS];
        private final boolean[][] doomed = new boolean[ROWS][COLS];
        private float cellSize, boardLeft, boardTop;
        private int phase, gemTypes, movesLeft, targetScore, levelNumber, cascade;
        private int selRow, selCol, swapRowA, swapColA, swapRowB, swapColB;
        private float swapProgress, clearTimer;
        private boolean swapBack;
        private float touchStartX, touchStartY;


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
                MatchThreeStyle.SKY_TOP, MatchThreeStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(MatchThreeStyle.INK_TEXT_DARK);
            cellSize = Math.min(w * 0.92f / COLS, h * 0.50f / ROWS);
            boardLeft = (w - cellSize * COLS) / 2f;
            boardTop = h * 0.26f;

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
            levelNumber = 1;
            cascade = 0;
            phase = PHASE_IDLE;
            selRow = -1;
            selCol = -1;
            gemTypes = colourCount();
            movesLeft = movesPerLevel();
            targetScore = 1200;
            fillBoard();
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
        private int colourCount() {
            if (difficulty == 0) return 5;
            if (difficulty == 2) return 7;
            return 6;
        }

        private int movesPerLevel() {
            if (difficulty == 0) return 30;
            if (difficulty == 2) return 20;
            return 25;
        }

        /**
         * Target growth stays under the average score a full move set can produce,
         * so every level is winnable with sane play instead of luck.
         */
        private int nextTarget() {
            return targetScore + 900 + levelNumber * 350;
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
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (popScale[r][c] > 0f && !doomed[r][c]) {
                        popScale[r][c] -= dt * 4f;
                        if (popScale[r][c] < 0f) popScale[r][c] = 0f;
                    }
                }
            }
            if (phase == PHASE_SWAP) {
                swapProgress += dt * 7f;
                if (swapProgress >= 1f) {
                    applySwap();
                }
                return;
            }
            if (phase == PHASE_CLEAR) {
                clearTimer -= dt;
                for (int r = 0; r < ROWS; r++) {
                    for (int c = 0; c < COLS; c++) {
                        if (doomed[r][c]) {
                            popScale[r][c] = Math.max(0f, clearTimer / 0.2f);
                        }
                    }
                }
                if (clearTimer <= 0f) {
                    removeDoomed();
                }
                return;
            }
            if (phase == PHASE_FALL) {
                boolean settled = true;
                for (int r = 0; r < ROWS; r++) {
                    for (int c = 0; c < COLS; c++) {
                        if (fallOffset[r][c] > 0.5f) {
                            fallOffset[r][c] -= (fallOffset[r][c] + cellSize * 0.6f) * 9f * dt;
                            if (fallOffset[r][c] < 0.5f) fallOffset[r][c] = 0f;
                            else settled = false;
                        }
                    }
                }
                if (settled) {
                    if (markMatches()) {
                        cascade++;
                        beginClear();
                    } else {
                        cascade = 0;
                        phase = PHASE_IDLE;
                        ensurePlayable();
                        checkProgress();
                    }
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    popScale[r][c] *= 0.94f;
                }
            }
        }

        private void fillBoard() {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    fallOffset[r][c] = 0f;
                    popScale[r][c] = 0f;
                    doomed[r][c] = false;
                    do {
                        gems[r][c] = random.nextInt(gemTypes);
                    } while (startsRun(r, c));
                }
            }
            ensurePlayable();
        }

        /** Avoids dealing a board that already contains matches. */
        private boolean startsRun(int r, int c) {
            int v = gems[r][c];
            if (c >= 2 && gems[r][c - 1] == v && gems[r][c - 2] == v) return true;
            if (r >= 2 && gems[r - 1][c] == v && gems[r - 2][c] == v) return true;
            return false;
        }

        private float gemX(int col) {
            return boardLeft + col * cellSize + cellSize / 2f;
        }

        private float gemY(int row) {
            return boardTop + row * cellSize + cellSize / 2f;
        }

        private void beginSwap(int r1, int c1, int r2, int c2, boolean back) {
            swapRowA = r1;
            swapColA = c1;
            swapRowB = r2;
            swapColB = c2;
            swapProgress = 0f;
            swapBack = back;
            phase = PHASE_SWAP;
            sfx.play(soundOn, Sfx.WHOOSH, 1.6f);
        }

        private void applySwap() {
            int tmp = gems[swapRowA][swapColA];
            gems[swapRowA][swapColA] = gems[swapRowB][swapColB];
            gems[swapRowB][swapColB] = tmp;
            phase = PHASE_IDLE;
            if (swapBack) {
                return;
            }
            if (markMatches()) {
                movesLeft--;
                cascade = 1;
                beginClear();
            } else {
                beginSwap(swapRowA, swapColA, swapRowB, swapColB, true);
                sfx.play(soundOn, Sfx.CLICK, 0.7f);
            }
        }

        /** Flags every gem that belongs to a run of three or more. */
        private boolean markMatches() {
            boolean found = false;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    doomed[r][c] = false;
                }
            }
            for (int r = 0; r < ROWS; r++) {
                int run = 1;
                for (int c = 1; c <= COLS; c++) {
                    boolean same = c < COLS && gems[r][c] >= 0 && gems[r][c] == gems[r][c - 1];
                    if (same) {
                        run++;
                        continue;
                    }
                    if (run >= 3) {
                        for (int k = c - run; k < c; k++) doomed[r][k] = true;
                        found = true;
                    }
                    run = 1;
                }
            }
            for (int c = 0; c < COLS; c++) {
                int run = 1;
                for (int r = 1; r <= ROWS; r++) {
                    boolean same = r < ROWS && gems[r][c] >= 0 && gems[r][c] == gems[r - 1][c];
                    if (same) {
                        run++;
                        continue;
                    }
                    if (run >= 3) {
                        for (int k = r - run; k < r; k++) doomed[k][c] = true;
                        found = true;
                    }
                    run = 1;
                }
            }
            if (found) {
                expandBombs();
            }
            return found;
        }

        /** A cleared bomb takes its 3x3 neighbourhood with it. */
        private void expandBombs() {
            boolean again = true;
            while (again) {
                again = false;
                for (int r = 0; r < ROWS; r++) {
                    for (int c = 0; c < COLS; c++) {
                        if (!doomed[r][c] || gems[r][c] != BOMB) {
                            continue;
                        }
                        for (int dr = -1; dr <= 1; dr++) {
                            for (int dc = -1; dc <= 1; dc++) {
                                int nr = r + dr;
                                int nc = c + dc;
                                if (nr < 0 || nr >= ROWS || nc < 0 || nc >= COLS || doomed[nr][nc]) {
                                    continue;
                                }
                                doomed[nr][nc] = true;
                                if (gems[nr][nc] == BOMB) {
                                    again = true;
                                }
                            }
                        }
                    }
                }
            }
        }

        private void beginClear() {
            phase = PHASE_CLEAR;
            clearTimer = 0.2f;
            int count = 0;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (doomed[r][c]) {
                        count++;
                        burst(gemX(c), gemY(r), gemColor(gems[r][c]), gems[r][c] == BOMB ? 18 : 7);
                    }
                }
            }
            int gain = count * 20 * cascade;
            score += gain;
            popText(w / 2f, boardTop - 4f * u,
                cascade > 1 ? "COMBO x" + cascade + "  +" + gain : "+" + gain);
            sfx.play(soundOn, count >= 6 ? Sfx.POWER : Sfx.POP,
                count >= 6 ? 1f : 0.9f + Math.min(cascade, 5) * 0.12f);
        }

        private void removeDoomed() {
            // a run of four or more leaves a bomb behind on one of its cells
            int cleared = 0;
            int bombRow = -1;
            int bombCol = -1;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (doomed[r][c]) {
                        cleared++;
                        bombRow = r;
                        bombCol = c;
                    }
                }
            }
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (doomed[r][c]) {
                        gems[r][c] = -1;
                        doomed[r][c] = false;
                        popScale[r][c] = 0f;
                    }
                }
            }
            if (cleared >= 5 && bombRow >= 0) {
                gems[bombRow][bombCol] = BOMB;
                popScale[bombRow][bombCol] = 1f;
            }
            dropAndRefill();
        }

        private void dropAndRefill() {
            for (int c = 0; c < COLS; c++) {
                int write = ROWS - 1;
                for (int r = ROWS - 1; r >= 0; r--) {
                    if (gems[r][c] < 0) {
                        continue;
                    }
                    if (write != r) {
                        gems[write][c] = gems[r][c];
                        fallOffset[write][c] = (write - r) * cellSize;
                        gems[r][c] = -1;
                    }
                    write--;
                }
                int spawn = write;
                while (write >= 0) {
                    gems[write][c] = random.nextInt(gemTypes);
                    fallOffset[write][c] = (spawn - write + 1) * cellSize + cellSize;
                    write--;
                }
            }
            phase = PHASE_FALL;
        }

        private boolean hasMove() {
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (c + 1 < COLS && wouldMatch(r, c, r, c + 1)) return true;
                    if (r + 1 < ROWS && wouldMatch(r, c, r + 1, c)) return true;
                }
            }
            return false;
        }

        private boolean wouldMatch(int r1, int c1, int r2, int c2) {
            int tmp = gems[r1][c1];
            gems[r1][c1] = gems[r2][c2];
            gems[r2][c2] = tmp;
            boolean match = runAt(r1, c1) || runAt(r2, c2);
            tmp = gems[r1][c1];
            gems[r1][c1] = gems[r2][c2];
            gems[r2][c2] = tmp;
            return match;
        }

        private boolean runAt(int r, int c) {
            int v = gems[r][c];
            if (v < 0) return false;
            int count = 1;
            for (int k = c - 1; k >= 0 && gems[r][k] == v; k--) count++;
            for (int k = c + 1; k < COLS && gems[r][k] == v; k++) count++;
            if (count >= 3) return true;
            count = 1;
            for (int k = r - 1; k >= 0 && gems[k][c] == v; k--) count++;
            for (int k = r + 1; k < ROWS && gems[k][c] == v; k++) count++;
            return count >= 3;
        }

        /** A board with no legal swap is reshuffled instead of ending the run. */
        private void ensurePlayable() {
            int guard = 0;
            while (!hasMove() && guard++ < 40) {
                for (int r = 0; r < ROWS; r++) {
                    for (int c = 0; c < COLS; c++) {
                        int r2 = random.nextInt(ROWS);
                        int c2 = random.nextInt(COLS);
                        int tmp = gems[r][c];
                        gems[r][c] = gems[r2][c2];
                        gems[r2][c2] = tmp;
                    }
                }
                popText(w / 2f, h * 0.5f, "SHUFFLE");
            }
        }

        private void checkProgress() {
            if (score >= targetScore) {
                levelNumber++;
                targetScore = nextTarget();
                movesLeft = movesPerLevel();
                popText(w / 2f, h * 0.45f, "LEVEL " + levelNumber);
                sfx.play(soundOn, Sfx.POWER);
                return;
            }
            if (movesLeft <= 0) {
                endGame();
            }
        }

        private void pick(float x, float y) {
            if (phase != PHASE_IDLE) {
                return;
            }
            int c = (int) ((x - boardLeft) / cellSize);
            int r = (int) ((y - boardTop) / cellSize);
            if (r < 0 || r >= ROWS || c < 0 || c >= COLS) {
                selRow = -1;
                selCol = -1;
                return;
            }
            if (selRow < 0) {
                selRow = r;
                selCol = c;
                popScale[r][c] = 1f;
                sfx.play(soundOn, Sfx.CLICK, 1.2f);
                return;
            }
            int distance = Math.abs(selRow - r) + Math.abs(selCol - c);
            if (distance == 1) {
                beginSwap(selRow, selCol, r, c, false);
                selRow = -1;
                selCol = -1;
            } else {
                selRow = r;
                selCol = c;
                popScale[r][c] = 1f;
            }
        }

        private int gemColor(int type) {
            switch (type) {
                case 0: return MatchThreeStyle.PROP_COLOR;
                case 1: return MatchThreeStyle.PROP_ALT;
                case 2: return MatchThreeStyle.BONUS_COLOR;
                case 3: return MatchThreeStyle.HERO_COLOR;
                case 4: return MatchThreeStyle.SCENE_FAR;
                case 5: return MatchThreeStyle.BUTTON_COLOR;
                case 6: return MatchThreeStyle.HERO_SHADE;
                case BOMB: return MatchThreeStyle.DANGER_COLOR;
                default: return MatchThreeStyle.PROP_COLOR;
            }
        }

        // --- game specific drawing ---
        private void drawGem(Canvas canvas, int type, float cx, float cy, float size) {
            int color = gemColor(type);
            fill.setColor(color);
            float w1 = inkFor(size);
            float w2 = w1 * 1.8f;
            ink.setColor(MatchThreeStyle.INK_TEXT_DARK);
            switch (type) {
                case 0:
                    // Cosmic plasma orb
                    canvas.drawCircle(cx, cy, size * 0.42f, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawCircle(cx, cy, size * 0.42f, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawCircle(cx, cy, size * 0.42f, ink);
                    break;
                case 1:
                    // Cyber matrix cube with chamfered corners
                    tmpRect.set(cx - size * 0.38f, cy - size * 0.38f, cx + size * 0.38f, cy + size * 0.38f);
                    canvas.drawRoundRect(tmpRect, size * 0.12f, size * 0.12f, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawRoundRect(tmpRect, size * 0.12f, size * 0.12f, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawRoundRect(tmpRect, size * 0.12f, size * 0.12f, ink);
                    break;
                case 2:
                    // Solar star
                    drawStarShape(canvas, cx, cy, size * 0.48f, 0f, true);
                    break;
                case 3:
                    // Pointed nova prism shard
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - size * 0.48f);
                    tmpPath.lineTo(cx + size * 0.42f, cy + size * 0.38f);
                    tmpPath.lineTo(cx - size * 0.42f, cy + size * 0.38f);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawPath(tmpPath, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawPath(tmpPath, ink);
                    break;
                case 4:
                    // Stellar diamond
                    tmpPath.reset();
                    tmpPath.moveTo(cx, cy - size * 0.48f);
                    tmpPath.lineTo(cx + size * 0.40f, cy);
                    tmpPath.lineTo(cx, cy + size * 0.48f);
                    tmpPath.lineTo(cx - size * 0.40f, cy);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawPath(tmpPath, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawPath(tmpPath, ink);
                    break;
                case 5:
                    // Pulsar heart
                    drawHeart(canvas, cx, cy, size * 0.36f);
                    break;
                case BOMB:
                    // Supernova cosmic bomb with rotating spikes
                    canvas.drawCircle(cx, cy, size * 0.44f, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawCircle(cx, cy, size * 0.44f, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawCircle(cx, cy, size * 0.44f, ink);
                    fill.setColor(MatchThreeStyle.BONUS_COLOR);
                    drawStarShape(canvas, cx, cy, size * 0.28f, clock * 2.5f, false);
                    break;
                default:
                    // Oval capsule relic
                    tmpRect.set(cx - size * 0.42f, cy - size * 0.32f, cx + size * 0.42f, cy + size * 0.32f);
                    canvas.drawRoundRect(tmpRect, size * 0.25f, size * 0.25f, fill);
                    ink.setStrokeWidth(w2);
                    canvas.drawRoundRect(tmpRect, size * 0.25f, size * 0.25f, ink);
                    ink.setStrokeWidth(w1);
                    canvas.drawRoundRect(tmpRect, size * 0.25f, size * 0.25f, ink);
                    break;
            }
            // Inner glint
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.TEXT_LIGHT, 120));
            canvas.drawCircle(cx - size * 0.14f, cy - size * 0.16f, size * 0.11f, fill);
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
            // Space-opera deep starfield & ringed gas giant
            float planetX = w * 0.82f;
            float planetY = h * 0.16f;
            float planetR = 14f * u;
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.SCENE_FAR, 170));
            canvas.drawCircle(planetX, planetY, planetR, fill);
            // Planetary orbital halo ring
            ink.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.TEXT_LIGHT, 150));
            ink.setStrokeWidth(1.4f * u);
            tmpRect.set(planetX - 22f * u, planetY - 6f * u, planetX + 22f * u, planetY + 6f * u);
            canvas.drawOval(tmpRect, ink);
            ink.setColor(MatchThreeStyle.INK_TEXT_DARK);

            // Vector constellation stars
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.TEXT_LIGHT, 120));
            for (int i = 0; i < 20; i++) {
                float sx = (i * 37f % 100f) * u;
                float sy = ((i * 59f % 100f) * u + clock * 2f * u) % h;
                float starR = (0.7f + (i % 3) * 0.4f) * u;
                canvas.drawCircle(sx, sy, starR, fill);
            }

            // Drifting nebula orbs
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.SCENE_NEAR, 85));
            for (int i = 0; i < 4; i++) {
                float nx = w * (0.15f + i * 0.24f);
                float ny = h * 0.88f + (float) Math.sin(clock * 0.5f + i) * 4f * u;
                canvas.drawCircle(nx, ny, 16f * u, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            // Spacecraft bulkhead board enclosure with 45-degree angled corners and double ink
            float left = boardLeft - 2.5f * u;
            float top = boardTop - 2.5f * u;
            float right = boardLeft + COLS * cellSize + 2.5f * u;
            float bottom = boardTop + ROWS * cellSize + 2.5f * u;
            float cut = 5f * u;

            // Base shadow offset 0.6u
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top + 0.6f * u);
            tmpPath.lineTo(right - cut, top + 0.6f * u);
            tmpPath.lineTo(right, top + cut + 0.6f * u);
            tmpPath.lineTo(right, bottom - cut + 0.6f * u);
            tmpPath.lineTo(right - cut, bottom + 0.6f * u);
            tmpPath.lineTo(left + cut, bottom + 0.6f * u);
            tmpPath.lineTo(left, bottom - cut + 0.6f * u);
            tmpPath.lineTo(left, top + cut + 0.6f * u);
            tmpPath.close();
            fill.setColor(MatchThreeStyle.darken(MatchThreeStyle.SCENE_NEAR, 0.35f));
            canvas.drawPath(tmpPath, fill);

            // Bulkhead body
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
            fill.setColor(MatchThreeStyle.SCENE_NEAR);
            canvas.drawPath(tmpPath, fill);

            // Double ink contour (ink-heavy)
            ink.setStrokeWidth(2.6f * u);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(1.8f * u);
            canvas.drawPath(tmpPath, ink);

            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.TEXT_LIGHT, 18));
            for (int r = 0; r < ROWS; r++) {
                for (int c = (r % 2); c < COLS; c += 2) {
                    canvas.drawRect(boardLeft + c * cellSize, boardTop + r * cellSize,
                        boardLeft + (c + 1) * cellSize, boardTop + (r + 1) * cellSize, fill);
                }
            }
            canvas.save();
            canvas.clipRect(boardLeft - 1.5f * u, boardTop - 1.5f * u,
                boardLeft + COLS * cellSize + 1.5f * u, boardTop + ROWS * cellSize + 1.5f * u);
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (gems[r][c] < 0) {
                        continue;
                    }
                    float cx = gemX(c);
                    float cy = gemY(r) - fallOffset[r][c];
                    if (phase == PHASE_SWAP) {
                        float t = Math.min(1f, swapProgress);
                        if (r == swapRowA && c == swapColA) {
                            cx += (gemX(swapColB) - gemX(swapColA)) * t;
                            cy += (gemY(swapRowB) - gemY(swapRowA)) * t;
                        } else if (r == swapRowB && c == swapColB) {
                            cx += (gemX(swapColA) - gemX(swapColB)) * t;
                            cy += (gemY(swapRowA) - gemY(swapRowB)) * t;
                        }
                    }
                    float size = cellSize * (1f + popScale[r][c] * 0.18f);
                    if (doomed[r][c]) {
                        size = cellSize * Math.max(0.1f, popScale[r][c]);
                    }
                    if (r == selRow && c == selCol) {
                        fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.BONUS_COLOR, 130));
                        canvas.drawCircle(cx, cy, cellSize * 0.54f, fill);
                    }
                    drawGem(canvas, gems[r][c], cx, cy, size);
                }
            }
            canvas.restore();
        }

        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            drawScorePill(canvas, String.valueOf(score));
            text.setTypeface(MatchThreeStyle.DISPLAY);
            text.setTextAlign(Paint.Align.LEFT);
            drawOutlinedText(canvas, "MOVES " + movesLeft, 16f * u, 25f * u, 4.6f * u,
                movesLeft <= 3 ? MatchThreeStyle.DANGER_COLOR : MatchThreeStyle.TEXT_LIGHT);
            text.setTextAlign(Paint.Align.RIGHT);
            drawOutlinedText(canvas, "GOAL " + targetScore, w - 16f * u, 25f * u, 4.6f * u,
                MatchThreeStyle.TEXT_LIGHT);
            float barW = w * 0.6f;
            float progress = Math.min(1f, (float) score / targetScore);
            tmpRect.set(w / 2f - barW / 2f, 28f * u, w / 2f + barW / 2f, 32f * u);
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, 110));
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, ink);

            tmpRect.set(w / 2f - barW / 2f, 28f * u, w / 2f - barW / 2f + barW * progress, 32f * u);
            fill.setColor(MatchThreeStyle.BONUS_COLOR);
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(MatchThreeStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 14f * u, 28f * u);
            float left = w / 2f - pillWidth / 2f;
            float right = w / 2f + pillWidth / 2f;
            float top = 3.5f * u;
            float bottom = 19f * u;
            float cut = 2.5f * u;

            // Space-opera angled telemetry score pill with double ink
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

            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, 190));
            canvas.drawPath(tmpPath, fill);

            // Double ink contour
            ink.setStrokeWidth(2.2f * u);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawPath(tmpPath, ink);

            drawOutlinedText(canvas, value, w / 2f, 15.5f * u, 11f * u, MatchThreeStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, 65));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    MatchThreeStyle.BUTTON_COLOR);
                text.setTypeface(MatchThreeStyle.BODY);
                text.setColor(MatchThreeStyle.TEXT_DARK);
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
                    MatchThreeStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? MatchThreeStyle.BONUS_COLOR : MatchThreeStyle.DANGER_COLOR);
                text.setTypeface(MatchThreeStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(MatchThreeStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, MatchThreeStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(MatchThreeStyle.DISPLAY);
            text.setColor(MatchThreeStyle.TEXT_DARK);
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
                fill.setColor(MatchThreeStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.28f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.32f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(MatchThreeStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(MatchThreeStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.15f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            ink.setStrokeWidth(width * 0.18f);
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
                ink.setStrokeWidth(r * 0.36f);
                canvas.drawPath(tmpPath, ink);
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
            ink.setStrokeWidth(r * 0.44f);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(r * 0.28f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            float bw = right - left;
            float bh = bottom - top;
            float cut = Math.min(2.5f * u, Math.min(bw, bh) * 0.2f);
            
            // Base shadow offset 0.6u (ink-heavy)
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top + 0.6f * u);
            tmpPath.lineTo(right - cut, top + 0.6f * u);
            tmpPath.lineTo(right, top + cut + 0.6f * u);
            tmpPath.lineTo(right, bottom - cut + 0.6f * u);
            tmpPath.lineTo(right - cut, bottom + 0.6f * u);
            tmpPath.lineTo(left + cut, bottom + 0.6f * u);
            tmpPath.lineTo(left, bottom - cut + 0.6f * u);
            tmpPath.lineTo(left, top + cut + 0.6f * u);
            tmpPath.close();
            fill.setColor(MatchThreeStyle.darken(color, 0.4f));
            canvas.drawPath(tmpPath, fill);

            // Block body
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
            fill.setColor(color);
            canvas.drawPath(tmpPath, fill);

            // Double ink contour (ink-heavy)
            float w1 = inkFor(Math.min(bw, bh));
            ink.setStrokeWidth(w1 * 1.8f);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(w1);
            canvas.drawPath(tmpPath, ink);
        }

        /** Outline width that scales with the shape: ink-heavy ratio ×1.6. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.13f * 1.6f;
            if (width < 1.1f * u) width = 1.1f * u;
            if (width > 2.6f * u) width = 2.6f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float left = margin;
            float right = w - margin;
            float bottom = top + height;
            float cut = 5f * u;

            // Shadow offset 0.6u (ink-heavy)
            tmpPath.reset();
            tmpPath.moveTo(left + cut, top + 0.6f * u);
            tmpPath.lineTo(right - cut, top + 0.6f * u);
            tmpPath.lineTo(right, top + cut + 0.6f * u);
            tmpPath.lineTo(right, bottom - cut + 0.6f * u);
            tmpPath.lineTo(right - cut, bottom + 0.6f * u);
            tmpPath.lineTo(left + cut, bottom + 0.6f * u);
            tmpPath.lineTo(left, bottom - cut + 0.6f * u);
            tmpPath.lineTo(left, top + cut + 0.6f * u);
            tmpPath.close();
            fill.setColor(MatchThreeStyle.darken(MatchThreeStyle.PANEL_BG, 0.35f));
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
            fill.setColor(MatchThreeStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);

            // Double ink contour
            ink.setStrokeWidth(2.8f * u);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(1.8f * u);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            float left = b.x;
            float right = b.x + b.width;
            float top = b.y + press;
            float bottom = b.y + b.height + press;
            float cut = b.height * 0.22f;

            // Shadow offset 0.6u
            tmpPath.reset();
            tmpPath.moveTo(left + cut, b.y + 0.6f * u);
            tmpPath.lineTo(right - cut, b.y + 0.6f * u);
            tmpPath.lineTo(right, b.y + cut + 0.6f * u);
            tmpPath.lineTo(right, b.y + b.height - cut + 0.6f * u);
            tmpPath.lineTo(right - cut, b.y + b.height + 0.6f * u);
            tmpPath.lineTo(left + cut, b.y + b.height + 0.6f * u);
            tmpPath.lineTo(left, b.y + b.height - cut + 0.6f * u);
            tmpPath.lineTo(left, b.y + cut + 0.6f * u);
            tmpPath.close();
            fill.setColor(MatchThreeStyle.darken(
                b.primary ? MatchThreeStyle.BUTTON_COLOR : MatchThreeStyle.PANEL_BG, 0.4f));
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
            fill.setColor(b.primary ? MatchThreeStyle.BUTTON_COLOR : MatchThreeStyle.PANEL_BG);
            canvas.drawPath(tmpPath, fill);

            // Double ink contour
            ink.setStrokeWidth(2.4f * u);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(1.6f * u);
            canvas.drawPath(tmpPath, ink);

            int contentColor = b.primary ? MatchThreeStyle.TEXT_LIGHT : MatchThreeStyle.TEXT_DARK;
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
            text.setTypeface(MatchThreeStyle.DISPLAY);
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

            fill.setColor(selected ? MatchThreeStyle.BUTTON_COLOR
                : MatchThreeStyle.darken(MatchThreeStyle.PANEL_BG, 0.08f));
            canvas.drawPath(tmpPath, fill);
            ink.setStrokeWidth(2.0f * u);
            canvas.drawPath(tmpPath, ink);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawPath(tmpPath, ink);

            text.setTypeface(MatchThreeStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? MatchThreeStyle.TEXT_LIGHT : MatchThreeStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(MatchThreeStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            // ink-heavy: stroke width ×1.6
            text.setStrokeWidth(size * 0.28f);
            text.setStrokeJoin(Paint.Join.ROUND);
            text.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        touchStartX = x;
                        touchStartY = y;
                        pick(x, y);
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
                        float dx = x - touchStartX;
                        float dy = y - touchStartY;
                        if (selRow >= 0 && (Math.abs(dx) > cellSize * 0.5f || Math.abs(dy) > cellSize * 0.5f)) {
                            int tr = selRow;
                            int tc = selCol;
                            if (Math.abs(dx) > Math.abs(dy)) {
                                tc += dx > 0f ? 1 : -1;
                            } else {
                                tr += dy > 0f ? 1 : -1;
                            }
                            if (tr >= 0 && tr < ROWS && tc >= 0 && tc < COLS) {
                                beginSwap(selRow, selCol, tr, tc, false);
                            }
                            selRow = -1;
                            selCol = -1;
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
                fill.setColor(MatchThreeStyle.withAlpha(p.color, (int) (255f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), fill);
                ink.setColor(MatchThreeStyle.withAlpha(MatchThreeStyle.INK_TEXT_DARK, (int) (220f * t)));
                ink.setStrokeWidth(0.8f * u);
                canvas.drawCircle(p.x, p.y, p.size * (0.5f + t * 0.5f), ink);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    MatchThreeStyle.withAlpha(MatchThreeStyle.BONUS_COLOR, (int) (255 * t.life)));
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
