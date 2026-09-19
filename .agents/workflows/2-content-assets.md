---
description: Produce store content and a screenshot plan for every reskinned game, scored against Google Play policy before anything can be uploaded.
---

1. Discover `TARGETS` exactly as in `1-reskin.md` step 1. Require that each module already has a
   registry row; a game without a passed reskin is skipped with `⚠ not reskinned`.

2. For each `MODULE` read only: `GAME_TITLE`, `GAME_TAGLINE`, the difficulty helpers (for the
   feature list), the `SharedPreferences` keys (for the "what is saved" line), the manifest (for the
   permissions/network facts), `theme_registry.md` row (for the visual adjectives) and
   `content/information.txt`.

3. **Write the listing against policy, not from imagination.** Load `play-store-listing` and
   `play-policy-compliance` once for the run, then write `content/information.txt` in place:
   - **Title** — the game's own name, ≤30 characters, no keywords, no emoji, no ALL CAPS, no price.
   - **Short description (≤80 chars)** — verb-first, names the core loop, one sentence.
   - **Long description (≤4000 chars)** — four short paragraphs: the loop · what makes a run tense ·
     the three difficulties and what each actually changes · what is saved locally. State plainly:
     no ads, no in-app purchases, no network, no permissions, no account, works offline.
   - **Feature bullets** — 5–7 lines, each a fact that exists in the code.
   - Never invent leaderboards, multiplayer, cloud save, achievements, daily rewards or IAP.
   - Never write a banned token: emoji, `!!!`, "best", "#1", "top", "free", "sale", "download now",
     a competitor's name, a review quote, or a link to any store.

3b. **Policy audit (blocking).** Run the skill `audit-play-listing` on the text you just wrote.
   It scores four sections — policy 45, metadata 20, accuracy 25, quality 10 — and prints:

   ```
   <MODULE> — Play listing audit
   A policy      45/45
   B metadata    18/20   (B2 -2: short description is 86 chars, line 6)
   C accuracy    25/25
   D quality     10/10
   ( نسبة النجاح 98% )   verdict: READY   blockers: 0
   ```

   - Any **A** failure = `REJECTED`, total capped at 59%: rewrite the sentence, re-score.
   - Below **95%**: apply the listed fixes to `content/information.txt`, then re-score.
   - A module may leave this workflow only at `READY` (≥95%, zero blockers).
   - Store the final block in `.agents/artifacts/<MODULE>.listing.md` — the release audit and the
     next batch both read it (D3 compares sentences across batches to keep listings unique).

4. Write `content/screenshots.md`: 6 shots per game, each with the exact in-game moment to capture
   (menu with the art direction visible, a mid-action frame, a reward/combo frame, the pause panel,
   the game-over panel with a real score, the difficulty chips). Note the device frame, that the HUD
   must be legible at thumbnail size, and that every shot comes from the build being uploaded —
   never a mock-up (`play-store-listing` → graphic assets).

5. Keep everything factual. If a claim cannot be traced to code, delete it.

6. Print the batch line and commit:

   ```
   batch <BATCH_N> — <n> modules   average ( نسبة النجاح 97% )   ready: 20/20   blocked: 0
   ```

   Commit and push `content/` and `.agents/artifacts/*.listing.md` for every module.
