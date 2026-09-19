# bubble_pop_oak_sienna_quill — art spec

0. Modifier obligations (ink-none):
   - No contour at all: inkFor returns 0f, ink stroke disabled.
   - Separation comes from an offset drop shadow (0.8u) and an outer rim in darken(role, 0.15f).

1. Background motif (paper-cut):
   - 4 stacked horizontal paper cutout horizon waves with 1.6u offset drop shadows.
   - Layers alternate in SCENE_FAR and SCENE_NEAR with darken(role, 0.12f) depth separation.

2. Silhouette family:
   - Paper cutout bubble discs: flat colored circular cardstock with 0.8u offset shadow and 15% darker rim.
   - Shooter turntable becomes a layered paper cutout pedestal with drop shadow.

3. Face system:
   - Paper cutout faces on bubbles: two paper dot eyes and cutout paper crescent smile without ink stroke.

4. Outline signature (ink-none):
   - 0px ink outlines across entire screen; elements separate cleanly by paper drop shadows.

5. HUD identity:
   - Rectangular paper card score chip with 1.5u drop shadow and clean un-stroked text.

6. Panel & button system:
   - Square corners (radius 1.5u), crisp 2.5u paper drop shadow, un-stroked edges.
   - Buttons: square cardstock buttons with 1.5u drop shadow and 1.2u press depth.
   - Difficulty chips: paper card tags with drop shadows.

7. Particle language:
   - burst emits 14 fluttering square torn paper confetti shards rotating gently.

8. Motion signature:
   - Gentle, low squash on bubble collisions and crisp paper snap on matches.

pair: paper-cut/ink-none   batch: 1087
commit: 1, 2, 4, 6, 7
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. Stacked paper cutout horizon layers & offset shadows replacing 1086's vertical wooden plank slats
  2. Zero-ink paper cutout bubble discs with 0.8u drop shadows replacing 1086's chamfered wooden bubble pegs with grain rings
  3. Square paper cutout dialog panels & buttons with flat drop shadows replacing 1086's chamfered placard panels with brass rivets
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
