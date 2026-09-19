# brick_breaker_kindle_cat_bat — art spec
artKey: lava-forge
modifier: mega-simple
family: heavy monolithic slabs and molten embers
r3_deltas: [1, 2, 3, 6]

background:
  motif: cracked volcanic magma strata with floating ember sparks
  scenery: count halved to 8 large ember globules (sizes x1.4, 2.2u) + 1 molten forge moon (13u)
  drift: rising ember spark drift (Math.sin(clock * 1.8f + i))

props:
  bricks: mega-simple single heavy slab + single top-edge molten highlight (0 radius / sharp forged edges)
  paddle: monolithic forged anvil slab with single highlight bevel
  ball: molten core orb with single crisp bright glint
  board: heavy volcanic basalt frame with magma boundary stroke

outlines:
  signature: very thick bold forge contour
  inkFor: base ratio 0.16f (min 1.0u, max 2.6f u)

hud:
  score: heavy boxy forge ingot pill with 2u chamfered corners
  lives: molten flame heart icons
  pause: heavy square forge button with corner rivet bolts

panels_and_buttons:
  cards: heavy 2u-radius forged iron slab with molten drop shadow (2.2u) and 4 corner rivet marks
  buttons: solid heavy slab ingot buttons with thick ink stroke and crisp molten rim
  chips: square chamfered forge ingots

particles:
  language: incandescent ember flecks (diamond spark shapes with fiery flicker)
  lifetime: crisp fast molten dissipation

motion:
  signature: heavy molten thuds and rising thermal spark upward drift
