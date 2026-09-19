---
description: Reskin every generated game in this workspace. One unique art direction per game, zero gameplay edits, minimum tokens.
---

1. Parse the invocation. `/reskin <module>` → `TARGETS = [<module>]`. `/reskin`, `/reskin all`,
   `/reskin *` → auto-discover: every direct subdirectory of the workspace root that contains
   `app/src/main/java/**/MainActivity.java` **and** `app/src/main/java/**/*Style.java` **and**
   whose `MainActivity.java` contains `Choreographer` (that marker is what separates a canvas
   game from a utility app). Sort by the order in `theme_registry.md` → *Game ↔ template map*.

2. Print `TARGETS` on one line plus the mode (`single` / `batch`). Empty list → ask the user, stop.

3. Load context **once** for the whole run: `agents.md`, `RULES.md`, `theme_registry.md`.
   Never reload them per module.

3b. **Batch identity + cross-batch memory (do this before any module).**
   - `BATCH_N` = trailing digits of the workspace folder name; compute `OFFSET` and `STRIDE`
     with the formula in `theme_registry.md`.
   - `ls -d ../*/.agents/theme_registry.md 2>/dev/null` and read every one you find. Collect all
     `artKey/modifier` pairs from their *Used* tables into `TAKEN`.
   - Print one line: `batch <BATCH_N> · offset <n> · stride <n> · taken <count> pairs from
     <k> sibling batches`. This line is the proof the run is not a clone of the last one.

4. `mkdir -p .agents/artifacts`.

5. For each `MODULE`, run steps 6–9, then print `[i/N] <MODULE> ✓ <artKey>` and continue.
   Never stop between modules unless a gate fails.

6. **@scout** — skill `analyze-game`. Outputs two artifacts: `<MODULE>.analysis.md` (≤40 lines)
   and `<MODULE>.fences.txt` (verbatim sections 5–6, the balance evidence QA diffs against).
   Gate: either file missing → `⚠ skipped`.

7. **@director** — skill `design-artdirection`. Pick the pair `artKey/modifier` the batch
   formula lands on (skipping anything in `TAKEN`), then write
   `artifacts/<MODULE>.art.md` (≤80 lines) with a **concrete** spec:
   - background motif: what `drawScenery` draws now, with counts, sizes in `u`, and drift rule
   - silhouette family + the radius/shape formula for props
   - face system: eye shape/size, pupil, mouth curve, one accessory
   - outline signature: new `inkFor` ratio and any second contour
   - HUD: score pill shape + position, how extras are laid out
   - panel/button/chip corner language, border weight, shadow offset
   - particle language: shape, count, spread, lifetime feel
   - motion signature: which visual amplitudes move and by how much
   Gate: if all 192 pairs are taken, halt and ask the user. A single exhausted `artKey` is not
   a halt — take it in a free modifier, or step on by `STRIDE`.

8. **@skinner** — skill `apply-reskin`. Apply the spec with one `multi_edit` per file, editing
   only sections 4, 7, 8 and the FX helpers of 9. Keep every helper signature. Never introduce a
   colour literal. Never touch sections 5 and 6.

9. **@qa** — skill `verify-reskin`. Gates: R1–R6. On pass, append the registry row (including the
   three non-colour differences). On fail, print the failing checks, mark `✗`, continue.

10. Final summary table: `MODULE | artKey/modifier | depth x/8 | build | status`, preceded by the
    batch line from 3b. Cite files, never paste them.

11. Commit and push every changed file (code + artifacts + registry) to GitHub, and verify the
    push succeeded before declaring the run complete.

## Token discipline
- ≤6 chat lines per step, no source code in chat.
- The analysis and art artifacts are the only shared context between personas.
- Cluster all edits of one file into a single `multi_edit`.
- Read `MainActivity.java` in full once per module — it is one file and the sections matter.
