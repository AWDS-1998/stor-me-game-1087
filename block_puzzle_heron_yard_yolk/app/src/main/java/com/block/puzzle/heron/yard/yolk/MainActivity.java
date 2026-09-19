package com.block.puzzle.heron.yard.yolk;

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
 * BLOCK PUZZLE - Rotate, drop, clear the lines.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * BlockPuzzleStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "BLOCK PUZZLE";
    private static final String GAME_TAGLINE = "Rotate, drop, clear the lines";
    private static final String PREFS_NAME = "block_puzzle_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int COLS = 10;
    private static final int ROWS = 18;

    /** 7 tetrominoes x 4 rotations, each a 4x4 bit mask (bit 0x8000 = top left). */
    private static final int[][] SHAPES = {
        {0x0F00, 0x2222, 0x00F0, 0x4444},
        {0x6600, 0x6600, 0x6600, 0x6600},
        {0x4E00, 0x4640, 0x0E40, 0x4C40},
        {0x6C00, 0x4620, 0x06C0, 0x8C40},
        {0xC600, 0x2640, 0x0C60, 0x4C80},
        {0x8E00, 0x6440, 0x0E20, 0x44C0},
        {0x2E00, 0x4460, 0x0E80, 0xC440}
    };
    /** Line payouts follow the classic single / double / triple / quad curve. */
    private static final int[] LINE_SCORE = {0, 40, 100, 300, 1200};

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
        private final int[][] board = new int[ROWS][COLS];
        private float cellSize, boardLeft, boardTop;
        private int pieceKind, pieceRot, pieceCol, pieceRow, nextKind, holdKind;
        private boolean holdUsed;
        private float fallTimer, lockTimer, clearFlash;
        private final boolean[] clearing = new boolean[ROWS];
        private int clearingCount, lines, level, combo;
        private float touchStartX, touchStartY, touchStartClock, lastStepX, lastStepY;
        private boolean dragMoved;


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
                BlockPuzzleStyle.SKY_TOP, BlockPuzzleStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(BlockPuzzleStyle.INK_TEXT_DARK);
            cellSize = Math.min(w * 0.86f / COLS, h * 0.60f / ROWS);
            boardLeft = (w - cellSize * COLS) / 2f;
            boardTop = h * 0.22f;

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
            for (int r = 0; r < ROWS; r++) {
                clearing[r] = false;
                for (int c = 0; c < COLS; c++) {
                    board[r][c] = 0;
                }
            }
            lines = 0;
            level = 1;
            combo = 0;
            clearingCount = 0;
            clearFlash = 0f;
            holdKind = -1;
            holdUsed = false;
            nextKind = random.nextInt(SHAPES.length);
            spawnPiece();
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
         * Gravity per row. Even at the hard floor (0.09s per row) a piece needs ~1.6s
         * to cross the 18 row board, which is enough time to slide it anywhere - the
         * pressure comes from stacking, never from a drop the player cannot answer.
         */
        private float fallInterval() {
            float base = difficulty == 0 ? 0.85f : difficulty == 2 ? 0.45f : 0.62f;
            float step = difficulty == 0 ? 0.05f : difficulty == 2 ? 0.035f : 0.042f;
            float value = base - (level - 1) * step;
            return Math.max(value, 0.09f);
        }

        private float lockDelay() {
            return difficulty == 2 ? 0.28f : 0.45f;
        }

        private int linesPerLevel() {
            return difficulty == 0 ? 12 : difficulty == 2 ? 7 : 10;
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
            if (clearingCount > 0) {
                clearFlash -= dt * 3.4f;
                if (clearFlash <= 0f) {
                    applyClears();
                }
                return;
            }
            fallTimer -= dt;
            if (fallTimer <= 0f) {
                fallTimer = fallInterval();
                if (canPlace(pieceRow + 1, pieceCol, pieceRot)) {
                    pieceRow++;
                    lockTimer = 0f;
                } else {
                    lockTimer += fallInterval();
                    if (lockTimer >= lockDelay()) {
                        lockPiece();
                    }
                }
            }
        }

        /** Idle animation behind the main menu. */
        private void updateAttract(float dt) {
            clearFlash *= 0.94f;
        }

        private boolean filled(int kind, int rot, int r, int c) {
            return (SHAPES[kind][rot] & (0x8000 >> (r * 4 + c))) != 0;
        }

        private boolean canPlace(int row, int col, int rot) {
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    if (!filled(pieceKind, rot, r, c)) {
                        continue;
                    }
                    int br = row + r;
                    int bc = col + c;
                    if (bc < 0 || bc >= COLS || br >= ROWS) {
                        return false;
                    }
                    if (br >= 0 && board[br][bc] != 0) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void spawnPiece() {
            pieceKind = nextKind;
            nextKind = random.nextInt(SHAPES.length);
            pieceRot = 0;
            pieceRow = -1;
            pieceCol = COLS / 2 - 2;
            fallTimer = fallInterval();
            lockTimer = 0f;
            holdUsed = false;
            if (!canPlace(pieceRow, pieceCol, pieceRot)) {
                shake = 4f * u;
                endGame();
            }
        }

        private void move(int delta) {
            if (canPlace(pieceRow, pieceCol + delta, pieceRot)) {
                pieceCol += delta;
                lockTimer = 0f;
                // sliding is silent on purpose: one tick per cell is exhausting
            }
        }

        /** Rotation with the usual wall kicks, so spins next to a wall still work. */
        private void rotate() {
            int next = (pieceRot + 1) % 4;
            int[] kicks = {0, -1, 1, -2, 2};
            for (int i = 0; i < kicks.length; i++) {
                if (canPlace(pieceRow, pieceCol + kicks[i], next)) {
                    pieceCol += kicks[i];
                    pieceRot = next;
                    lockTimer = 0f;
                    sfx.play(soundOn, Sfx.WHOOSH, 1.5f);
                    return;
                }
            }
        }

        private void softDrop() {
            if (canPlace(pieceRow + 1, pieceCol, pieceRot)) {
                pieceRow++;
                score += 1;
                fallTimer = fallInterval();
            }
        }

        private void hardDrop() {
            int drop = 0;
            while (canPlace(pieceRow + 1, pieceCol, pieceRot)) {
                pieceRow++;
                drop++;
            }
            score += drop * 2;
            sfx.play(soundOn, Sfx.LAND, 0.9f);
            lockPiece();
        }

        private void holdPiece() {
            if (holdUsed) {
                return;
            }
            int previous = holdKind;
            holdKind = pieceKind;
            holdUsed = true;
            if (previous < 0) {
                spawnPiece();
            } else {
                pieceKind = previous;
                pieceRot = 0;
                pieceRow = -1;
                pieceCol = COLS / 2 - 2;
                if (!canPlace(pieceRow, pieceCol, pieceRot)) {
                    endGame();
                }
            }
            holdUsed = true;
            sfx.play(soundOn, Sfx.CLICK, 0.8f);
        }

        private int ghostRow() {
            int row = pieceRow;
            while (canPlace(row + 1, pieceCol, pieceRot)) {
                row++;
            }
            return row;
        }

        private void lockPiece() {
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    if (!filled(pieceKind, pieceRot, r, c)) {
                        continue;
                    }
                    int br = pieceRow + r;
                    int bc = pieceCol + c;
                    if (br >= 0 && br < ROWS && bc >= 0 && bc < COLS) {
                        board[br][bc] = pieceKind + 1;
                    }
                }
            }
            burst(boardLeft + (pieceCol + 2) * cellSize, boardTop + (pieceRow + 2) * cellSize,
                pieceColor(pieceKind + 1), 8);
            clearingCount = 0;
            for (int r = 0; r < ROWS; r++) {
                boolean full = true;
                for (int c = 0; c < COLS; c++) {
                    if (board[r][c] == 0) {
                        full = false;
                        break;
                    }
                }
                clearing[r] = full;
                if (full) {
                    clearingCount++;
                }
            }
            if (clearingCount > 0) {
                clearFlash = 1f;
                sfx.play(soundOn, clearingCount >= 4 ? Sfx.POWER : Sfx.POP,
                    clearingCount >= 4 ? 1f : 1f + clearingCount * 0.12f);
            } else {
                combo = 0;
                sfx.play(soundOn, Sfx.LAND, 1.1f);
                spawnPiece();
            }
        }

        private void applyClears() {
            int cleared = clearingCount;
            for (int r = ROWS - 1; r >= 0; r--) {
                if (!clearing[r]) {
                    continue;
                }
                for (int rr = r; rr > 0; rr--) {
                    for (int c = 0; c < COLS; c++) {
                        board[rr][c] = board[rr - 1][c];
                        clearing[rr] = clearing[rr - 1];
                    }
                }
                for (int c = 0; c < COLS; c++) {
                    board[0][c] = 0;
                }
                clearing[0] = false;
                r++;
            }
            combo++;
            int gain = LINE_SCORE[Math.min(cleared, 4)] * level + (combo - 1) * 50;
            score += gain;
            lines += cleared;
            popText(w / 2f, boardTop + h * 0.18f,
                cleared >= 4 ? "QUAD +" + gain : "+" + gain);
            int target = 1 + lines / linesPerLevel();
            if (target > level) {
                level = target;
                popText(w / 2f, boardTop + h * 0.10f, "LEVEL " + level);
                sfx.play(soundOn, Sfx.POWER);
            }
            clearingCount = 0;
            for (int r = 0; r < ROWS; r++) {
                clearing[r] = false;
            }
            spawnPiece();
        }

        private int pieceColor(int value) {
            switch ((value - 1) % 7) {
                case 0: return BlockPuzzleStyle.PROP_COLOR;
                case 1: return BlockPuzzleStyle.BONUS_COLOR;
                case 2: return BlockPuzzleStyle.PROP_ALT;
                case 3: return BlockPuzzleStyle.HERO_COLOR;
                case 4: return BlockPuzzleStyle.SCENE_FAR;
                case 5: return BlockPuzzleStyle.DANGER_COLOR;
                default: return BlockPuzzleStyle.HERO_SHADE;
            }
        }

        // --- game specific drawing ---
        private void drawPieceCell(Canvas canvas, int row, int col, int value, boolean ghost) {
            if (row < 0) {
                return;
            }
            float x = boardLeft + col * cellSize;
            float y = boardTop + row * cellSize;
            if (ghost) {
                fill.setColor(BlockPuzzleStyle.withAlpha(pieceColor(value), 50));
                tmpRect.set(x + 1.5f * u, y + 1.5f * u, x + cellSize - 1.5f * u, y + cellSize - 1.5f * u);
                canvas.drawRoundRect(tmpRect, cellSize * 0.35f, cellSize * 0.35f, fill);
                return;
            }
            // Fat rounded clay cell
            drawBlock(canvas, x + 1f * u, y + 1f * u, x + cellSize - 1f * u, y + cellSize - 1f * u,
                pieceColor(value), cellSize * 0.35f);
        }

        private void drawMiniPiece(Canvas canvas, int kind, float cx, float cy, float size) {
            if (kind < 0) {
                return;
            }
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    if ((SHAPES[kind][0] & (0x8000 >> (r * 4 + c))) == 0) {
                        continue;
                    }
                    float x = cx + (c - 1.5f) * size;
                    float y = cy + (r - 1f) * size;
                    drawBlock(canvas, x, y, x + size - 1f * u, y + size - 1f * u,
                        pieceColor(kind + 1), size * 0.35f);
                }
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
            // Soft clay dough blobs with squishy oscillations
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.SCENE_FAR, 85));
            for (int i = 0; i < 6; i++) {
                float bx = w * (0.15f + (i % 3) * 0.35f);
                float by = h * 0.14f + (i / 3) * h * 0.35f + (float) Math.sin(clock * 0.7f + i) * 5f * u;
                float rx = (13f + (i % 2) * 3f) * u;
                float ry = (10f + (i % 3) * 2f) * u;
                tmpRect.set(bx - rx, by - ry, bx + rx, by + ry);
                canvas.drawOval(tmpRect, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            // Fat rounded clay board enclosure
            tmpRect.set(boardLeft - 3f * u, boardTop - 3f * u,
                boardLeft + COLS * cellSize + 3f * u, boardTop + ROWS * cellSize + 3f * u);
            fill.setColor(BlockPuzzleStyle.SCENE_NEAR);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, fill);
            ink.setStrokeWidth(1.4f * u);
            canvas.drawRoundRect(tmpRect, 8f * u, 8f * u, ink);

            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, 25));
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (board[r][c] != 0) {
                        continue;
                    }
                    float x = boardLeft + c * cellSize;
                    float y = boardTop + r * cellSize;
                    tmpRect.set(x + 1.5f * u, y + 1.5f * u, x + cellSize - 1.5f * u, y + cellSize - 1.5f * u);
                    canvas.drawRoundRect(tmpRect, cellSize * 0.32f, cellSize * 0.32f, fill);
                }
            }
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (board[r][c] == 0) {
                        continue;
                    }
                    if (clearing[r] && clearFlash > 0f) {
                        float x = boardLeft + c * cellSize;
                        float y = boardTop + r * cellSize;
                        fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT,
                            (int) (255 * Math.min(1f, clearFlash))));
                        tmpRect.set(x, y, x + cellSize, y + cellSize);
                        canvas.drawRoundRect(tmpRect, cellSize * 0.35f, cellSize * 0.35f, fill);
                        continue;
                    }
                    drawPieceCell(canvas, r, c, board[r][c], false);
                }
            }
            if (state == STATE_PLAY && clearingCount == 0) {
                int ghost = ghostRow();
                for (int r = 0; r < 4; r++) {
                    for (int c = 0; c < 4; c++) {
                        if (!filled(pieceKind, pieceRot, r, c)) {
                            continue;
                        }
                        drawPieceCell(canvas, ghost + r, pieceCol + c, pieceKind + 1, true);
                        drawPieceCell(canvas, pieceRow + r, pieceCol + c, pieceKind + 1, false);
                    }
                }
            }
            float boxSize = cellSize * 0.62f;
            float previewY = boardTop - 9f * u;
            text.setTypeface(BlockPuzzleStyle.BODY);
            text.setTextSize(3.4f * u);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(BlockPuzzleStyle.TEXT_LIGHT);
            canvas.drawText("HOLD", boardLeft + 8f * u, previewY - 6f * u, text);
            canvas.drawText("NEXT", boardLeft + COLS * cellSize - 8f * u, previewY - 6f * u, text);
            drawMiniPiece(canvas, holdKind, boardLeft + 8f * u, previewY, boxSize);
            drawMiniPiece(canvas, nextKind, boardLeft + COLS * cellSize - 8f * u, previewY, boxSize);
        }

        // wide-hud: Full-width top banner with divider ticks, score centred, extras flanking
        private void drawHud(Canvas canvas) {
            if (state == STATE_MENU) {
                return;
            }
            float hudHeight = 18.5f * u;
            // Full-width banner background
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.INK_TEXT_DARK, 190));
            canvas.drawRect(0f, 0f, w, hudHeight, fill);

            // Bottom clay rim highlight
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.BUTTON_COLOR, 130));
            canvas.drawRect(0f, hudHeight - 1.4f * u, w, hudHeight, fill);

            // Flanking vertical divider ticks
            ink.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, 120));
            ink.setStrokeWidth(1.2f * u);
            canvas.drawLine(w * 0.28f, 3f * u, w * 0.28f, hudHeight - 4f * u, ink);
            canvas.drawLine(w * 0.72f, 3f * u, w * 0.72f, hudHeight - 4f * u, ink);
            ink.setColor(BlockPuzzleStyle.INK_TEXT_DARK);

            // Score centered
            drawScorePill(canvas, String.valueOf(score));

            // Flanking extras: Level on left, Lines on right
            text.setTypeface(BlockPuzzleStyle.DISPLAY);
            text.setTextSize(4.2f * u);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(BlockPuzzleStyle.TEXT_LIGHT);
            canvas.drawText("LV " + level, w * 0.14f, 11.5f * u, text);
            canvas.drawText(lines + " L", w * 0.86f, 11.5f * u, text);

            if (state == STATE_PLAY) {
                drawButton(canvas, pauseButton);
            }
        }

        /** Score chip, keeps the number readable over any background. */
        private void drawScorePill(Canvas canvas, String value) {
            text.setTypeface(BlockPuzzleStyle.SCORE);
            text.setTextSize(11.5f * u);
            text.setTextAlign(Paint.Align.CENTER);
            drawOutlinedText(canvas, value, w / 2f, 13.5f * u, 11.5f * u, BlockPuzzleStyle.TEXT_LIGHT);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.INK_TEXT_DARK, 65));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    BlockPuzzleStyle.BUTTON_COLOR);
                text.setTypeface(BlockPuzzleStyle.BODY);
                text.setColor(BlockPuzzleStyle.TEXT_DARK);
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
                    BlockPuzzleStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? BlockPuzzleStyle.BONUS_COLOR : BlockPuzzleStyle.DANGER_COLOR);
                text.setTypeface(BlockPuzzleStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(BlockPuzzleStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, BlockPuzzleStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(BlockPuzzleStyle.DISPLAY);
            text.setColor(BlockPuzzleStyle.TEXT_DARK);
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
                fill.setColor(BlockPuzzleStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                ink.setStrokeWidth(r * 0.18f);
                canvas.drawCircle(ex, cy, r, ink);
                if (dizzy) {
                    ink.setStrokeWidth(r * 0.22f);
                    canvas.drawLine(ex - r * 0.5f, cy - r * 0.5f, ex + r * 0.5f, cy + r * 0.5f, ink);
                    canvas.drawLine(ex - r * 0.5f, cy + r * 0.5f, ex + r * 0.5f, cy - r * 0.5f, ink);
                } else {
                    fill.setColor(BlockPuzzleStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.46f, fill);
                    fill.setColor(BlockPuzzleStyle.TEXT_LIGHT);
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
            ink.setStrokeWidth(r * 0.28f);
            canvas.drawPath(tmpPath, ink);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        private void drawBlock(Canvas canvas, float left, float top, float right, float bottom,
                               int color, float radius) {
            float r = Math.min(radius, Math.min(right - left, bottom - top) * 0.38f);
            // Deep soft clay shadow offset down
            tmpRect.set(left, top + 1.8f * u, right, bottom + 1.8f * u);
            fill.setColor(BlockPuzzleStyle.darken(color, 0.42f));
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Clay body
            tmpRect.set(left, top, right, bottom);
            fill.setColor(color);
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Thick puffy inner clay highlight
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, 90));
            tmpRect.set(left + r * 0.4f, top + r * 0.3f, right - r * 0.4f, top + (bottom - top) * 0.42f);
            canvas.drawRoundRect(tmpRect, r * 0.5f, r * 0.5f, fill);

            // Subtle clay contour
            tmpRect.set(left, top, right, bottom);
            ink.setStrokeWidth(inkFor(Math.min(right - left, bottom - top)));
            canvas.drawRoundRect(tmpRect, r, r, ink);
        }

        /** Outline width that scales with the shape: subtle for clay-soft. */
        private float inkFor(float shapeSize) {
            float width = shapeSize * 0.08f;
            if (width < 0.6f * u) width = 0.6f * u;
            if (width > 1.2f * u) width = 1.2f * u;
            return width;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            float r = 10f * u; // pill shape clay panel
            // Deep soft shadow
            tmpRect.set(margin, top + 2.2f * u, w - margin, top + height + 2.2f * u);
            fill.setColor(BlockPuzzleStyle.darken(BlockPuzzleStyle.PANEL_BG, 0.32f));
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Clay surface
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(BlockPuzzleStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Thick inner puffy highlight
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, 70));
            tmpRect.set(margin + 4f * u, top + 2.5f * u, w - margin - 4f * u, top + 8f * u);
            canvas.drawRoundRect(tmpRect, 3f * u, 3f * u, fill);

            tmpRect.set(margin, top, w - margin, top + height);
            ink.setStrokeWidth(1.3f * u);
            canvas.drawRoundRect(tmpRect, r, r, ink);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            float r = b.height * 0.44f; // pill shape clay button
            // Deep bottom shadow
            tmpRect.set(b.x, b.y + 2.2f * u, b.x + b.width, b.y + b.height + 2.2f * u);
            fill.setColor(BlockPuzzleStyle.darken(
                b.primary ? BlockPuzzleStyle.BUTTON_COLOR : BlockPuzzleStyle.PANEL_BG, 0.4f));
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Body
            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? BlockPuzzleStyle.BUTTON_COLOR : BlockPuzzleStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, r, r, fill);

            // Thick inner highlight strip
            fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, 65));
            tmpRect.set(b.x + r * 0.5f, b.y + press + 1.2f * u, b.x + b.width - r * 0.5f, b.y + press + b.height * 0.38f);
            canvas.drawRoundRect(tmpRect, r * 0.3f, r * 0.3f, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawRoundRect(tmpRect, r, r, ink);

            int contentColor = b.primary ? BlockPuzzleStyle.TEXT_LIGHT : BlockPuzzleStyle.TEXT_DARK;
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
            text.setTypeface(BlockPuzzleStyle.DISPLAY);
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
            float r = b.height * 0.42f;
            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? BlockPuzzleStyle.BUTTON_COLOR
                : BlockPuzzleStyle.darken(BlockPuzzleStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, r, r, fill);
            ink.setStrokeWidth(1.2f * u);
            canvas.drawRoundRect(tmpRect, r, r, ink);
            text.setTypeface(BlockPuzzleStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? BlockPuzzleStyle.TEXT_LIGHT : BlockPuzzleStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(BlockPuzzleStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.18f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        touchStartClock = clock;
                        lastStepX = x;
                        lastStepY = y;
                        dragMoved = false;
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (state == STATE_PLAY) {
                        while (x - lastStepX > cellSize) {
                            move(1);
                            lastStepX += cellSize;
                            dragMoved = true;
                        }
                        while (lastStepX - x > cellSize) {
                            move(-1);
                            lastStepX -= cellSize;
                            dragMoved = true;
                        }
                        while (y - lastStepY > cellSize) {
                            softDrop();
                            lastStepY += cellSize;
                            dragMoved = true;
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state == STATE_PLAY && !pauseButton.hit(x, y)) {
                        float dx = x - touchStartX;
                        float dy = y - touchStartY;
                        float held = clock - touchStartClock;
                        if (!dragMoved && Math.abs(dx) < cellSize * 0.6f
                            && Math.abs(dy) < cellSize * 0.6f && held < 0.3f) {
                            if (y < boardTop - 3f * u && x < w / 2f) {
                                holdPiece();
                            } else {
                                rotate();
                            }
                        } else if (dy > 10f * u && Math.abs(dy) > Math.abs(dx) * 1.6f && held < 0.4f) {
                            hardDrop();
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
                fill.setColor(BlockPuzzleStyle.withAlpha(p.color, (int) (255f * t)));
                canvas.drawCircle(p.x, p.y, p.size * (0.6f + t * 0.6f), fill);
                fill.setColor(BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.TEXT_LIGHT, (int) (160f * t)));
                canvas.drawCircle(p.x, p.y - p.size * 0.2f, p.size * 0.25f, fill);
            }
        }

        private void drawFloaters(Canvas canvas) {
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    BlockPuzzleStyle.withAlpha(BlockPuzzleStyle.BONUS_COLOR, (int) (255 * t.life)));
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
