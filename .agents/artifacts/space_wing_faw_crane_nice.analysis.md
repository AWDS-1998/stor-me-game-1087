# space_wing_faw_crane_nice Analysis

- **Genre**: Vertical arcade space shooter
- **Hero**: Space fighter craft (`HERO_COLOR`, `HERO_SHADE`) with tilt banking, cockpit canopy, and thruster flame
- **Props**: Foe alien ships & bosses (`PROP_COLOR`, `PROP_ALT`, `DANGER_COLOR`), player laser projectiles (`BONUS_COLOR`), enemy projectiles, powerup stars (`drawStarShape`), boss health bar
- **Scenery**: Twinkling starfield, distant planets (`SCENE_FAR`, `SCENE_NEAR`)
- **HUD Layout**: Top score pill (`drawScorePill`), lives hearts on left, wave text on right, active weapon badge centered below score, pause button

### Visual Carriers
- `drawSky(Canvas)`: Background canvas fill
- `drawScenery(Canvas)`: Drifting twinkling stars & planetary orbs
- `drawWorld(Canvas)`: Player laser bolts, collectible powerup stars, alien foes, player starfighter
- `drawShip(Canvas)`: Player jet body, swept wings, cockpit dome, thruster flame plume, energy shield bubble
- `drawFoe(Canvas, Foe)`: Saucer alien body with pods, cockpit eyes, boss health bar
- `drawScorePill(Canvas, String)`: Score pill
- `drawHud(Canvas)`: Score pill, lives hearts, wave indicator, weapon power status
- `drawOverlay(Canvas)`: Menu / pause / game-over dialog cards
- `drawPanel(Canvas, float, float)`: Modal dialog card
- `drawButton(Canvas, Button)`: Rounded button with shadow depth
- `drawParticles(Canvas)` & `burst(float, float, int, int)`: Hit and explosion FX
