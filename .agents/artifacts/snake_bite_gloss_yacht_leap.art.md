# snake_bite_gloss_yacht_leap — art spec
artKey: balloon-fair
modifier: wide-hud
family: buoyant ovals and festive bunting
r3_deltas: [1, 2, 5, 6]

background:
  motif: fairground bunting pennants strung across horizon + rising balloon capsules with strings
  scenery: 6 swaying balloon silhouettes (SCENE_FAR, withAlpha 140) drifting upward + triangular bunting row
  drift: gentle buoyant sway Math.sin(clock * 1.5f + i)

props:
  snake: balloon-animal oval segments with tied twist creases and soft curved shine spots
  head: buoyant balloon animal head with big animated cartoon eyes and tiny snout knot
  food: round balloon berry with tied knot cap and glossy highlight dot
  board: carnival marquee frame with scalloped edges and soft checkerboard weave

outlines:
  signature: clean medium contour with 0.13f ink ratio (min 0.7u, max 1.9u)
  inkFor: base ratio 0.13f

hud:
  banner: full-width wide-HUD top bar spanning (0, 0, w, 22u) in PANEL_BG with ink bottom border
  ticks: vertical divider tick marks flanking centered score
  extras: pause button left-aligned at (4u, 3u), difficulty badge right-aligned at (w - 24u, 3u)

panels_and_buttons:
  cards: scalloped marquee rounded card with decorative roof bunting trim and 1.8u shadow
  buttons: bouncy rounded balloon stadium pills with 1.6u press and glossy crest strip
  chips: scalloped carnival tokens with ink border

particles:
  language: ribbon curl confetti (curved quadratic ribbon arcs with twisting widths)
  lifetime: floaty buoyant drift with low gravity

motion:
  signature: gentle buoyant bobbing on balloons and bunting pennants
