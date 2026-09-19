# Art Direction Spec: sling_shot_hub_gecko_slow

- **Pair**: `neon-arcade/mega-simple`
- **Batch**: 1087, Module 18
- **Game Template**: `sling_shot`

### Visual Deltas (Depth 7/8)
1. **Background Motif (Delta 1 & Modifier)**:
   - Halved decorative count: 4 horizontal neon grid wireframes and 5 radiating perspective vertical lines converging toward horizon.
   - Clean gradient sky with glowing vector horizon line.
2. **Hero & Target Faces (Delta 2)**:
   - Cyber visor eyes: sharp horizontal digital visor bar across face with bright neon center line instead of round pupils.
   - Projectile is a high-energy plasma orb with crisp circular rim and cyber core.
3. **Props & Fortification Blocks (Delta 3 & Modifier)**:
   - Mega-simple pure rectangular blocks with 0 corner radius (`radius = 0f`).
   - Flat single-pass fill with sharp 1-pixel inner neon accent inset; 0 bevel drop shadow.
4. **Slingshot Structure (Delta 4)**:
   - Cyber laser pylon launcher: monolithic vertical beam with 0 radius, laser diode emitter points, straight dual neon firing bands.
   - Dotted trajectory replaced with 8 crisp glowing pulse nodes (halved count).
5. **HUD & Badges (Delta 5 & Modifier)**:
   - Boxy 0-radius rectangular score pill with 0 shadow.
   - Hearts replaced with sharp diamond energy cells. Ammo represented by cyber plasma squares.
6. **Panels & Buttons (Delta 6 & Modifier)**:
   - Strict `mega-simple` boxy 0-radius rectangular panels and buttons (`drawRect`).
   - Zero drop shadows (`0f` shadow offset); crisp 1.5u neon stroke borders.
7. **Particles & FX (Delta 7 & Modifier)**:
   - Halved particle counts, sharp square digital pixel sparks.

### Modifier Compliance (`mega-simple`)
- Decorative counts halved: grid lines reduced, cloud bubbles replaced with minimal vector lines.
- All corner radiuses forced to `0f` (pure rects).
- All offset drop shadows removed (zero shadow offset).
- Single-pass flat fills with sharp perimeter ink.
