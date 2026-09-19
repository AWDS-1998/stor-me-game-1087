# fruit_slice_even_lac_dale — art spec

0. Modifier obligations (ink-heavy):
   - inkFor ratio set to 0.21f (scaled x1.6 from base 0.13f, clamped 1.1u to 3.2u).
   - Second outer contour at inkFor * 1.8f in INK_TEXT_DARK.
   - Shadow offset increased by 0.6u.

1. Background motif (jungle-block):
   - 8 layered botanical jungle leaves arching from canopy and ground borders.
   - Leaves drawn via tmpPath with central leaf stem veins drifting with clock * 0.4f.
   - SCENE_FAR at alpha 130 in canopy, SCENE_NEAR ground foliage bank at screen bottom.

2. Silhouette family:
   - Organic tropical fruit shapes with heavy double contours.
   - Half fruits expose organic seed pips and botanical pulp rings.
   - Bombs become heavy spiked jungle pod mines.

3. Face / Prop identity:
   - Faceless action game: each fruit carries botanical leaf stem and interior organic pulp rings.

4. Outline signature:
   - Heavy dual-pass cartoon ink: first pass outer contour at 1.8x, inner contour at 1.0x in INK_TEXT_DARK.

5. HUD identity:
   - Score pill framed with corner leaf-notch tabs and double heavy ink outlines.

6. Panel & button system:
   - Dialog panels: leaf-notch corner profile (corner chamfers with 1.5u notch indent), 3.4u heavy shadow.
   - Buttons: leaf-notch corner buttons with 2.8u drop shadow and double contour border.
   - Chips: beveled botanical placard badges.

7. Particle language:
   - burst emits 16 flying leaf flecks and jagged fruit pulp splinters.

8. Motion signature:
   - Springy visual squash and bounce on blade strikes and fruit splits.

pair: jungle-block/ink-heavy   batch: 1087
commit: 1, 2, 4, 6, 7
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. Layered canopy jungle leaves & foliage banks replacing 1086's folded origami triangle planes
  2. Heavy dual-ink organic fruit bodies with seed pips replacing 1086's faceted polygon origami fruits
  3. Leaf-notch corner dialog cards and buttons with heavy double ink replacing 1086's folded-flap cards
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
