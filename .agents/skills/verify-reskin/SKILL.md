---
name: verify-reskin
description: Gate one reskinned game against RULES.md. Blocks the batch row until it passes.
---

# verify-reskin

**Input:** the edited module + `<MODULE>.art.md` + `RULES.md` + `theme_registry.md`.
**Output:** a pass/fail block (≤10 lines) and, on pass, one appended registry row.

## Checks — all blocking

**C1 palette contract**
- `<Name>Style.java`: exactly 15 `public static final int NAME = 0xFF......;` lines, original
  names, original order, all opaque.
- Typefaces intact; no `Typeface.DEFAULT_BOLD`.

**C2 no literals, no emoji**
- `MainActivity.java`: zero `0x` colour literals, zero `Color.rgb(`, zero `Color.parseColor`,
  zero emoji inside any drawn string.

**C3 gameplay frozen**
- `diff` sections 5 and 6 of the edited file against `.agents/artifacts/<MODULE>.fences.txt`
  (the scout's pre-edit snapshot), ignoring whitespace. Any numeric, comparison or formula change
  = FAIL, and say which line. Missing `fences.txt` = FAIL (`R7`) — the scout must re-run; never
  pass a module whose balance cannot be proven.
- `Sfx` class and every `sfx.play(` call site unchanged.

**C4 structure**
- Nine section banners, in order.
- Every **always-present** helper of `RULES.md → R4` exists with an unchanged signature, and every
  optional helper the module started with is still there with its original signature.
- `update()` still opens with the `w <= 0f` guard; chips still use `hitExact`.

**C5 depth ≥5/8 with the mandatory four**
- Walk `RULES.md → R3` and mark each delta present/absent with the evidence (helper name + what
  changed). Fewer than five present = FAIL.
- Deltas 1 (background), 2 (silhouette) and 6 (panels/buttons) must be among them, plus the delta
  the module's `modifier` targets. A missing mandatory delta = FAIL even at 7/8.

**C6 distinctness (batch and cross-batch)**
- The pair `artKey/modifier` appears in no *Used* table — not this workspace's, and not any
  sibling batch's (`../*/.agents/theme_registry.md`). Name the sibling batches you checked.
- Background motif family and button corner language differ from the previous module in the batch.
- If a sibling batch reskinned the **same game template**, name the three non-colour differences
  against that one specifically. "Different colours" is not an answer.
- The spec's three non-colour differences are actually visible in the edited code.

**C7 build**
- `./gradlew assembleDebug` passes. Paste only the failing compiler line if it does not.

## Output

```
<MODULE> — <artKey>/<modifier>
C1 palette ✓ | C2 literals ✓ | C3 gameplay ✓ (vs fences.txt) | C4 structure ✓
C5 depth 6/8 (bg*, silhouette*, face, hud, panels*, particles)   * mandatory
C6 distinct ✓ (checked 3 sibling batches) | C7 build ✓
verdict: PASS
```

On PASS append to `theme_registry.md` → *Used*:

```
| <n> | <BATCH_N> | <MODULE> | <template id> | <artKey>/<modifier> | <diff 1>; <diff 2>; <diff 3> | <YYYY-MM-DD> |
```

On FAIL print only the failing checks with the exact file + line, mark the module `✗`, and let the
batch continue. Never "fix and pass" in the same breath — the engineer re-runs `apply-reskin`.
