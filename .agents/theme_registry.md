# Art Direction Registry — Single Source of Truth

A look is a **pair**: `artKey` (24 directions) × `modifier` (8 form modifiers) = 192 combinations.
A pair may be used **once across every batch you can see**, not just this one.

---

## Batch identity and rotation (read this before choosing anything)

Batches are sibling folders in the same tree (`stor-me-game-1081`, `-1082`, …). Left alone, every
batch would restart at the top of the table and hand the same look to the same game forever. It
does not: the batch number drives where the walk starts and how it steps.

```
BATCH_N = trailing digits of the workspace folder name   (stor-me-game-1081 → 1081; none → 0)
OFFSET  = BATCH_N mod 24
STRIDE  = 7 if BATCH_N is even, else 11                  (both coprime with 24 → no repeat in 24)
key(i)      = vocabulary row [ (OFFSET + i * STRIDE) mod 24 ]      for module i = 0, 1, 2, …
modifier(i) = modifier row   [ (BATCH_N + i * 3) mod 8 ]
```

So module 0 of batch 1081 starts at row 1 with stride 11, module 0 of batch 1082 starts at row 2
with stride 7 — different keys, in a different order, carrying different modifiers.

**Cross-batch memory (blocking).** Before choosing, read every sibling registry you can reach:

```
../*/.agents/theme_registry.md          → collect every (artKey, modifier) row in their Used tables
```

Any pair listed there is **taken**. Walk forward with `STRIDE` until the pair is free. If a whole
artKey is exhausted in all 8 modifiers, skip to the next key.

---

## Vocabulary — 24 art directions

Each row is a complete look, not a colour scheme. The palette is already set by the generator;
these define **form**.

| # | artKey | Background motif | Silhouette | Outline | Panels / buttons | Particles | Motion |
|---|---|---|---|---|---|---|---|
| 0 | `bold-ink` | flat, single band | circles + capsules | very thick, uniform | hard round, 2px offset shadow | fat round sparks | snappy, big squash |
| 1 | `paper-cut` | stacked paper layers with offset shadows | rounded slabs | none, layers separate by shadow | square corners, drop shadow | torn squares | gentle, low squash |
| 2 | `neon-arcade` | dark grid + horizon lines | hexagons | thin bright contour | sharp corners, inner glow ring | streaking dots | fast, sharp tilt |
| 3 | `chalkboard` | dusty texture dots | hand-wobbled shapes | double stroke, slight offset | boxy with dashed border | chalk puffs | loose, wobbly |
| 4 | `clay-soft` | soft blobs, big radius | fat rounded everything | no ink, deep soft shadow | pill, thick inner highlight | round blobs | slow, heavy squash |
| 5 | `sticker-pop` | scattered confetti shapes | shapes with white die-cut border | white outer + dark inner | die-cut sticker edge | star bursts | poppy, scale overshoot |
| 6 | `pixel-chunk` | stepped block horizon | axis-aligned rects only | 1-step chunky | square, no radius | square pixels | stepped, no easing |
| 7 | `glossy-candy` | radial sheen + bubbles | spheres with highlight | thin dark | pill with top gloss band | round with sparkle | bouncy |
| 8 | `flat-minimal` | plain, one accent shape | simple geometry | none | thin hairline border | small dots | restrained |
| 9 | `comic-halftone` | halftone dot field | circles + speech-bubble tails | thick varying width | ragged burst panel | bang shapes | exaggerated |
| 10 | `wooden-toy` | plank stripes | thick rounded blocks | medium warm ink | chamfered corners | wood chips | chunky |
| 11 | `felt-fabric` | stitched grid | soft rounded | dashed stitch outline | stitched border | fuzz dots | soft |
| 12 | `blueprint` | fine grid + rulers | wireframe shapes | thin, technical | rect with corner ticks | crosshair ticks | precise |
| 13 | `sunset-vapor` | gradient bands + sun disc | capsules | thin | wide radius, scanline band | drifting dots | floaty |
| 14 | `deep-sea` | drifting bubbles + rays | teardrops | medium | wave-top panel | rising bubbles | slow drift |
| 15 | `space-opera` | starfield + planets | pointed shapes | medium | angled corners, HUD brackets | streak sparks | zero-g glide |
| 16 | `jungle-block` | layered leaves | organic blobs | thick | leaf-notch corner | leaf flecks | springy |
| 17 | `desert-dusk` | dune bands | wide low shapes | medium | rounded top only | sand grains | lazy |
| 18 | `ice-crystal` | faceted shards | angular polygons | thin crisp | faceted corners | shard splinters | brittle, quick |
| 19 | `lava-forge` | cracked bands | heavy slabs | very thick | riveted plate | ember flecks | heavy |
| 20 | `origami` | folded triangles | triangles + planes | crease lines | folded corner flap | paper shards | crisp |
| 21 | `balloon-fair` | bunting + ribbons | ovals | medium | scalloped edge | ribbon curls | buoyant |
| 22 | `night-market` | lantern rows | lantern capsules | medium warm | banner panel | lantern glow motes | swaying |
| 23 | `retro-print` | offset misregistration | chunky rounds | offset double ink | misaligned border | halftone dots | rough |

## Form modifiers — 8

The modifier is not decoration: it overrides part of the artKey row and is **mandatory work**.
Whatever it touches counts as one of the R3 deltas, and it must be visible in a still screenshot.

| # | modifier | What it overrides (concrete) |
|---|---|---|
| 0 | `ink-heavy` | `inkFor` ratio ×1.6 with a second outer contour at ×1.8 in `INK_TEXT_DARK`; shadow offset 0.6u |
| 1 | `ink-none` | no contour at all; separation comes from an offset shadow (0.8u) and a rim of `darken(role, 0.15f)` |
| 2 | `micro-detail` | every prop carries 2 inner detail shapes ≤1.5u (seams, rivets, scales, panel lines); background count ×1.5 |
| 3 | `mega-simple` | props reduce to one shape + one highlight; background element count halved, sizes ×1.4 |
| 4 | `tall-hud` | HUD becomes a vertical column on one side; score pill becomes a stacked badge; extras run under it |
| 5 | `wide-hud` | HUD becomes a full-width top banner with divider ticks; score centred, extras flanking |
| 6 | `burst-trails` | `burst` count ×2, particles gain a fading trail plus one expanding ring per event |
| 7 | `pulse-idle` | every idle element breathes (scale ±4%, phase = index × 0.6) and scenery drift doubles |

A pair is written `artKey/modifier`, e.g. `deep-sea/ink-none`.

## Rotation guidance

Use the formula above. When a pair is taken by this batch **or any sibling batch**, advance by
`STRIDE` (not by 1) and re-check. Never reuse a pair, never hand two consecutive modules the same
background motif family or the same button corner language.

## Used

| # | Batch | Module | Game template | artKey/modifier | 3 non-colour differences | Date |
|---|---|---|---|---|---|---|
| 1 | 1087 | jelly_jump_unite_yacht_hit | jelly_jump | glossy-candy/pulse-idle | Floating translucent candy bubbles & radial sheen; Pill-shaped candy platforms with curved top gloss reflection bands; Candy pill dialog cards and buttons with curved gloss highlight strips | 2026-09-19 |
| 2 | 1087 | sky_dash_bid_next_fly | sky_dash | sticker-pop/wide-hud | Scattered floating confetti diamonds & stars; Die-cut sticker props with dual white outer / dark inner border; Full-width top banner wide-HUD with vertical divider ticks | 2026-09-19 |
| 3 | 1087 | fruit_slice_even_lac_dale | fruit_slice | jungle-block/ink-heavy | Layered canopy jungle leaves & foliage banks; Heavy dual-ink organic fruit bodies with seed pips; Leaf-notch corner dialog cards and buttons with heavy double ink | 2026-09-19 |
| 4 | 1087 | block_stack_panda_krill_aim | block_stack | chalkboard/mega-simple | Mega-simple halved background chalk dust count (7 large 2.2u dots); Mega-simple minimalist chalk slabs (single pure rect + single chalk glint, 0px radius); Boxy dialog cards and buttons with single solid chalk stroke | 2026-09-19 |
| 5 | 1087 | bubble_pop_oak_sienna_quill | bubble_pop | paper-cut/ink-none | Layered cut-paper cloud silhouettes & drifting confetti; Zero-ink layered paper-cut bubbles with soft offset drop shadows and rim shading; Crisp origami folded-corner cards and buttons with zero stroke and warm paper rim | 2026-09-19 |
| 6 | 1087 | dino_run_rye_kindle_inlet | dino_run | retro-print/pulse-idle | Offset misregistration plates & halftone raster clouds; Chunky printed dino & cacti with offset ink registration stamps; Misaligned border panels and stadium buttons with offset print drop stamp | 2026-09-19 |
| 7 | 1087 | snake_bite_gloss_yacht_leap | snake_bite | balloon-fair/wide-hud | Fairground bunting pennants & rising balloons with strings; Buoyant balloon-animal snake segments & knotted berry; Scalloped carnival marquee panels and wide-HUD top banner with divider ticks | 2026-09-19 |
| 8 | 1087 | brick_breaker_kindle_cat_bat | brick_breaker | lava-forge/mega-simple | Halved count large incandescent embers & molten forge moon; Mega-simple monolithic forged iron slabs with single top highlight & molten core orb; Heavy riveted iron slab panels with 4 corner rivets and heavy ingot buttons | 2026-09-19 |
| 9 | 1087 | tap_tiles_keen_zorilla_idle | tap_tiles | desert-dusk/ink-none | Sweeping desert dune bands & lazy dusk sun; Zero-contour rhythm tiles with rounded tops, 0.8u drop shadow, darken rim & solar glyphs; Rounded-top dusk dialog cards and buttons with zero stroke and warm dusk rim | 2026-09-19 |
| 10 | 1087 | whack_mole_fly_xbox_seek | whack_mole | space-opera/pulse-idle | Ringed gas giant & constellation star vectors; Saucer-helmeted alien moles & spiked orbital space mines; Futuristic telemetry command panels and pulse-idle breathing | 2026-09-19 |
| 11 | 1087 | memory_match_gab_let_zebra | memory_match | neon-arcade/micro-detail | Synthwave arcade perspective grid & drifting diamond nodes with accent ticks; Chamfered cyber-hex cards with inner neon hairline & corner circuit pads; Cyber-visor hexagonal panels with corner bracket ticks and digital battery life indicators | 2026-09-19 |
| 12 | 1087 | merge_2048_urn_xenops_tan | merge_2048 | sunset-vapor/wide-hud | Segmented retro vapor sun disc with scanlines & drifting motes; Wide stadium capsule 2048 tiles with top scanline gloss bands; Full-width top banner wide-HUD with divider ticks & scanline stadium cards | 2026-09-19 |
| 13 | 1087 | color_switch_jet_zircon_glide | color_switch | felt-fabric/mega-simple | Halved count (10) embroidered cross-stitch stars & stitched grid; Flat felt cloth disc ball with button pupil eyes & 0 shadows; Flat felt dialog cards and buttons with 1px stitched border and 0 shadows | 2026-09-19 |
| 14 | 1087 | meteor_dodge_urial_umbra_jade | meteor_dodge | comic-halftone/ink-none | Comic halftone raster dot matrix & shaded planet orb; Sleek zero-ink pop-art rocket with swept wings & cratered meteors; Zero-ink comic thought-box cards and buttons with 0.8u drop shadows | 2026-09-19 |
| 15 | 1087 | fish_hook_vex_rose_jetty | fish_hook | desert-dusk/micro-detail | Sweeping sunset dunes & low glowing sun with accent scrub; Streamlined low sand-fish with etched scale crescents & felucca skiff; Rounded-top dusk dialog panels with corner notch ticks and flask life badges | 2026-09-19 |
| 16 | 1087 | block_puzzle_heron_yard_yolk | block_puzzle | clay-soft/wide-hud | Floating squishy clay dough blobs with slow oscillation; Fat rounded plasticine tetrominoes with thick highlight & deep soft shadow; Full-width top banner wide-HUD with divider ticks & pill clay dialog panels | 2026-09-19 |
| 17 | 1087 | match_three_even_zone_blue | match_three | space-opera/ink-heavy | Deep interstellar starfield & ringed gas giant; Pointed cosmic nova crystal gems & spacecraft bulkhead enclosure; Angled telemetry HUD pill & double ink contours with 0.6u shadow | 2026-09-19 |
| 18 | 1087 | sling_shot_hub_gecko_slow | sling_shot | neon-arcade/mega-simple | Synthwave perspective grid & retro sun horizon (halved count); Pure rectangular fortress blocks & square projectile core (0 radius, 0 shadow); Boxy rectangular cyber panels & buttons with sharp neon borders | 2026-09-19 |
| 19 | 1087 | space_wing_faw_crane_nice | space_wing | sunset-vapor/burst-trails | Striped vapor sun sphere & pastel dusk motes; Aerodynamic stadium-wing fighter with twin thrusters & saucer foes; Stadium capsule score pill & buttons with expanding shockwave burst trails | 2026-09-19 |
| 20 | 1087 | tower_guard_pale_eagle_nudge | tower_guard | bold-ink/ink-none | Bold graphic sun disc & diagonal terraced slopes; Fortified tower plinths & creeps defined by value contrast & soft drop shadows; Zero-ink graphic dialog panels & buttons with 0.8u drop shadow | 2026-09-19 |








## Game ↔ template map (reference)

| Template id | Genre | Main visual carriers |
|---|---|---|
| `jelly_jump` | endless platformer | hero blob, platform slabs, cloud layer |
| `sky_dash` | one-tap flyer | bird, gate pillars + caps, ground strip |
| `fruit_slice` | gesture action | fruit bodies, blade trail, halves |
| `block_stack` | timing | block slabs, crane, city skyline |
| `bubble_pop` | match-3 shooter | bubble grid, shooter, aim dots |
| `dino_run` | runner | runner, cactus/bird hurdles, ground dashes |
| `snake_bite` | grid classic | snake segments, apple, board checker |
| `brick_breaker` | paddle arcade | brick rows, paddle, ball |
| `tap_tiles` | rhythm | lane tiles, note glyph, hit line |
| `whack_mole` | reaction | mole, holes, grass field |
| `memory_match` | memory | card faces + backs, symbols |
| `merge_2048` | sliding puzzle | numbered tiles, board frame |
| `color_switch` | timing | rotating rings, ball, swatch |
| `meteor_dodge` | dodger | ship, meteors, starfield |
| `fish_hook` | casual | fish, hook + rope, boat, water bands |
| `block_puzzle` | falling blocks | tetromino cells, ghost, next/hold boxes |
| `match_three` | swap puzzle | gem shapes, board frame, progress bar |
| `sling_shot` | physics | sling, projectile, towers, trajectory dots |
| `space_wing` | shooter | ship, foes, bullets, boss bar |
| `tower_guard` | tower defence | path, towers + barrels, creeps, build bar |
