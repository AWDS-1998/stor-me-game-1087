# dino_run_rye_kindle_inlet — art spec
artKey: retro-print
modifier: pulse-idle
family: chunky rounds with mechanical misregistration
r3_deltas: [1, 2, 6, 7]

background:
  motif: offset misregistration printing plates with halftone raster dots
  scenery: 6 drifting halftone print cloud patches + 2 misregistered horizon plate strips
  drift: speed doubled per pulse-idle (scenery drift rate x2)

props:
  cactus: chunky rounded block cactus with misregistered shadow offset stamp (+1.2u x, +1.2u y) and halftone ink hatch dots
  bird: mechanical printing stamp bird with dual-offset wing silhouettes and printed eye dot

hero:
  silhouette: chunky retro dino with mechanical offset registration plate effect
  face: printed circular eye with misaligned pupil dot; wide retro grin
  breathing: idle elements breathe ±4% scale modulated by Math.sin(clock * 4f)

outlines:
  signature: offset double ink pass (primary ink outline plus misregistered ink shadow stroke at +1.0u, +1.0u)
  inkFor: base ratio 0.14f (min 0.8u, max 2.2u)

hud:
  score: offset printed badge pill with misregistered outer stroke frame
  pause: square retro print button with offset registration corner marks

panels_and_buttons:
  cards: 10u rounded rect with secondary offset misregistered border frame (+1.5u, +1.5u)
  buttons: chunky stadium pill with misaligned halftone print rim and 1.8u mechanical drop stamp

particles:
  language: square/stamped halftone print flecks with 45-degree misregistration scatter
  lifetime: crisp print-burst dissipation

motion:
  signature: pulse-idle breathing (scale 1.0f ± 0.04f) on hero and menu props; doubled scenery drift speed
