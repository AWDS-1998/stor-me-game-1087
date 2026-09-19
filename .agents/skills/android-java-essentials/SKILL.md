---
name: android-java-essentials
description: The Java and Android rules that keep a single-activity, no-dependency app correct — lifecycle, memory, insets, persistence, release build.
---

# android-java-essentials

Pure Java, one `Activity`, one custom `View`, no AndroidX, no third-party library, `minSdk 21`.
Everything below is a defect class that has actually shipped in projects shaped like this one.

---

## Lifecycle — where crashes and battery drain come from

| Callback | Must happen |
|---|---|
| `onResume` | register the `Choreographer` callback, reset `lastFrameNanos`, resume audio |
| `onPause` | **unregister the frame callback**, pause the session, stop every sound, persist state |
| `onDestroy` | release `SoundPool`, null out listeners, cancel anything posted to a `Handler` |
| `onWindowFocusChanged(false)` | treat as a pause: the notification shade counts |

- Never keep a frame loop running while paused: it drains battery and Play's pre-launch report
  flags the wakefulness.
- `lastFrameNanos` must be reset on resume; otherwise the first `dt` after resume is huge and the
  world teleports (a classic "died while in the background" bug).
- Persist on `onPause`, not on `onStop` or `onDestroy` — the process can be killed after `onPause`.

## The first frame

`Choreographer` can fire before `onSizeChanged`, so width is 0:

```java
private void update(float dt) {
    if (w <= 0f) {
        // the first Choreographer frame can fire before onSizeChanged()
        return;
    }
```

Every division by `w`, `h` or `u` sits behind this guard. The same guard belongs in `draw` paths
that compute geometry from `u`.

## Memory and per-frame allocation

The frame loop runs 60×/second. Anything allocated there becomes GC pressure and visible stutter.

- Allocate `Paint`, `Rect`, `RectF`, `Path`, `Matrix` **once** as fields (`fill`, `ink`, `text`,
  `tmpRect`, `tmpPath`) and reuse them.
- No `new` in `update` or `draw`: no `String` concatenation, no boxing (`Integer`, `Float`), no
  lambdas that capture, no `ArrayList` growth inside the loop — pre-size pools of particles.
- Build HUD strings only when the value changes, not every frame. Cache the formatted score.
- Use primitive arrays or `SparseArray`; never `HashMap<Integer, …>` in a loop.
- Restore paint state: if you set `fill.setStyle(STROKE)`, set it back to `FILL` before returning —
  leaving it is why a whole screen sometimes renders as outlines.

## Insets and screen shapes (matters from targetSdk 35)

- Edge-to-edge is enforced: the status and navigation bars draw over your canvas.
- Read the window insets once in `onApplyWindowInsets` / `onSizeChanged` and keep the HUD, score
  pill, pause button and difficulty chips inside the safe area. Gameplay may extend under the bars;
  touch targets and text may not.
- Handle cutouts and tall aspect ratios (21:9) and short ones (4:3, tablets, foldables) by laying
  out from `u = w / 100f` plus the inset, never from hard-coded pixels.
- Minimum touch target ≈ 48 dp. Express it in `u` and verify the difficulty chips and the pause
  button meet it on a small phone.

## Input

- Handle `ACTION_DOWN`, `ACTION_MOVE`, `ACTION_UP` and **`ACTION_CANCEL`** — a cancel arrives when
  the shade is pulled; ignoring it leaves the hero stuck in the "held" state.
- Use exact hit tests for adjacent controls (`hitExact`); a forgiving radius makes stacked chips
  fight each other.
- Do not consume events you did not handle; return `true` only for the ones you own.
- Back navigation: handle back to open the pause panel, and back again to leave. On Android 13+,
  if you opt into predictive back you must implement the callback properly; otherwise leave it off.

## Persistence

- `SharedPreferences` with a per-package `PREFS_NAME`; `apply()` (async) not `commit()`.
- Keys are part of the contract: renaming one wipes the player's best score on update.
- Store per difficulty (`best_0`, `best_1`, `best_2`) and the sound toggle. Never store anything
  that would turn into "collected data" on the Data safety form.
- Validate what you read: a corrupt or absent value must fall back to a default, not crash.

## Audio

- `SoundPool` for short cartoon voices, loaded once; release it in `onDestroy`.
- Respect the in-game sound toggle **and** stop everything on pause.
- Rate-limit repeated voices (a minimum gap per voice) — machine-gun repeats are the number one
  complaint about small games.
- Never hold audio focus while paused.

## Release build

```gradle
buildTypes {
    release {
        minifyEnabled = true
        shrinkResources = true
        signingConfig = signingConfigs.release
    }
}
```

- Strip debug logging from release paths; no `Log.d` in the frame loop even in debug.
- `key.properties` and `*.jks` stay out of git.
- No `INTERNET` permission, no unused permission, no unused `<queries>`.
- Confirm the shipped binary: `aapt2 dump badging app-release.apk | grep -E "package|uses-permission"`.

## Compatibility

- Every API above `minSdk 21` needs a `Build.VERSION.SDK_INT` guard, or it crashes on old devices
  that never appear in your test lab.
- No AndroidX, no Kotlin stdlib, no Java 8 stream APIs that need desugaring unless desugaring is on.
- Avoid reflection and dynamic class loading entirely — it is also a Play malware signal.

## Quick self-review before declaring a module done

```
[ ] update() opens with the w <= 0f guard
[ ] onPause unregisters the frame callback, stops sound, saves prefs
[ ] lastFrameNanos reset on resume
[ ] zero allocation inside update/draw; paint state restored
[ ] HUD inside the insets; touch targets ≥ 48 dp equivalent
[ ] ACTION_CANCEL handled
[ ] prefs keys unchanged; defaults safe
[ ] release build minified, signed, no permissions, no logs
```
