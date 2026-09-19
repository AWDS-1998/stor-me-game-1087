# Hard Rules — Game Reskin Crew (single source of truth)

> `verify-reskin` reads this file in full. Everything here is a HARD FAIL unless stated otherwise.

---

## R1 — The palette is already generated (HARD FAIL)

The generator rewrote all 15 colour constants and the 3 typefaces in `<Name>Style.java`
**before** the agent ran, using its own hue engine.

- **MUST NOT** rename, add, remove or reorder any `public static final int NAME = 0xAARRGGBB;`
  line. The generator matches those lines literally; renaming one breaks every future reskin.
- **MUST NOT** hand-pick new hex values "because they look nicer".
- **MUST NOT** write a colour literal (`0x...`, `Color.rgb(...)`, `Color.parseColor`) anywhere in
  `MainActivity.java`. Every colour comes from `<Name>Style.NAME`, optionally through
  `withAlpha / mix / lighten / darken`.
- **MUST NOT** write `Typeface.DEFAULT_BOLD` in the style file (the font injector would corrupt it).
- Alpha never lives in a constant — always `withAlpha(COLOR, 0..255)`.

The colour *roles* are fixed and meaningful; respect them when you re-map surfaces:
`SKY_TOP`/`SKY_BOTTOM` background gradient · `SCENE_FAR`/`SCENE_NEAR` parallax ·
`HERO_COLOR`/`HERO_SHADE` player · `PROP_COLOR`/`PROP_ALT` gameplay objects ·
`BONUS_COLOR` rewards · `DANGER_COLOR` hazards · `PANEL_BG` dialogs ·
`BUTTON_COLOR` primary button · `TEXT_LIGHT` near-white · `TEXT_DARK` near-black ·
`INK_TEXT_DARK` the cartoon outline ink (must stay the darkest thing on screen).

## R2 — Gameplay and balance are frozen (HARD FAIL)

Read-only regions of `MainActivity.java`:

- **Section 5** — `resetWorld`, `startGame`, `endGame` and the whole difficulty block
  (`gravity()`, `jumpSpeed()`, `gapForDifficulty()`, `fallInterval()`, `creepHp()`, `foeSpeed()`,
  `maxLaunchSpeed()`, `spawnInterval()`, … whatever that game calls them).
- **Section 6** — `update(float dt)` and every helper it calls for rules, collision or scoring.
- Any comment that explains a derived constant (e.g. "gap is a fraction of `v^2 / (2g)`") is a
  contract, not decoration: the number it guards stays.
- `Sfx` (section 9) and every `sfx.play(...)` call site: frozen. The voices and their rate limits
  are tuned; re-pointing an event to another voice is out of scope for a reskin.

You may *read* these sections freely — you often need `heroR`, `cellSize` or `groundY` to draw.

## R3 — Depth checklist — ≥5 of 8, with 3 mandatory (HARD FAIL)

A reskin that only changes corner radii is rejected. Deliver at least five of the eight below,
and deltas **1, 2 and 6 are mandatory every time** — they are what a person actually sees first.
The delta your `modifier` targets is mandatory too (an `ink-heavy` module must move #4, a
`burst-trails` module must move #7, a `tall-hud`/`wide-hud` module must move #5, and so on).

| # | Delta | Evidence QA looks for |
|---|---|---|
| 1 | **Background motif** replaced | `drawScenery` body rewritten: a different generator (clouds → chevrons → dot grid → arcs → skyline → waves) |
| 2 | **Silhouette language** of props | prop draw code moves between families: circle ↔ rounded-rect ↔ hexagon ↔ capsule ↔ beveled slab; radius formula changed |
| 3 | **Character face system** | new `drawEyes`/`drawSmile` body: eye shape, pupil size, brow/lid, blink, cheeks, or an accessory shape on the hero |
| 4 | **Outline signature** | `inkFor` ratio changed (or a second contour/offset shadow added) so the ink reads thicker/thinner/double |
| 5 | **HUD identity** | `drawScorePill` reshaped or relocated + HUD extras (lives, wave, moves) restyled |
| 6 | **Panel & button system** | `drawPanel` / `drawButton` / `drawChip` bodies: new corner language, border weight, offset shadow, notch, tab, or inner highlight |
| 7 | **Particle & FX language** | `burst` emits a different shape/count/spread, or particles get trails, squares, stars, rings |
| 8 | **Motion signature** | visual-only tuning of `squash`, tilt, `pop`, `flash`, `shake` **amplitudes used by the draw layer** (never the physics constants of R2) |

## R4 — Structure is preserved (HARD FAIL)

- The nine section banners stay, in order, with their titles.
- Helper **names and signatures** are immutable — bodies may change freely.
  - Present in **every** game (verified across the catalogue): `inkFor`, `drawScenery`,
    `drawWorld`, `drawHud`, `drawOverlay`, `drawScorePill`, `drawPanel`, `drawButton`,
    `drawChip`, `drawOutlinedText`, `getIcon`, `burst`, `drawParticles`.
  - Present **only when that game uses them**: `drawEyes`, `drawSmile`, `drawShadowEllipse`,
    `drawCloud`, `drawStarShape`, `drawHeart`, `drawBlock`, `popText`. Do not invent them into a
    module that never had them, and do not delete one a module does have.
- `update()` keeps its `w <= 0f` guard (the first frame runs before `onSizeChanged`).
- Difficulty chips keep `hitExact`; forgiving `hit` on stacked chips makes them overlap.
- No new dependency, no `androidx`, no asset file, no network, no permission, `minSdk 21`.
- **NO EMOJIS** in any drawn string or label. Use shapes or the shipped vector icons.

## R5 — Distinctness, within the batch AND across batches (HARD FAIL on collision)

- The chosen pair `artKey/modifier` must be absent from this workspace's `theme_registry.md`
  **and** from every sibling batch registry reachable at `../*/.agents/theme_registry.md`.
- The walk order is the batch formula in `theme_registry.md` (`OFFSET` + `STRIDE` from the batch
  number). Never start at row 0 "because it is first" — that is what makes two batches twins.
- Consecutive modules must not share: background motif family, prop silhouette family, or
  button corner language. Rotate them deliberately.
- A reviewer placing this batch's screenshots next to the **previous batch's** screenshots must be
  able to name three differences that are not colour, on the same game template. QA asks for
  exactly that in the summary line.

## R7 — The pristine fences must be captured before editing (HARD FAIL)

Nothing in the batch folder holds the original template, so "diff against the pristine template"
is only enforceable if the agent makes its own copy first. `analyze-game` therefore writes, before
any edit exists:

```
.agents/artifacts/<MODULE>.fences.txt     ← verbatim sections 5 and 6 of MainActivity.java
```

`verify-reskin` and `3-release-audit.md` diff against that file (or `git diff` if the module was
committed before the reskin). A module whose `fences.txt` is missing cannot pass QA — re-run the
scout, do not wave it through.

## R6 — It still has to build

`./gradlew assembleDebug` must pass after the edit. A reskin that does not compile is reverted,
not "fixed later".
