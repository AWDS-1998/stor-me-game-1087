# brick_breaker_kindle_cat_bat — analysis
template: brick_breaker    title: BRICK BREAKER
fences: logic 5–6 = lines 293–533 (read-only)
carriers:
  background: 16 star dots in TEXT_LIGHT + moon circle in SCENE_FAR
  props: grid of brick blocks (tough + regular), paddle slab, bouncing ball
  hero/face: no character face; paddle and ball are primary heroes
  hud: centered top score pill + heart life icons + pause button
  panels: rounded-rect dialog panel (6u radius) with 1.6u drop shadow, pill buttons
  particles: circular burst dots with alpha fade and speed spread
silhouette family: rounded   ink ratio: 0.13f (min 0.7u, max 1.9u)
palette order: SKY_TOP, SKY_BOTTOM, SCENE_FAR, SCENE_NEAR, HERO_COLOR, HERO_SHADE, PROP_COLOR, PROP_ALT, BONUS_COLOR, DANGER_COLOR, PANEL_BG, BUTTON_COLOR, TEXT_LIGHT, TEXT_DARK, INK_TEXT_DARK
notes: all draw code sits cleanly inside sections 7, 8, and 9
