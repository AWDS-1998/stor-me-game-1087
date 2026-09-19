# whack_mole_fly_xbox_seek — analysis
template: whack_mole    title: WHACK MOLE
fences: logic 5–6 = lines 300–492 (read-only)
carriers:
  background: 2 large moon discs + ground hill mound in SCENE_NEAR with grass dots
  props: 9 subterranean holes with rim lips, rising moles with ears/eyes/snout, danger bombs
  hero/face: mole with round head, side ears, eyes and button snout
  hud: centered top score pill + heart lives + pause button
  panels: rounded-rect dialog panel (6u radius) with 1.6u drop shadow, pill buttons
  particles: circular burst dots with speed spread and alpha fade
silhouette family: rounded   ink ratio: 0.13f (min 0.7u, max 1.9u)
palette order: SKY_TOP, SKY_BOTTOM, SCENE_FAR, SCENE_NEAR, HERO_COLOR, HERO_SHADE, PROP_COLOR, PROP_ALT, BONUS_COLOR, DANGER_COLOR, PANEL_BG, BUTTON_COLOR, TEXT_LIGHT, TEXT_DARK, INK_TEXT_DARK
notes: drawMole sits in section 6/7 draw block before section 7 banner
