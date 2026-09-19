# Art Direction Spec: memory_match_gab_let_zebra
**artKey/modifier**: `neon-arcade/micro-detail`

### 1. Background Motif
- Synthwave vector arcade grid: 8 perspective horizon lines across lower and upper bounds.
- 4 floating neon diamond circuit nodes drifting vertically with `(float) Math.sin(clock + i) * 2.5f * u`.
- Micro-detail: Each node is accompanied by 3 small vector circuit ticks / hairline crosshair accents (size 1.2u).

### 2. Silhouette Family & Props
- Cards (`drawBlock`): Angular cyber-hex cards with sharp 45-degree chamfered corners (radius = 1.5u).
- Card back: High-tech arcade matrix lattice with central luminous diamond emblem.
- Micro-detail: 4 micro-rivet corner circuit pads (radius 0.6u) etched into every card's 4 corners.
- Symbols (`drawSymbol`): Crisp neon vector glyphs (cyber ring, 4-point neon star, digital heart node, circuit matrix chip, geometric prism shard).

### 3. Face / Character System
- Not applicable directly to cards, but dizzy/eyes toolkit updated to neon cyber visor / reticle system.

### 4. Outline Signature
- Thin bright contour: `inkFor` scales between 0.7u and 1.4u.
- Second inner hairline trace at 0.5u stroke in luminous highlight tone (`TEXT_LIGHT`) inside all card and panel borders.

### 5. HUD Geometry
- Score pill: Sharp cyber-visor hexagon banner with neon border and micro-detail corner notch ticks.
- Life indicators: Luminous cyber battery cells / digital vitality diamonds with inner core filament.

### 6. Panel & Button Shapes
- Panels (`drawPanel`): Chamfered cyber-plate with sharp 45-degree corner bevels (offset 2.5u), dual-layer neon frame, and 4 corner bracket micro-ticks.
- Buttons (`drawButton`, `drawChip`): Sharp beveled cyber keys with inner neon trace line and micro indicator tick.

### 7. Particle Language
- Streaking neon vector spark dots with rapid decay and dual-tone inner luminous cores.

### 8. Motion Signature
- Crisp, snappy state transitions with high-velocity pulse on card matches.
