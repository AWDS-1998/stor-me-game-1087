---
name: apply-reskin
description: Turn an art spec into surgical edits inside sections 4, 7, 8 and the FX helpers of section 9.
---

# apply-reskin

**Input:** `<MODULE>.art.md` + the module's two Java files.
**Output:** edits only. One `multi_edit` per file. ≤6 lines of chat.

## Where each delta lives

| Delta | File | Exact target |
|---|---|---|
| Background motif | `MainActivity.java` | body of `private void drawScenery(Canvas canvas)` |
| Prop silhouette | `MainActivity.java` | the game specific draw helpers in section 6/7 comment block (`drawPlatform`, `drawGate`, `drawFoe`, `drawGem`, `drawBody`, `drawCreep`, …) and `drawBlock` |
| Face system | `MainActivity.java` | `drawEyes`, `drawSmile` when the module has them (16–19 of 20 do) + the hero draw helper; for faceless games restyle the tile/gem face instead |
| Outline signature | `MainActivity.java` | `inkFor` body (section 8) |
| HUD identity | `MainActivity.java` | `drawScorePill`, `drawHud` extras |
| Panels & buttons | `MainActivity.java` | `drawPanel`, `drawButton`, `drawChip`, and `layoutUi` for geometry |
| Particles | `MainActivity.java` | `burst`, `drawParticles` |
| Motion signature | `MainActivity.java` | only the amplitudes read by the draw layer (`squash`, `flash`, `pop*`, `shake = … * u` assignments inside draw/FX paths) |

## Method

1. Read both files in full **once**. Map every helper you will touch to its current body.
2. Draft all edits for `MainActivity.java`, then send them as a **single** `multi_edit`.
   Same for `<Name>Style.java` if (and only if) a helper like `withAlpha` needs a sibling —
   colour constants themselves are never touched.
3. Replace whole helper **bodies**, never their signatures. Keep braces balanced; re-read the
   edited region if an edit spans more than ~30 lines.
4. Anything you draw takes its colour from a `<Name>Style` role, optionally via
   `withAlpha / mix / lighten / darken`. If you need a new shade, derive it: `mix(PROP_COLOR,
   TEXT_LIGHT, 0.3f)` — never a literal.
5. Outline widths go through `inkFor(size)`. If the spec asks for a double contour, draw the
   outer pass first at `inkFor(size) * 1.8f` in `INK_TEXT_DARK`, then the inner pass.
6. New shapes reuse the shared scratch objects (`tmpRect`, `tmpPath`, `fill`, `ink`, `text`) and
   restore paint state: if you set `fill.setStyle(STROKE)`, set it back to `FILL` before returning.
   Leaving `fill` in STROKE mode is the classic cause of a whole screen turning into outlines.
7. If you add a field (e.g. a wobble phase), declare it in the section 3 "game specific" block and
   advance it in the draw layer or in `updateAttract` — **never** inside `update()`'s play branch.
8. After the edits, re-read the two helpers you changed most and confirm braces and paint state.

## Never
- Never touch sections 5 and 6, `Sfx`, `sfx.play(...)` call sites, prefs keys, package or file names.
- Never rename a constant, change a helper signature, or drop a section banner.
- Never add an asset, a dependency, a permission or an emoji.
- Never paste source into chat; cite file + helper name instead.

## Done when
All committed deltas from the spec exist in code, the file compiles in your head (braces, types,
paint state), and you can name the three non-colour differences a reviewer will see.
