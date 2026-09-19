# Art Direction Spec: tower_guard_pale_eagle_nudge

- **Pair**: `bold-ink/ink-none`
- **Batch**: 1087, Module 20
- **Game Template**: `tower_guard`

### Visual Deltas (Depth 7/8)
1. **Background Motif (Delta 1)**:
   - Graphic woodcut landscape with bold graphic sun disc (`SCENE_FAR`) and diagonal terraced ground slopes (`SCENE_NEAR`).
2. **Creep Faces & Bodies (Delta 2 & Modifier)**:
   - Zero-ink high-contrast eyes with pupil catchlights; bodies defined by clean value contrast and soft drop shadow ellipses.
3. **Roadway Path (Delta 3 & Modifier)**:
   - Zero-ink roadway flanked by a soft drop shadow under-ribbon and inner cobblestone midline.
4. **Towers & Turrets (Delta 4 & Modifier)**:
   - Plinth pedestals with soft drop shadows, dual-tone bevel cannon barrels, and zero stroke contours.
5. **HUD Geometry (Delta 5 & Modifier)**:
   - Zero-stroke score pill with soft offset drop shadow; drop-shadowed gold and lives text.
6. **Panels & Buttons (Delta 6 & Modifier)**:
   - Clean zero-stroke graphic panels and tactile buttons with soft offset drop shadows (`0.8u` to `2.5f * u`).
7. **Build Bar (Delta 7 & Modifier)**:
   - Zero-ink turret purchase cards with soft drop shadows and high-contrast icon badges.

### Modifier Compliance (`ink-none`)
- All object outlines removed: `inkFor` returns `0f`.
- All `canvas.draw...(..., ink)` calls removed or rendered with 0 stroke.
- Silhouettes and depth defined purely by value contrast, edge highlights, and soft drop shadows.
