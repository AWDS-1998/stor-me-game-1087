---
name: analyze-game
description: Read one generated game and record exactly which draw code carries its look. No changes.
---

# analyze-game

**Input:** `MODULE` (a project directory).
**Output:** `.agents/artifacts/<MODULE>.analysis.md` (≤40 lines) **and**
`.agents/artifacts/<MODULE>.fences.txt`. No edits to the module.

## Steps

1. Locate `app/src/main/java/**/MainActivity.java` and `**/*Style.java`. Missing either → write a
   one-line `⚠ skipped` artifact and stop.
2. Read `MainActivity.java` in full once. Confirm the nine section banners exist; note any drift.
3. From **section 1** record `GAME_TITLE`, `GAME_TAGLINE`, and the template id (prefix of `PREFS_NAME`).
4. From **section 4** record: the unit (`u = w / 100`), where the board/ground/HUD sit
   (`boardTop`, `groundY`, `barTop`, …), and the `layoutUi` geometry of buttons and chips.
5. From **section 7** record, per helper, one line each:
   - `drawScenery` — what the background is made of today (count, shape, drift rule)
   - `drawWorld` — the draw order and which shapes are the props
   - `drawHud` — what sits beside `drawScorePill`
   - `drawOverlay` — panel top/height fractions per state
6. From **section 8** record the current *silhouette family* (circle / rounded-rect / polygon),
   the `inkFor` ratio, the eye+mouth construction, the panel corner radius and shadow offset,
   the button shape, and what `burst` emits.
7. From `<Name>Style.java` list the 15 constant names in order (names only — values are irrelevant
   to you) and the three typefaces.
8. Record the **read-only fences** you must not cross: the line numbers where section 5 starts and
   where section 7 starts.
9. **Snapshot those fences.** Copy sections 5 and 6 verbatim into
   `.agents/artifacts/<MODULE>.fences.txt`, first line `# <MODULE> sections 5-6 — pristine`.
   This file is the only proof QA has that the balance never moved (the batch folder holds no
   copy of the original template). Write it before the director is invoked, never after an edit.

## Output shape

```
# <MODULE> — analysis
template: <id>    title: <GAME_TITLE>
fences: logic 5–6 = lines <a>–<b> (read-only)
carriers:
  background: <one line>
  props:      <one line>
  hero/face:  <one line>
  hud:        <one line>
  panels:     <one line>
  particles:  <one line>
silhouette family: <circle|rounded|polygon>   ink ratio: <x>
palette order: SKY_TOP, SKY_BOTTOM, …
notes: <drift or oddities, or "none">
```

Never suggest a theme here. That is the director's job.
