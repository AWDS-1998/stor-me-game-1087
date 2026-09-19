# Art Direction Spec: block_puzzle_heron_yard_yolk
**artKey/modifier**: `clay-soft/wide-hud`

### 1. Background Motif
- Floating soft clay dough blobs: 6 large organic rounded clay puffs (radii 12u to 16u) drifting with slow, heavy squash oscillation.
- Subtle plasticine tonal shading bands in background.

### 2. Silhouette Family & Props
- Fat rounded plasticine everything:
  - Tetromino cells (`drawPieceCell` via `drawBlock`): Pill-like rounded clay cubes (radius = `0.38f * cellSize`), deep soft bottom drop shadow (1.6u), and thick puffy top highlight.
  - Ghost piece: Soft translucent clay indentation socket.
  - Board frame: Fat rounded clay enclosure with pill corners (radius 8u) and inset clay gutter.

### 3. Face System
- Not applicable to tetrominoes; toolkit adopts soft clay pill forms.

### 4. Outline Signature
- Soft clay contour: very subtle contour (`inkFor` scales 0.5u to 1.1u), depth primarily driven by thick highlight and deep soft shadow.

### 5. HUD Geometry (wide-hud)
- Full-width top banner spanning `0f` to `w`, `0f` to `18.5f * u`.
- Score centered in `SCORE` typeface with rounded pill backing.
- Flanking vertical divider ticks at `w * 0.28f` and `w * 0.72f`.
- Flanking extras: "LV x" on left, "x LINES" on right, pause button integrated.

### 6. Panel & Button Shapes
- Panels (`drawPanel`): Pill-shaped clay slab with deep soft shadow (2.2u offset), thick puffy inner highlight, and large rounded corners (10u).
- Buttons (`drawButton`, `drawChip`): Fat squishy clay pills with thick upper highlight band and deep bottom shadow.

### 7. Particle Language
- Round clay pellets and squishy dough blobs with heavy downward arc.

### 8. Motion Signature
- Slow, heavy squash and gentle elastic bounces on piece locks and line clears.
