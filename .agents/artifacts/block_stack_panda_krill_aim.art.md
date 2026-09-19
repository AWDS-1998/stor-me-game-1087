# block_stack_panda_krill_aim — art spec

0. Modifier obligations (mega-simple):
   - Props reduce to one shape + one highlight (no complex multi-layered shading or bevels).
   - Background element count halved (from 14 to 7 elements), sizes scaled x1.4.

1. Background motif (chalkboard):
   - 7 large dusty chalk motes (size 1.8u to 2.4u) floating in background.
   - Single dashed chalk horizon guideline across bottom ground (dash length 6u, gap 4u).

2. Silhouette family (mega-simple):
   - Block slabs are pure sharp minimalist rectangles (radius 0u) with one clean chalk highlight stripe along upper edge.
   - Crane simplified to a single vertical chalk plumb line and minimalist triangular hook.

3. Face system:
   - Minimalist chalk face on top slab: solid white chalk dot eyes and clean single-arc chalk smile.

4. Outline signature:
   - Chalk double stroke: primary stroke at inkFor, second subtle offset sketch stroke (0.8u offset, alpha 140).
   - inkFor ratio 0.12f (clamped 0.8u to 2.0u).

5. HUD identity:
   - Boxy rectangular score pill with clean chalk frame and chalkboard dark backing.

6. Panel & button system:
   - Boxy panels with sharp square corners (radius 0u), 2.2u chalk drop shadow, and clean chalk border.
   - Buttons: boxy rectangles (radius 0u), chalk border line, flat pressed offset 1.5u.
   - Chips: minimalist rectangular chalk chips.

7. Particle language:
   - burst emits 10 expanding chalk dust puff particles with soft edge fade.

8. Motion signature:
   - Snappy drop and firm mechanical lock on block placement.

pair: chalkboard/mega-simple   batch: 1087
commit: 1, 2, 3, 4, 6, 7
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. Mega-simple halved background chalk dust count (7 large 2.2u dots) replacing 1086's dense 28-dot blackboard dust field
  2. Mega-simple minimalist chalk slabs (single pure rect + single chalk glint, 0px radius) replacing 1086's hand-wobbled oscillating chalk contours
  3. Boxy dialog cards and buttons with single solid chalk stroke replacing 1086's breathing double-dashed border cards
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
