# Art Direction Spec: merge_2048_urn_xenops_tan
**artKey/modifier**: `sunset-vapor/wide-hud`

### 1. Background Motif
- Segmented retro vapor sun disc: central sun disc (radius 20u) at `h * 0.24f` sliced by 4 horizontal scanline bands.
- Horizon gradient mountain bands at bottom (`h * 0.85f`).
- 6 floating vapor motes drifting gently with `(float) Math.sin(clock * 0.8f + i) * 3.5f * u`.

### 2. Silhouette Family & Props
- 2048 Tiles (`drawBlock`): Wide stadium capsule radius (`radius = Math.min(bw, bh) * 0.35f`).
- Top horizontal scanline gloss band across upper 35% of tile.
- Board frame: Wide capsule rounded rectangle with inset dark chamber and thin perimeter outline.

### 3. Face System
- Not applicable to number tiles; toolkit expressions maintain soft curved aesthetic.

### 4. Outline Signature
- Thin contour: `inkFor` scales between 0.6u and 1.3u.
- Thin crisp strokes preserving the clean vapor aesthetic.

### 5. HUD Geometry (wide-hud)
- Full-width top banner spanning `0f` to `w`, `0f` to `18f * u` in translucent `INK_TEXT_DARK`.
- Score centered in `SCORE` typeface with `TEXT_LIGHT`.
- Flanking vertical divider ticks at `w * 0.28f` and `w * 0.72f`.
- Flanking best score indicator and pause button.

### 6. Panel & Button Shapes
- Panels (`drawPanel`): Wide radius stadium cards (corner radius `10f * u`) with horizontal scanline accent stripe and soft offset shadow.
- Buttons (`drawButton`, `drawChip`): Stadium pill shapes with top scanline highlight band.

### 7. Particle Language
- Floaty vapor motes with soft easing and dual-tone pastel fading.

### 8. Motion Signature
- Smooth, floaty drifts and gentle tile expansion.
