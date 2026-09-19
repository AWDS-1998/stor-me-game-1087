# tap_tiles_keen_zorilla_idle — analysis
template: tap_tiles    title: TAP TILES
fences: logic 5–6 = lines 292–438 (read-only)
carriers:
  background: 6 floating circles in SCENE_FAR with oscillating sine wave
  props: 4 vertical lanes, falling rhythm tiles with musical note glyphs, hit line
  hero/face: no character face; falling rhythm tiles are the focus
  hud: centered top score pill + streak multiplier text + pause button
  panels: rounded-rect dialog panel (6u radius) with 1.6u drop shadow, pill buttons
  particles: circular burst dots with speed spread and alpha fade
silhouette family: rounded   ink ratio: 0.13f (min 0.7u, max 1.9u)
palette order: SKY_TOP, SKY_BOTTOM, SCENE_FAR, SCENE_NEAR, HERO_COLOR, HERO_SHADE, PROP_COLOR, PROP_ALT, BONUS_COLOR, DANGER_COLOR, PANEL_BG, BUTTON_COLOR, TEXT_LIGHT, TEXT_DARK, INK_TEXT_DARK
notes: all draw code sits cleanly inside sections 7, 8, and 9
