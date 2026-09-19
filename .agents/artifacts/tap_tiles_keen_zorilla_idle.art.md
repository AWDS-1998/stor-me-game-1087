# tap_tiles_keen_zorilla_idle — art spec
artKey: desert-dusk
modifier: ink-none
family: wide low shapes with rounded top only
r3_deltas: [1, 2, 4, 6]

background:
  motif: sweeping desert dune bands with dusk twilight haze
  scenery: 4 layered undulating dune crest silhouettes (SCENE_FAR, withAlpha 110) + lazy desert sun
  drift: lazy heat shimmer wave Math.sin(clock * 0.9f + i)

props:
  tiles: wide low slab tiles with rounded top corners only (top-left/top-right 4u radius, bottom sharp)
  glyph: radiant desert sun disc glyph with solar ray ticks
  hit_line: glowing twilight dune threshold shimmer band
  lanes: translucent warm dusk divider columns

outlines:
  signature: ink-none (zero ink stroke; separation via 0.8u offset shadow and darken(role, 0.15f) rim)
  inkFor: returns 0.0f

hud:
  score: soft rounded-top dusk pill with zero ink stroke and 0.8u drop shadow
  streak: glowing golden desert sun multiplier tag

panels_and_buttons:
  cards: rounded top corners only (top 8u, bottom 2u), zero contour, 0.8u shadow, darken(0.15f) rim
  buttons: rounded-top desert stadium pill with zero stroke and warm dusk rim
  chips: rounded-top dusk token chips

particles:
  language: tiny drifting sand grains (small 0.8u grains with lazy horizontal wind drift)
  lifetime: slow lazy float

motion:
  signature: lazy undulating desert heat shimmer on scenery and tiles
