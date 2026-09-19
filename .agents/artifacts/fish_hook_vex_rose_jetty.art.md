# Art Direction Spec: fish_hook_vex_rose_jetty
**artKey/modifier**: `desert-dusk/micro-detail`

### 1. Background Motif
- Sweeping dusk desert dunes at the horizon: two layered dune ridges across `surfaceY`.
- Low glowing dusk sun disc (radius 18u) at `surfaceY * 0.45f`.
- Micro-detail: 3 small accent desert scrub / stone pebbles flanking each dune crest.
- Seabed: Layered undulating sand banks with sand ripple striations.

### 2. Silhouette Family & Props
- Wide low silhouettes with rounded tops:
  - Fish (`drawFish`): Streamlined mirage sand-fish with wide low body, fan tail, and rounded-top dorsal fin.
  - Micro-detail: 3 etched scale crescents along fish flank and delicate fin rib ticks.
  - Jellyfish: Low rounded-top desert bell with beaded fringe tendril tips.
  - Boat (`drawBoat`): Low-slung river felucca skiff with curved prow and fisherman sporting desert headwrap.

### 3. Face System
- Expressive calm desert gaze: almond eye contour with twin gleam highlights.

### 4. Outline Signature
- Medium warm ink: `inkFor` scales between 0.9u and 1.6u.
- Crisp rounded-top lines with delicate internal micro-accents.

### 5. HUD Geometry
- Rounded-top dusk pill banner with flat bottom edge and twin micro sun ticks flanking the score.
- Life indicators: Rounded-top desert water flasks / pottery urns with neck tie cords.

### 6. Panel & Button Shapes
- Panels (`drawPanel`): Rounded-top only silhouette (top radius 8u, bottom radius 1.5u), warm sand rim, and corner micro-tick notches.
- Buttons (`drawButton`, `drawChip`): Rounded-top desert tabs with flat bottom press line and micro indicator tick.

### 7. Particle Language
- Lazy floating sand grains and warm golden dust motes with slow upward drift.

### 8. Motion Signature
- Lazy, buoyant pendulum swings and gentle river current sway.
