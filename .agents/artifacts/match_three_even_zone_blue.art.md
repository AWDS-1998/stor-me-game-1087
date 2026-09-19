# Art Direction Spec: match_three_even_zone_blue
**artKey/modifier**: `space-opera/ink-heavy`

### 1. Background Motif
- Deep interstellar starfield: 24 glittering vector stars and constellation link lines.
- Distant ringed planetoid with tilted orbital halo ring at `h * 0.18f`.
- 4 cosmic nebula orbs drifting with zero-g glide oscillation.

### 2. Silhouette Family & Props
- Pointed cosmic crystals & celestial relics:
  - 8 Gems (`drawGem`): Plasma orb, cyber-matrix cube, solar star, pointed nova shard, stellar prism diamond, pulsar heart, supernova antimatter bomb with rotating pulsar spikes.
  - Board frame: Sleek spacecraft bulkhead enclosure with angled 45-degree chamfered corners.

### 3. Face System
- Not applicable directly to gems; toolkit uses angled visor / crystalline geometry.

### 4. Outline Signature (ink-heavy)
- Heavy double ink contour: `inkFor` base width multiplied by 1.6 (scales 1.2u to 2.4u).
- Second outer contour stroked at ×1.8 width in `INK_TEXT_DARK`.
- Offset shadow at 0.6u.

### 5. HUD Geometry
- Angled telemetry HUD pill with chamfered cyber-brackets and double ink stroke.
- Progress bar styled as warp drive plasma energy gauge with heavy ink frame.

### 6. Panel & Button Shapes
- Panels (`drawPanel`): Angled sci-fi command console with 45-degree cut corners, dual heavy ink border, and corner telemetry ticks.
- Buttons (`drawButton`, `drawChip`): Chamfered sci-fi keys with heavy outer ink and inner accent line.

### 7. Particle Language
- Zero-g streak sparks and luminous star shards with elongated trails.

### 8. Motion Signature
- Smooth zero-g glide on gem swaps and snappy crystal shatter burst on matches.
