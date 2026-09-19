# tower_guard_pale_eagle_nudge Analysis

- **Genre**: Tower defence strategy arcade
- **Hero**: Defending towers (arrow, cannon, frost) with rotating barrels (`towerColor`) and build buttons
- **Props**: Creep waves (`PROP_COLOR`, `PROP_ALT`) with eyes & health bars, projectile bolts (`DANGER_COLOR`, `PROP_ALT`, `BONUS_COLOR`), tower slots with plinths
- **Scenery**: Background sky, rolling terraced terrain (`SCENE_FAR`, `SCENE_NEAR`), winding roadway path
- **HUD Layout**: Top score pill (`drawScorePill`), gold count on left, lives count on right, bottom build bar with 3 tower options and wave start trigger

### Visual Carriers
- `drawPath(Canvas)`: Winding roadway path with shoulder ribbon
- `drawTowerSlot(Canvas, Slot)`: Empty placement slot or fortified tower with rotating cannon barrel
- `drawCreep(Canvas, Creep)`: Round enemy monsters with health bars
- `drawBuildBar(Canvas)`: Bottom turret purchase panel and wave trigger button
- `drawSky(Canvas)` & `drawScenery(Canvas)`: Sky gradient and terraced hills
- `drawScorePill(Canvas, String)`: Score pill
- `drawHud(Canvas)`: Score, gold, lives
- `drawOverlay(Canvas)`: Menu / pause / game over dialog cards
- `drawPanel(Canvas, float, float)`: Modal dialog card
- `drawButton(Canvas, Button)`: Tactile button with 3D drop depth
