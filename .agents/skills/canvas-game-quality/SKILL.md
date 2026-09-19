---
name: canvas-game-quality
description: Make a canvas game feel fair and finished — frame pacing, reachable difficulty, readable HUD, honest randomness, clean audio.
---

# canvas-game-quality

`android-java-essentials` keeps the app correct. This keeps the **game** good. Every item is
checkable against the code; none of it is taste.

---

## Frame pacing and time

- One time source: `Choreographer`, `dt = (now - last) / 1e9f`.
- **Clamp `dt`** (≤ 0.05 s). Without the clamp, one slow frame teleports the hero through a wall
  and the player is killed by the GC.
- Update once per frame with the clamped `dt`; never run physics inside `draw`.
- Everything that moves is expressed per second (`speed * dt`), never per frame — otherwise the game
  is literally harder on a 60 Hz phone than on a 120 Hz one.
- Motion amplitudes used only by the draw layer (squash, tilt, flash) may be tuned freely; physics
  constants may not (`RULES.md → R2`).

## Fairness — the rule that separates a game from a toy

Every gap, gate, jump and window must be **provably reachable** from the game's own constants:

```java
// the ball can rise v^2 / (2g); a gap wider than that is a wall, not a challenge
private float maxJumpRise() { return jumpSpeed() * jumpSpeed() / (2f * gravity()); }
private float gapForDifficulty() {
    float reach = maxJumpRise();
    if (difficulty == 0) return reach * 0.55f;   // easy: 55% of the maximum
    if (difficulty == 2) return reach * 0.78f;   // hard: still inside reach
    return reach * 0.66f;
}
```

Checklist per genre:

| Genre | The derivation that must exist |
|---|---|
| jumper / flyer | vertical gap < max rise; horizontal gap < speed × airtime |
| runner / dodger | obstacle spacing > reaction distance = `speed × 0.35 s` |
| falling blocks | fall interval > the time a full move+rotate takes |
| shooter | bullet travel time < foe arrival time at the same lane |
| tower defence | path length ÷ creep speed > time to earn the first tower |
| timing / rhythm | hit window ≥ 90 ms at the fastest tempo |

Any comment that explains such a derivation is a contract. Changing the number without redoing the
derivation is a bug, not a balance tweak.

## Difficulty curve

- Three difficulties must change **what happens**, not just the score multiplier — speed, spacing,
  spawn interval, hazard count. The store text says exactly that, so it must be true.
- The curve inside a run is monotone and bounded: it ramps, then plateaus at a value a human can
  still play. An unbounded ramp is not "endless", it is a countdown to a guaranteed death.
- No unwinnable state: a spawn must never place a hazard where the player already is, and the game
  must never require an input that is impossible from the current position.

## Randomness

- One `Random` per run, seeded at `startGame`. Never `new Random()` per frame or per spawn.
- Bound the randomness so it cannot produce an impossible sequence (e.g. never two maximum gaps in
  a row at the hardest setting).
- Reward randomness must be visible and free: no chance-based purchases, no loot boxes — that turns
  the game into a gambling-classified product (`play-content-rating`).

## Readability

- HUD inside the insets; score legible at thumbnail size (the store screenshot is a thumbnail).
- The hero must stay distinguishable from props and hazards by **shape**, not only colour —
  palettes are regenerated per batch and colour-blind players exist.
- Outline ink stays the darkest element on screen (`INK_TEXT_DARK`); text keeps contrast against its
  panel in every generated palette.
- Never communicate a state with colour alone: a hazard is a different silhouette, a bonus has a
  different outline, a disabled chip is dimmed **and** flattened.

## Session flow

- Attract state on first launch, playable within one tap, no tutorial wall.
- Pause must be reachable with one thumb and must actually freeze the world.
- Game over shows the score, the best for that difficulty, and a one-tap retry.
- Best score per difficulty persists; a new best is announced.

## Audio

- Every event has a voice: tap, jump, land, collect, hit, fail, power, whoosh.
- Per-voice volume and a minimum gap between repeats; nothing may fire twice in the same frame.
- No harsh high-frequency content: a voice whose energy sits above ~3 kHz reads as a beep, not as a
  cartoon. Keep bodies warm and short (60–220 ms) with a fast decay.
- Sound toggle persists and silences everything, including the menu.
- All audio stops on pause and on window focus loss.

## Performance budget

- 60 fps on a mid-range phone: the whole `draw` under ~8 ms.
- Background elements are procedural and bounded (≤ ~40 shapes), particles pooled with a hard cap.
- No `saveLayer`, no per-frame `BitmapShader` rebuild, no text measuring in the loop.
- Overdraw: draw sky once, then layers — never a full-screen fill per object.

## Pre-ship smoke test (per module)

```
[ ] install the release build on a real device
[ ] play each difficulty for 60 s: no impossible gap, no stall, no stutter
[ ] rotate/fold, pull the notification shade, return: state intact, no teleport
[ ] pause/resume 5×: audio and loop resume cleanly
[ ] kill and relaunch: best score and sound toggle survived
[ ] logcat -b crash is empty
```
