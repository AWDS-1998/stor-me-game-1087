---
name: design-artdirection
description: Choose an unused art direction and turn it into a concrete, code-shaped spec for one game.
---

# design-artdirection

**Input:** `<MODULE>.analysis.md` + `theme_registry.md`. **No code reads.**
**Output:** `.agents/artifacts/<MODULE>.art.md`, ≤80 lines.

## Choosing (never "the first free row" — that is how two batches become twins)

1. Take `BATCH_N`, `OFFSET`, `STRIDE` and the `TAKEN` set the workflow computed in step 3b.
2. Candidate for module `i`: `key = row[(OFFSET + i*STRIDE) mod 24]`,
   `modifier = modifiers[(BATCH_N + i*3) mod 8]`.
3. Reject the candidate if `key/modifier` is in `TAKEN` (this workspace **or** a sibling batch), or
   if it repeats the previous module's background motif family or button corner language.
   On reject, advance `i` by one `STRIDE` step and re-check; after 24 rejected keys, keep the key
   and rotate the modifier instead.
4. Halt and ask the user only when all 192 pairs are taken.
5. State the choice in one line: `pair <key>/<modifier> · batch <BATCH_N> · rejected <n>`.

## Writing the spec (this is the part that makes the reskin strong)

Vague adjectives are useless to the engineer. Every line below must be executable: a shape, a
number in `u`, a colour role, or a formula. Cover all eight, mark the five (or more) you commit to.

0. **Modifier obligations** — write first what the modifier forces (from the modifiers table):
   the exact `inkFor` ratio, the HUD arrangement, the particle counts or the idle pulse. These are
   not optional flavour; QA counts them as a mandatory delta.
1. **Background motif** (mandatory) — what `drawScenery` draws after the edit: element type, count, size in `u`,
   placement rule, drift/parallax rule, which colour roles (`SCENE_FAR`, `SCENE_NEAR`, `SKY_*`,
   `withAlpha`). Example: "18 chevrons, 9u wide, rows every 14u, offset by row parity, drifting at
   `cameraY * 0.06`, `SCENE_FAR` at alpha 90".
2. **Silhouette family** (mandatory) — the shape props become and the radius formula, e.g. "capsules:
   `radius = min(w,h) * 0.5`" or "hexagons via `tmpPath` with 6 points at `r`".
3. **Face system** — eye outer shape and size ratio, pupil ratio, highlight, mouth curve strength,
   plus **one accessory** drawn from existing colour roles (brow bar, cheek dots, antenna, fin).
4. **Outline signature** — the new `inkFor` ratio (and clamp), plus any second contour: offset
   double stroke, outer light rim, or none-with-shadow.
5. **HUD identity** — score pill: shape, size, position; how lives/wave/moves/level sit around it.
6. **Panel & button system** (mandatory) — panel corner radius in `u`, border weight, shadow offset, any notch
   or tab; button corner language and pressed offset; chip shape.
7. **Particle language** — what `burst` emits (shape, count range, spread, size), and whether FX
   leaves trails or rings.
8. **Motion signature** — which *visual* amplitudes change and to what: squash factor, tilt degrees,
   pop scale, flash decay, shake magnitude. **Never** a physics or difficulty constant.

Close with:

```
pair: <artKey>/<modifier>   batch: <BATCH_N>
commit: <list the ≥5 numbered deltas you are promising — 1, 2, 6 and the modifier's are mandatory>
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. …
  2. …
  3. …
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
```

## Output rules
- ≤80 lines, no prose paragraphs, no source code.
- Every number carries its unit (`u`, degrees, alpha 0–255, ratio).
- If the game has no hero (e.g. `merge_2048`, `match_three`), replace delta 3 with a
  "tile/gem face system" and say so explicitly.
