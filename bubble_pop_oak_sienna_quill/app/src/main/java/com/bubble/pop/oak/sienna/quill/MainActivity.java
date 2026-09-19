package com.bubble.pop.oak.sienna.quill;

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
 * BUBBLE POP - aim, shoot, match three or more.
 *
 * TEMPLATE LAYOUT (identical in every game of this catalogue, so a reskin or a
 * code pass can find the same things in the same place):
 *   1. Config          2. Activity lifecycle   3. View + state
 *   4. Layout          5. Session control      6. Update (game specific)
 *   7. Draw            8. Cartoon toolkit      9. Entities / FX / storage
 *
 * Not a single colour or typeface is written here: everything comes from
 * BubblePopStyle, which is the only file the reskin engine rewrites.
 */
public class MainActivity extends Activity {

    // ============================================================
    // 1. CONFIG
    // ============================================================

    private static final String GAME_TITLE = "BUBBLE POP";
    private static final String GAME_TAGLINE = "Match three, clear the ceiling";
    private static final String PREFS_NAME = "bubble_pop_save";
    private static final String KEY_BEST = "best_";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_SOUND = "sound_on";

    private static final int STATE_MENU = 0;
    private static final int STATE_PLAY = 1;
    private static final int STATE_PAUSED = 2;
    private static final int STATE_OVER = 3;

    private static final String[] DIFFICULTY_NAMES = {"EASY", "NORMAL", "HARD"};

    private static final int COLS = 9;
    private static final int ROWS = 13;
    private static final int EMPTY = -1;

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

        // --- board ---
        private final int[][] grid = new int[ROWS][COLS];
        private boolean firstRowOffset;
        private float bubbleRadius;
        private float rowHeight;
        private float boardTop;
        private float boardLeft;
        private float shooterY;
        private float deathLineY;
        private int shotsUntilPush;

        // --- shooting ---
        private int currentColor;
        private int nextColor;
        private boolean flying;
        private float flyX, flyY, flyVX, flyVY;
        private float aimAngle = -1.5707964f;
        private boolean aiming;
        private float shooterMood;

        // --- fx ---
        private final List<Particle> particles = new ArrayList<Particle>();
        private final List<FallingBubble> falling = new ArrayList<FallingBubble>();
        private final List<FloatingText> floaters = new ArrayList<FloatingText>();
        private float shake;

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
            bubbleRadius = w / (COLS * 2f + 1f);
            rowHeight = bubbleRadius * 1.72f;
            boardTop = 20f * u;
            boardLeft = (w - COLS * bubbleRadius * 2f) / 2f;
            shooterY = h - 16f * u;
            deathLineY = shooterY - 12f * u;
            skyPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                BubblePopStyle.SKY_TOP, BubblePopStyle.SKY_BOTTOM, Shader.TileMode.CLAMP));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setColor(BubblePopStyle.INK_TEXT_DARK);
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
            falling.clear();
            floaters.clear();
            score = 0;
            newRecord = false;
            shake = 0f;
            flying = false;
            aiming = false;
            aimAngle = -1.5707964f;
            shooterMood = 0f;
            firstRowOffset = false;
            shotsUntilPush = shotsPerPush();

            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    grid[r][c] = EMPTY;
                }
            }
            for (int r = 0; r < startRows(); r++) {
                fillRow(r);
            }
            currentColor = randomBoardColor();
            nextColor = randomBoardColor();
        }

        private void startGame() {
            resetWorld();
            state = STATE_PLAY;
            sfx.play(soundOn, Sfx.POWER);
        }

        private void endGame() {
            state = STATE_OVER;
            shake = 4f * u;
            if (score > best) {
                best = score;
                newRecord = true;
                saveBest();
            }
            sfx.play(soundOn, Sfx.FAIL);
        }

        // --- difficulty curve -------------------------------------------------
        private int colorCount() {
            if (difficulty == 0) return 3;
            if (difficulty == 2) return 5;
            return 4;
        }

        private int startRows() {
            if (difficulty == 0) return 4;
            if (difficulty == 2) return 6;
            return 5;
        }

        private int shotsPerPush() {
            if (difficulty == 0) return 9;
            if (difficulty == 2) return 5;
            return 7;
        }

        private float shotSpeed() {
            return 150f * u;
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
            for (int i = falling.size() - 1; i >= 0; i--) {
                FallingBubble b = falling.get(i);
                b.vy += 260f * u * dt;
                b.x += b.vx * dt;
                b.y += b.vy * dt;
                if (b.y - bubbleRadius > h) {
                    falling.remove(i);
                }
            }
            if (shake > 0f) {
                shake -= shake * 6f * dt;
                if (shake < 0.2f) shake = 0f;
            }
            shooterMood += (0f - shooterMood) * 3f * dt;

            if (state == STATE_MENU) {
                aimAngle = -1.5707964f + (float) Math.sin(clock * 1.2f) * 0.5f;
                return;
            }
            if (state != STATE_PLAY || !flying) {
                return;
            }

            int steps = 4;
            float stepDt = dt / steps;
            for (int s = 0; s < steps && flying; s++) {
                flyX += flyVX * stepDt;
                flyY += flyVY * stepDt;
                if (flyX < bubbleRadius) {
                    flyX = bubbleRadius;
                    flyVX = -flyVX;
                } else if (flyX > w - bubbleRadius) {
                    flyX = w - bubbleRadius;
                    flyVX = -flyVX;
                }
                if (flyY <= boardTop + bubbleRadius) {
                    attachBubble();
                    return;
                }
                if (hitsAnyBubble()) {
                    attachBubble();
                    return;
                }
            }
        }

        private boolean hitsAnyBubble() {
            float threshold = bubbleRadius * 1.82f;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (grid[r][c] == EMPTY) {
                        continue;
                    }
                    float dx = cellX(r, c) - flyX;
                    float dy = cellY(r) - flyY;
                    if (dx * dx + dy * dy < threshold * threshold) {
                        return true;
                    }
                }
            }
            return false;
        }

        private void attachBubble() {
            int bestRow = -1;
            int bestCol = -1;
            float bestDistance = Float.MAX_VALUE;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < columnsInRow(r); c++) {
                    if (grid[r][c] != EMPTY) {
                        continue;
                    }
                    if (r > 0 && !hasFilledNeighbour(r, c)) {
                        continue;
                    }
                    float dx = cellX(r, c) - flyX;
                    float dy = cellY(r) - flyY;
                    float distance = dx * dx + dy * dy;
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        bestRow = r;
                        bestCol = c;
                    }
                }
            }
            flying = false;
            if (bestRow < 0) {
                return;
            }
            grid[bestRow][bestCol] = currentColor;
            sfx.play(soundOn, Sfx.LAND, 1.2f);

            List<int[]> cluster = collectCluster(bestRow, bestCol);
            if (cluster.size() >= 3) {
                for (int i = 0; i < cluster.size(); i++) {
                    int[] cell = cluster.get(i);
                    popCell(cell[0], cell[1], false);
                }
                score += cluster.size() * 10;
                shooterMood = 1f;
                FloatingText t = new FloatingText();
                t.x = flyX;
                t.y = flyY - 6f * u;
                t.life = 1f;
                t.label = "+" + (cluster.size() * 10);
                floaters.add(t);
                dropOrphans();
                sfx.play(soundOn, Sfx.POP);
            }

            advanceShot();
        }

        private void advanceShot() {
            currentColor = nextColor;
            nextColor = randomBoardColor();
            shotsUntilPush--;
            if (shotsUntilPush <= 0) {
                pushRow();
                shotsUntilPush = shotsPerPush();
            }
            if (reachedDeathLine()) {
                endGame();
            }
        }

        private void popCell(int row, int col, boolean drop) {
            int color = grid[row][col];
            if (color == EMPTY) {
                return;
            }
            grid[row][col] = EMPTY;
            if (drop) {
                FallingBubble b = new FallingBubble();
                b.x = cellX(row, col);
                b.y = cellY(row);
                b.color = color;
                b.vx = (random.nextFloat() - 0.5f) * 20f * u;
                b.vy = -10f * u;
                falling.add(b);
            } else {
                burst(cellX(row, col), cellY(row), boardColor(color), 9);
            }
        }

        private List<int[]> collectCluster(int row, int col) {
            List<int[]> found = new ArrayList<int[]>();
            boolean[][] seen = new boolean[ROWS][COLS];
            List<int[]> stack = new ArrayList<int[]>();
            stack.add(new int[]{row, col});
            seen[row][col] = true;
            int color = grid[row][col];
            while (!stack.isEmpty()) {
                int[] cell = stack.remove(stack.size() - 1);
                found.add(cell);
                int[][] neighbours = neighbours(cell[0], cell[1]);
                for (int i = 0; i < neighbours.length; i++) {
                    int nr = neighbours[i][0];
                    int nc = neighbours[i][1];
                    if (!inBounds(nr, nc) || seen[nr][nc] || grid[nr][nc] != color) {
                        continue;
                    }
                    seen[nr][nc] = true;
                    stack.add(new int[]{nr, nc});
                }
            }
            return found;
        }

        private void dropOrphans() {
            boolean[][] anchored = new boolean[ROWS][COLS];
            List<int[]> stack = new ArrayList<int[]>();
            for (int c = 0; c < columnsInRow(0); c++) {
                if (grid[0][c] != EMPTY) {
                    anchored[0][c] = true;
                    stack.add(new int[]{0, c});
                }
            }
            while (!stack.isEmpty()) {
                int[] cell = stack.remove(stack.size() - 1);
                int[][] neighbours = neighbours(cell[0], cell[1]);
                for (int i = 0; i < neighbours.length; i++) {
                    int nr = neighbours[i][0];
                    int nc = neighbours[i][1];
                    if (!inBounds(nr, nc) || anchored[nr][nc] || grid[nr][nc] == EMPTY) {
                        continue;
                    }
                    anchored[nr][nc] = true;
                    stack.add(new int[]{nr, nc});
                }
            }
            int dropped = 0;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (grid[r][c] != EMPTY && !anchored[r][c]) {
                        popCell(r, c, true);
                        dropped++;
                    }
                }
            }
            if (dropped > 0) {
                score += dropped * 20;
                shake = 1.8f * u;
            }
        }

        private void pushRow() {
            for (int r = ROWS - 1; r > 0; r--) {
                for (int c = 0; c < COLS; c++) {
                    grid[r][c] = grid[r - 1][c];
                }
            }
            firstRowOffset = !firstRowOffset;
            fillRow(0);
            shake = 2.2f * u;
            sfx.play(soundOn, Sfx.HIT, 0.9f);
        }

        private void fillRow(int row) {
            int columns = columnsInRow(row);
            for (int c = 0; c < columns; c++) {
                grid[row][c] = randomBoardColor();
            }
            for (int c = columns; c < COLS; c++) {
                grid[row][c] = EMPTY;
            }
        }

        private boolean reachedDeathLine() {
            for (int r = ROWS - 1; r >= 0; r--) {
                for (int c = 0; c < COLS; c++) {
                    if (grid[r][c] != EMPTY && cellY(r) + bubbleRadius >= deathLineY) {
                        return true;
                    }
                }
            }
            return false;
        }

        private void shoot(float targetX, float targetY) {
            if (flying || state != STATE_PLAY) {
                return;
            }
            float dx = targetX - w / 2f;
            float dy = targetY - shooterY;
            if (dy > -4f * u) {
                dy = -4f * u;
            }
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            flyVX = dx / length * shotSpeed();
            flyVY = dy / length * shotSpeed();
            flyX = w / 2f;
            flyY = shooterY;
            flying = true;
            shooterMood = 0.6f;
            sfx.play(soundOn, Sfx.WHOOSH, 1.2f);
        }

        // --- hex grid helpers -------------------------------------------------
        private int columnsInRow(int row) {
            return isOffsetRow(row) ? COLS - 1 : COLS;
        }

        private boolean isOffsetRow(int row) {
            return ((row + (firstRowOffset ? 1 : 0)) % 2) == 1;
        }

        private float cellX(int row, int col) {
            return boardLeft + bubbleRadius + col * bubbleRadius * 2f
                + (isOffsetRow(row) ? bubbleRadius : 0f);
        }

        private float cellY(int row) {
            return boardTop + bubbleRadius + row * rowHeight;
        }

        private boolean inBounds(int row, int col) {
            return row >= 0 && row < ROWS && col >= 0 && col < columnsInRow(row);
        }

        private boolean hasFilledNeighbour(int row, int col) {
            int[][] neighbours = neighbours(row, col);
            for (int i = 0; i < neighbours.length; i++) {
                int nr = neighbours[i][0];
                int nc = neighbours[i][1];
                if (inBounds(nr, nc) && grid[nr][nc] != EMPTY) {
                    return true;
                }
            }
            return false;
        }

        private int[][] neighbours(int row, int col) {
            if (isOffsetRow(row)) {
                return new int[][]{
                    {row, col - 1}, {row, col + 1},
                    {row - 1, col}, {row - 1, col + 1},
                    {row + 1, col}, {row + 1, col + 1}};
            }
            return new int[][]{
                {row, col - 1}, {row, col + 1},
                {row - 1, col - 1}, {row - 1, col},
                {row + 1, col - 1}, {row + 1, col}};
        }

        private int randomBoardColor() {
            return random.nextInt(colorCount());
        }

        private int boardColor(int index) {
            if (index == 0) return BubblePopStyle.PROP_COLOR;
            if (index == 1) return BubblePopStyle.PROP_ALT;
            if (index == 2) return BubblePopStyle.BONUS_COLOR;
            if (index == 3) return BubblePopStyle.HERO_COLOR;
            return BubblePopStyle.DANGER_COLOR;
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
            // 4 stacked paper cutout horizon waves with offset shadows (paper-cut)
            for (int i = 0; i < 4; i++) {
                float baseY = h * (0.35f + i * 0.16f);
                int color = (i % 2 == 0) ? BubblePopStyle.SCENE_FAR : BubblePopStyle.SCENE_NEAR;
                // Paper drop shadow
                fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 40));
                tmpRect.set(-10f * u, baseY + 1.8f * u, w + 10f * u, h + 20f * u);
                canvas.drawRoundRect(tmpRect, 12f * u, 12f * u, fill);
                // Paper layer
                fill.setColor(BubblePopStyle.darken(color, i * 0.08f));
                tmpRect.set(-10f * u, baseY, w + 10f * u, h + 20f * u);
                canvas.drawRoundRect(tmpRect, 12f * u, 12f * u, fill);
            }
        }

        private void drawWorld(Canvas canvas) {
            // ceiling
            fill.setColor(BubblePopStyle.SCENE_NEAR);
            tmpRect.set(-4f * u, boardTop - 8f * u, w + 4f * u, boardTop);
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);

            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < columnsInRow(r); c++) {
                    if (grid[r][c] == EMPTY) {
                        continue;
                    }
                    drawBubble(canvas, cellX(r, c), cellY(r), bubbleRadius, grid[r][c],
                        (r + c) % 7 == 0);
                }
            }
            for (int i = 0; i < falling.size(); i++) {
                FallingBubble b = falling.get(i);
                drawBubble(canvas, b.x, b.y, bubbleRadius, b.color, false);
            }
            if (flying) {
                drawBubble(canvas, flyX, flyY, bubbleRadius, currentColor, false);
            }

            // death line
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.DANGER_COLOR, 120));
            for (float x = 2f * u; x < w; x += 6f * u) {
                canvas.drawRect(x, deathLineY - 0.5f * u, x + 3f * u, deathLineY + 0.5f * u, fill);
            }

            if (state == STATE_PLAY && !flying) {
                drawAim(canvas);
            }
            drawShooter(canvas);
            for (int i = 0; i < floaters.size(); i++) {
                FloatingText t = floaters.get(i);
                text.setTypeface(BubblePopStyle.DISPLAY);
                text.setTextAlign(Paint.Align.CENTER);
                drawOutlinedText(canvas, t.label, t.x, t.y, 6f * u,
                    BubblePopStyle.withAlpha(BubblePopStyle.BONUS_COLOR, (int) (255 * t.life)));
            }
        }

        private void drawBubble(Canvas canvas, float cx, float cy, float r, int colorIndex,
                                boolean withFace) {
            int color = boardColor(colorIndex);
            float br = r * 0.92f;
            // 0.8u offset paper drop shadow (ink-none)
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 50));
            canvas.drawCircle(cx, cy + 0.8f * u, br, fill);

            // Darker rim (15% darken) for separation
            fill.setColor(BubblePopStyle.darken(color, 0.15f));
            canvas.drawCircle(cx, cy, br, fill);

            // Paper card face
            fill.setColor(color);
            canvas.drawCircle(cx, cy, br - 0.7f * u, fill);

            // Paper cutout glint crescent
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.TEXT_LIGHT, 100));
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.28f, r * 0.22f, fill);

            if (withFace) {
                drawEyes(canvas, cx, cy - r * 0.05f, r * 0.2f, 0f, 0f, false);
                drawSmile(canvas, cx, cy + r * 0.42f, r * 0.6f, 0.6f);
            }
        }

        private void drawAim(Canvas canvas) {
            float x = w / 2f;
            float y = shooterY;
            float dx = (float) Math.cos(aimAngle);
            float dy = (float) Math.sin(aimAngle);
            float step = 4f * u;
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.TEXT_LIGHT, 150));
            for (int i = 0; i < 34; i++) {
                x += dx * step;
                y += dy * step;
                if (x < bubbleRadius || x > w - bubbleRadius) {
                    dx = -dx;
                    x = Math.max(bubbleRadius, Math.min(w - bubbleRadius, x));
                }
                if (y < boardTop + bubbleRadius) {
                    break;
                }
                if (i % 2 == 0) {
                    canvas.drawCircle(x, y, 0.9f * u, fill);
                }
            }
        }

        private void drawShooter(Canvas canvas) {
            float sy = shooterY;
            drawShadowEllipse(canvas, w / 2f, sy + bubbleRadius * 1.5f,
                bubbleRadius * 2.2f, bubbleRadius * 0.6f);

            // Layered paper turntable base
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 45));
            canvas.drawCircle(w / 2f, sy + 1.5f * u, bubbleRadius * 1.8f, fill);
            fill.setColor(BubblePopStyle.PANEL_BG);
            canvas.drawCircle(w / 2f, sy, bubbleRadius * 1.8f, fill);
            fill.setColor(BubblePopStyle.darken(BubblePopStyle.PANEL_BG, 0.15f));
            canvas.drawCircle(w / 2f, sy, bubbleRadius * 1.3f, fill);

            // arrow
            canvas.save();
            canvas.translate(w / 2f, sy);
            canvas.rotate((float) Math.toDegrees(aimAngle) + 90f);
            tmpPath.reset();
            tmpPath.moveTo(0f, -bubbleRadius * 1.9f);
            tmpPath.lineTo(bubbleRadius * 0.42f, -bubbleRadius * 1.05f);
            tmpPath.lineTo(-bubbleRadius * 0.42f, -bubbleRadius * 1.05f);
            tmpPath.close();
            fill.setColor(BubblePopStyle.BUTTON_COLOR);
            canvas.drawPath(tmpPath, fill);
            canvas.restore();

            // current bubble
            if (!flying) {
                drawBubble(canvas, w / 2f, sy, bubbleRadius, currentColor, true);
            }
            // next bubble
            float nextX = w / 2f - bubbleRadius * 2.8f;
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.TEXT_LIGHT, 120));
            text.setTypeface(BubblePopStyle.DISPLAY);
            text.setTextSize(3.4f * u);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("NEXT", nextX, sy - bubbleRadius * 1.15f, text);
            drawBubble(canvas, nextX, sy, bubbleRadius * 0.76f, nextColor, false);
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
            text.setTypeface(BubblePopStyle.SCORE);
            text.setTextSize(11f * u);
            text.setTextAlign(Paint.Align.CENTER);
            float pillWidth = Math.max(text.measureText(value) + 12f * u, 26f * u);
            tmpRect.set(w / 2f - pillWidth / 2f, 3.5f * u, w / 2f + pillWidth / 2f, 19f * u);
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 75));
            tmpRect.offset(0f, 1.5f * u);
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
            tmpRect.offset(0f, -1.5f * u);
            fill.setColor(BubblePopStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 2f * u, 2f * u, fill);
            text.setColor(BubblePopStyle.TEXT_DARK);
            text.setStyle(Paint.Style.FILL);
            canvas.drawText(value, w / 2f, 15.5f * u, text);
        }

        private void drawOverlay(Canvas canvas) {
            if (state == STATE_PLAY) {
                return;
            }
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 55));
            canvas.drawRect(0f, 0f, w, h, fill);

            if (state == STATE_MENU) {
                drawPanel(canvas, h * 0.17f, h * 0.57f);
                drawOutlinedText(canvas, GAME_TITLE, w / 2f, h * 0.255f, 11.5f * u,
                    BubblePopStyle.BUTTON_COLOR);
                text.setTypeface(BubblePopStyle.BODY);
                text.setColor(BubblePopStyle.TEXT_DARK);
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
                    BubblePopStyle.BUTTON_COLOR);
                drawButton(canvas, resumeButton);
                menuButton.y = h * 0.44f + resumeButton.height + 4f * u;
                drawButton(canvas, menuButton);
            } else {
                drawPanel(canvas, h * 0.26f, h * 0.48f);
                drawOutlinedText(canvas, newRecord ? "NEW BEST!" : "GAME OVER", w / 2f, h * 0.335f,
                    9f * u, newRecord ? BubblePopStyle.BONUS_COLOR : BubblePopStyle.DANGER_COLOR);
                text.setTypeface(BubblePopStyle.SCORE);
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(BubblePopStyle.TEXT_DARK);
                text.setTextSize(16f * u);
                canvas.drawText(String.valueOf(score), w / 2f, h * 0.45f, text);
                drawBestRow(canvas, h * 0.505f);
                drawButton(canvas, restartButton);
                menuButton.y = h * 0.565f + restartButton.height + 4f * u;
                drawButton(canvas, menuButton);
            }
        }

        private void drawBestRow(Canvas canvas, float y) {
            Drawable trophy = getIcon(R.drawable.ic_trophy, BubblePopStyle.BUTTON_COLOR, 6f * u);
            text.setTypeface(BubblePopStyle.DISPLAY);
            text.setColor(BubblePopStyle.TEXT_DARK);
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
                fill.setColor(BubblePopStyle.TEXT_LIGHT);
                canvas.drawCircle(ex, cy, r, fill);
                if (dizzy) {
                    fill.setColor(BubblePopStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex, cy, r * 0.4f, fill);
                } else {
                    fill.setColor(BubblePopStyle.INK_TEXT_DARK);
                    canvas.drawCircle(ex + lookX, cy + lookY, r * 0.48f, fill);
                    fill.setColor(BubblePopStyle.TEXT_LIGHT);
                    canvas.drawCircle(ex + lookX - r * 0.16f, cy + lookY - r * 0.18f, r * 0.16f, fill);
                }
            }
        }

        private void drawSmile(Canvas canvas, float cx, float cy, float width, float mood) {
            tmpPath.reset();
            float curve = width * 0.35f * (mood >= 0f ? 1f : -1f);
            float amount = Math.abs(mood) < 0.25f ? 0.25f : Math.abs(mood);
            tmpPath.moveTo(cx - width / 2f, cy);
            tmpPath.quadTo(cx, cy + curve * amount * 1.6f, cx + width / 2f, cy);
            tmpPath.quadTo(cx, cy + curve * amount * 1.6f + 1.2f * u, cx - width / 2f, cy);
            tmpPath.close();
            fill.setColor(BubblePopStyle.INK_TEXT_DARK);
            canvas.drawPath(tmpPath, fill);
        }

        private void drawShadowEllipse(Canvas canvas, float cx, float cy, float rx, float ry) {
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 46));
            tmpRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
            canvas.drawOval(tmpRect, fill);
        }

        /** Outline width that scales with the shape: a fixed width swallowed small props. */
        private float inkFor(float shapeSize) {
            return 0f;
        }

        private void drawPanel(Canvas canvas, float top, float height) {
            float margin = 8f * u;
            tmpRect.set(margin, top, w - margin, top + height);
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 60));
            tmpRect.offset(0f, 2.5f * u);
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);
            tmpRect.offset(0f, -2.5f * u);
            fill.setColor(BubblePopStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);
        }

        private void drawButton(Canvas canvas, Button b) {
            float press = b.pressed ? 1.2f * u : 0f;
            tmpRect.set(b.x, b.y + 2f * u, b.x + b.width, b.y + b.height + 2f * u);
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 55));
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);

            tmpRect.set(b.x, b.y + press, b.x + b.width, b.y + b.height + press);
            fill.setColor(b.primary ? BubblePopStyle.BUTTON_COLOR : BubblePopStyle.PANEL_BG);
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);

            int contentColor = b.primary ? BubblePopStyle.TEXT_LIGHT : BubblePopStyle.TEXT_DARK;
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
            text.setTypeface(BubblePopStyle.DISPLAY);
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
            tmpRect.set(b.x, b.y + 1.2f * u, b.x + b.width, b.y + b.height + 1.2f * u);
            fill.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, 45));
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);

            tmpRect.set(b.x, b.y, b.x + b.width, b.y + b.height);
            fill.setColor(selected ? BubblePopStyle.BUTTON_COLOR
                : BubblePopStyle.darken(BubblePopStyle.PANEL_BG, 0.08f));
            canvas.drawRoundRect(tmpRect, 1.5f * u, 1.5f * u, fill);
            text.setTypeface(BubblePopStyle.DISPLAY);
            text.setTextSize(b.height * 0.42f);
            text.setColor(selected ? BubblePopStyle.TEXT_LIGHT : BubblePopStyle.TEXT_DARK);
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(b.label, b.x + b.width / 2f, b.y + b.height * 0.64f, text);
        }

        private void drawOutlinedText(Canvas canvas, String value, float cx, float cy, float size,
                                      int color) {
            text.setTypeface(BubblePopStyle.DISPLAY);
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.CENTER);
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(size * 0.20f);
            text.setStrokeJoin(Paint.Join.ROUND);
            // follow the fill alpha, otherwise fading text leaves a black ghost
            text.setColor(BubblePopStyle.withAlpha(BubblePopStyle.INK_TEXT_DARK, Color.alpha(color)));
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
                        aiming = true;
                        updateAim(x, y);
                    }
                    pressButtons(x, y, true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (aiming) {
                        updateAim(x, y);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (aiming && state == STATE_PLAY && !pauseButton.hit(x, y)) {
                        aiming = false;
                        shoot(x, y);
                    }
                    aiming = false;
                    handleRelease(x, y);
                    pressButtons(x, y, false);
                    return true;
                default:
                    return true;
            }
        }

        private void updateAim(float x, float y) {
            float dx = x - w / 2f;
            float dy = y - shooterY;
            if (dy > -4f * u) {
                dy = -4f * u;
            }
            aimAngle = (float) Math.atan2(dy, dx);
            float limit = 0.30f;
            if (aimAngle > -limit) {
                aimAngle = -limit;
            }
            if (aimAngle < -(float) Math.PI + limit) {
                aimAngle = -(float) Math.PI + limit;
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
                fill.setColor(BubblePopStyle.withAlpha(p.color, (int) (255f * t)));
                float pr = p.size * (0.6f + t * 0.4f);
                canvas.save();
                canvas.translate(p.x, p.y);
                canvas.rotate((1f - t) * 120f);
                tmpRect.set(-pr, -pr, pr, pr);
                canvas.drawRect(tmpRect, fill);
                canvas.restore();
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

    private static class FallingBubble {
        float x, y, vx, vy;
        int color;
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
