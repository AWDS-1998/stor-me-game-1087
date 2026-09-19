# sling_shot_hub_gecko_slow Analysis

- **Genre**: Physics slingshot artillery / demolition arcade
- **Hero**: Round projectile shot (`HERO_COLOR`, `HERO_SHADE`) launched from elastic slingshot
- **Props**: Destructible blocks (`PROP_COLOR`, `PROP_ALT`), round target enemies (`DANGER_COLOR`) with eyes & smile, wooden fork slingshot with twin rubber bands, aiming trajectory trajectory dots, ground terrain with decorative blocks
- **Scenery**: Sky gradient, fluffy floating clouds, distant hills (`SCENE_FAR`), ground platform (`SCENE_NEAR`)
- **HUD Layout**: Top score pill (`drawScorePill`), lives hearts on left, remaining ammo dots on right, level indicator centered below score, pause button

### Visual Carriers
- `drawSky(Canvas)`: Background canvas fill
- `drawScenery(Canvas)`: Clouds and far rolling hills
- `drawWorld(Canvas)`: Ground strip, target and obstacle bodies, slingshot structure, aim guide, hero projectile
- `drawBody(Canvas, Body)`: Target enemies with eyes/smile or rectangular fortification blocks with bevel & outline
- `drawSling(Canvas)`: Slingshot post, prongs, elastic pull bands
- `drawAimGuide(Canvas)`: Trajectory prediction dotted arc
- `drawScorePill(Canvas, String)`: Score badge
- `drawPanel(Canvas, float, float)`: Modal panel
- `drawButton(Canvas, Button)`: Rounded tactile button with 3D drop depth
- `drawBlock(Canvas, ...)`: Structural building blocks
