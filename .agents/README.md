# .agents — Game Reskin Crew (Android Java, canvas games)

This folder ships with every batch of generated **games**. It tells an AI agent how to turn
a freshly generated batch into visually distinct products — without touching gameplay.

## What a generated game looks like

Every game in the catalogue is two Java files with a fixed shape:

```
app/src/main/java/<pkg>/MainActivity.java   ← whole game, sections 1..9 (see below)
app/src/main/java/<pkg>/<Name>Style.java    ← 15 colour constants + 3 typefaces
app/src/main/res/drawable/ic_*.xml          ← 6 shared vector icons
```

`MainActivity.java` is always laid out in the same nine sections:

| # | Section | Reskin? |
|---|---|---|
| 1 | Config (title, tagline, states) | title/tagline only |
| 2 | Activity lifecycle | **never** |
| 3 | View + state (fields, frame loop) | only to add visual fields |
| 4 | Layout (`onSizeChanged`, `layoutUi`) | **yes** — HUD/panel geometry |
| 5 | Session control + difficulty curve | **never** (balance lives here) |
| 6 | Update — game logic | **never** |
| 7 | Draw — `drawScenery` / `drawWorld` / `drawHud` / `drawOverlay` | **yes, this is the main surface** |
| 8 | Cartoon toolkit — `drawEyes`, `drawSmile`, `drawPanel`, `drawButton`, `drawChip`, `inkFor` … | **yes** |
| 9 | Input, FX, storage, `Sfx` | FX visuals yes, `Sfx` **never** |

## Why this is different from the apps crew

Utility apps are reskinned by restyling widgets. A canvas game has no widgets: its identity is
**shape language, background motif, character design, HUD geometry, particle style and motion
feel**. The workflow here targets exactly those, and the QA gate refuses a reskin that only
moved colours around — the program already did the colours before the agent was invoked.

## Entry points

- `/reskin` — reskin every game module in this workspace (see `workflows/1-reskin.md`)
- `/content` — store listing text, policy-scored, + screenshots plan (`workflows/2-content-assets.md`)
- `/audit` — pre-release gate (`workflows/3-release-audit.md`)

## Skills

| Skill | Use it for |
|---|---|
| `analyze-game` | read a module, record its look carriers, snapshot the balance fences |
| `design-artdirection` | pick the `artKey/modifier` pair and write the code-shaped spec |
| `apply-reskin` | turn the spec into surgical edits in sections 4, 7, 8 and FX |
| `verify-reskin` | gate one module against `RULES.md` |
| `audit-play-listing` | score store text against Play policy → `( نسبة النجاح NN% )` |
| `play-store-listing` | field limits, banned wording, graphic-asset specs |
| `play-policy-compliance` | the policy surface an offline game touches + declaration consistency |
| `play-data-safety` | the Data safety form, privacy policy, what flips "no data collected" |
| `play-content-rating` | IARC answers, target audience, the Families trap |
| `play-release-management` | bundle, signing, versionCode, target API, tracks, vitals |
| `android-java-essentials` | lifecycle, per-frame allocation, insets, prefs, release build |
| `canvas-game-quality` | frame pacing, reachable difficulty, readability, audio, performance |

Hard rules live in `RULES.md`. Taken looks live in `theme_registry.md`.

## Making batch N+1 look nothing like batch N

Each batch folder ships its own empty registry, so the crew would happily give `jelly_jump` the
same look in every batch. Three mechanisms stop that, and QA blocks on all three:

1. **Batch rotation** — the folder number (`stor-me-game-1081` → 1081) sets where the walk through
   the 24 art directions starts and how far each step jumps, so consecutive batches map different
   directions onto the same games.
2. **Form modifiers** — every look is a pair `artKey/modifier` (24 × 8 = 192), and the modifier
   forces real geometry work: outline weight, HUD arrangement, particle language or idle motion.
3. **Cross-batch memory** — before choosing, the crew reads every sibling batch's registry
   (`../*/.agents/theme_registry.md`) and treats those pairs as taken.

Mandatory deltas (background motif, prop silhouette, panel/button system, plus whatever the
modifier targets) mean the difference is always structural, never just hue.
