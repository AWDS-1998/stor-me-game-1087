# Art Direction Spec: space_wing_faw_crane_nice

- **Pair**: `sunset-vapor/burst-trails`
- **Batch**: 1087, Module 19
- **Game Template**: `space_wing`

### Visual Deltas (Depth 7/8)
1. **Background Motif (Delta 1)**:
   - Sunset vaporwave sky with drifting dust motes and horizontal pastel dusk scanline ribbons.
   - Giant segmented vapor sun sphere (`SCENE_FAR`) with horizontal stripe cuts on upper horizon.
2. **Hero Fighter & Canopy (Delta 2)**:
   - Aerodynamic sweeping delta-wing jet with rounded stadium tips and dual thruster plumes.
   - Tinted stadium-capsule cockpit dome with curved white gloss highlight streak.
3. **Foe Alien Craft (Delta 3)**:
   - Streamlined aerodynamic saucers with dual curved outrigger pods and twin oval glowing eyes.
   - Boss health bar styled as a stadium glowing energy tube.
4. **Projectiles & Collectibles (Delta 4)**:
   - Stadium-capsule plasma laser bolts with soft alpha halo outer contour.
   - Collectible powerup stars encased in glowing circular vapor orbs.
5. **HUD Geometry (Delta 5)**:
   - Stadium-capsule rounded score pill with top scanline highlight band.
   - Heart badges styled as rounded vapor love-glyphs; wave badge as sleek stadium pill.
6. **Panels & Buttons (Delta 6)**:
   - Stadium-capsule geometry on all panels and buttons (`radius = height * 0.5f`).
   - Clean 0.4u ink outline with top curved gloss highlight ribbon.
7. **Particles & FX (Delta 7 & Modifier)**:
   - Modifier `burst-trails`: burst count ×2.
   - Particle velocity tail streaks with multi-stage alpha fade.
   - One expanding shockwave ring per burst event.

### Modifier Compliance (`burst-trails`)
- Every `burst` event spawns `count * 2` particles.
- Every `burst` event spawns 1 expanding circular shockwave ring.
- `drawParticles` renders multi-stage fading velocity trails behind each particle head.
