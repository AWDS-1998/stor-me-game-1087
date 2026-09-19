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
| _(append one row per passed module)_ | | | | | | |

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
