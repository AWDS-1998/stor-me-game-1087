# jelly_jump_unite_yacht_hit — art spec

0. Modifier obligations (pulse-idle):
   - Idle elements breathe with sinusoidal scale oscillation ±4% (phase = index * 0.6f).
   - Scenery parallax drift rate is doubled from 0.12f to 0.24f.

1. Background motif (glossy-candy):
   - Soft radial sheen disc at canvas top (radius 36u, alpha 45).
   - 14 drifting glossy translucent candy bubbles (sizes 3.5u to 8.5u) with crescent specular highlights.
   - Bubbles drift vertically at cameraY * 0.24f and sway horizontally via sin(clock * 1.5f + i).

2. Silhouette family:
   - Platforms become rounded pill slabs (corner radius = thickness * 0.5f).
   - Each platform carries a glossy curved highlight ribbon along its top surface (height 1.2u, alpha 140).
   - Stars become sparkling candy lozenges with 4-point glossy flares.

3. Face system:
   - Hero carries sparkling glossy eyes with dual circular glints (radii 0.35r and 0.16r).
   - Rosy candy cheek lozenges (radius 0.24 * heroR, alpha 160) flanking the smile.
   - Upward arched sweet smile curve with rounded endpoints.

4. Outline signature:
   - Thin candy ink: inkFor scales at 0.08f * shapeSize (clamped 0.4u to 1.2u).
   - Upper edge specular highlight rim in TEXT_LIGHT (alpha 120) across player and props.

5. HUD identity:
   - Score pill adopts rounded pill silhouette (radius 8.5u) with upper half-gloss sheen band.
   - Floating translucent halo around score pill in withAlpha(PANEL_BG, 70).

6. Panel & button system:
   - Dialog panels: pill/capsule corners (radius 9u), 2.2u soft drop shadow, top gloss strip (height 4u, alpha 90).
   - Buttons: full pill radius (b.height * 0.5f), inner top highlight strip, pressed offset 1.5u.
   - Chips: pill shape with soft inner glow rim.

7. Particle language:
   - burst emits 14 round candy bubbles with 4-point twinkle glints and floaty drag.

8. Motion signature:
   - Bouncy squash response (visual squash up to 0.35f).
   - Idle breathing rhythm on hero and platform spring pads (scale ±4%).

pair: glossy-candy/pulse-idle   batch: 1087
commit: 1, 2, 3, 4, 5, 6, 7, 8
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. Floating translucent candy bubbles & radial sheen replacing 1086's stepped block skyline & pixel clouds
  2. Pill-shaped candy platforms with curved top gloss reflection bands replacing 1086's sharp axis-aligned rectangular slabs
  3. Candy pill dialog cards and buttons with curved gloss highlight strips replacing 1086's square slab panels with block shadows
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
