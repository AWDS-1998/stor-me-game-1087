---
description: Pre-release gate for a reskinned batch of games. Proves nothing drifted before anything ships.
---

1. Discover `TARGETS` as in `1-reskin.md`.

2. **Balance drift check (blocking).** For each module, diff sections 5 and 6 against
   `.agents/artifacts/<MODULE>.fences.txt` (the scout's pre-edit snapshot; if the module was
   committed before the reskin, `git diff` that commit instead). Any changed number, comparison or formula = FAIL with
   the exact line. Reskins do not change difficulty.

3. **Palette contract check (blocking).** In `<Name>Style.java`: exactly 15 `public static final
   int` colour lines, names and order unchanged, values opaque `0xFF......`. In `MainActivity.java`:
   zero colour literals, zero `Color.parseColor`, zero emoji in drawn strings.

4. **Structure check (blocking).** Nine section banners present and in order. Every helper listed in
   `RULES.md → R4` still exists with its original signature. `update()` still starts with the
   `w <= 0f` guard.

5. **Build check (blocking).** `./gradlew assembleDebug` per module. Record pass/fail.

6. **Distinctness check.** Read this registry **and every sibling batch registry**
   (`../*/.agents/theme_registry.md`): no duplicate `artKey/modifier` pair anywhere, no two
   consecutive modules sharing background motif family or button corner language. Each row carries
   three non-colour differences. For any game template a sibling batch also shipped, state the
   three differences against that batch's version — this is the check that keeps batch N+1 from
   looking like batch N.

6b. **Play readiness (blocking).** Per module, using `play-policy-compliance`,
   `play-data-safety`, `play-content-rating` and `play-release-management`:
   - `.agents/artifacts/<MODULE>.listing.md` exists and its final line is `( نسبة النجاح NN% )`
     with `NN ≥ 95` and zero blockers. Missing or lower = not releasable.
   - Declaration consistency: manifest has no `INTERNET` and no permissions; no ads, billing,
     analytics or crash SDK in `app/`; the listing's "no ads / no purchases / offline" claims, the
     data safety answers, the ads declaration and the content rating all agree.
   - Artifact: `bundleRelease` produced an `.aab`, signed with the catalogue upload key, and
     `versionCode` is higher than the last upload for this `applicationId`.
   - `targetSdk` meets Play's current requirement (read it from the console, not from memory).
   - Screenshots in `content/` were captured from this build.
   Evidence to paste:
   ```bash
   aapt2 dump badging app-release.apk | grep -E "package|uses-permission|application-label"
   grep -rniE "gms\.ads|applovin|unity\.ads|firebase|analytics|billing" app/src app/build.gradle || echo clean
   ```

7. **Playability smoke test.** Install the debug APK, launch, press PLAY, drive the primary input
   for ~5 seconds, confirm: no crash in `logcat -b crash`, score reacts, pause panel opens, the
   game-over panel shows a score, sound toggle works.

8. Print `MODULE | balance | palette | structure | build | distinct | listing% | smoke` and a
   one-line verdict, closing with the batch average as
   `batch <BATCH_N> — ( نسبة النجاح NN% ) — releasable: <k>/<n>`.
   Any blocking FAIL means the batch is not releasable — list the exact fixes, do not ship.
