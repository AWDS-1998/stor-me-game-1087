---
name: audit-play-listing
description: Score one game's store text against Google Play policy and emit a compliance percentage before anything is uploaded.
---

# audit-play-listing

**Input:** `content/information.txt` (title, short description, long description, feature bullets),
the module's `MainActivity.java` (for truth-checking), and `play-store-listing`,
`play-policy-compliance` for the rules.
**Output:** a scored block per module, ending in the line `( نسبة النجاح NN% )`, plus a batch line.

This runs **before** upload, never after. A listing that scores below the bar is rewritten in the
same pass and re-scored — the score is the gate, not a report card.

---

## Scoring model (deterministic — two runs on the same text must give the same number)

| Section | Weight | What it measures |
|---|---|---|
| **A — Policy** | 45 | Nothing in the text violates a published Play policy |
| **B — Metadata** | 20 | Lengths, characters and format the console will accept |
| **C — Accuracy** | 25 | Every claim is traceable to code in this module |
| **D — Quality** | 10 | It reads like a real listing and is unique in the batch |

`score = A + B + C + D`. Report each section as `earned/weight` with the reason for every deduction,
naming the exact line of `information.txt`.

### A — Policy, 45 pts (9 checks × 5) — every one is a BLOCKER

| # | Check | Fails on |
|---|---|---|
| A1 | No impersonation or implied affiliation | "by the makers of…", any studio/brand name that is not the developer |
| A2 | No third-party IP | trademarked or copyrighted names, characters, franchises, look-alike titles ("Flappy", "Candy", "Mario", "Among…") |
| A3 | No unverifiable superlatives or rankings | "best", "#1", "top rated", "most addictive", "must-have", "award-winning" |
| A4 | No emoji, emoticon, ASCII art, ALL-CAPS words or repeated punctuation | `🔥`, `!!!`, `★`, `BEST GAME`, decorative unicode in title or short description |
| A5 | No price, promotion or urgency wording | "free", "sale", "50% off", "limited time", "download now", "install today" |
| A6 | No keyword stuffing | any keyword repeated >3× in the long description, comma-separated keyword lists, unrelated game names |
| A7 | No testimonials, review quotes, or ratings | "users love it", "5 stars", quoted praise |
| A8 | No other stores, platforms or external links | "also on iOS", store URLs, social links; only a privacy-policy URL is allowed |
| A9 | Content matches the declared rating and audience | violence/gambling/horror wording in a game rated for everyone; child-appealing text without the Families obligations (see `play-content-rating`) |

**Blocker rule:** any A check that fails caps the total at **59%** no matter how clean the rest is,
and the verdict becomes `REJECTED`. Say which check, which line, and give the corrected sentence.

### B — Metadata, 20 pts

| # | Check | pts |
|---|---|---|
| B1 | Title ≤ 30 characters, no keyword after the name, no emoji | 5 |
| B2 | Short description ≤ 80 characters, one sentence, verb-first | 5 |
| B3 | Long description ≤ 4000 characters, plain text or Play's allowed simple tags | 4 |
| B4 | Release notes (if present) ≤ 500 characters per language | 2 |
| B5 | No email, phone number or personal data in title/short description | 2 |
| B6 | Language of the text matches the locale it is filed under; spelling correct | 2 |

### C — Accuracy, 25 pts — the most common real rejection

Every sentence must be traceable to the module's code. Deduct 5 per unsupported claim:

- C1 Core loop matches `update()` and the game's own genre (5)
- C2 Difficulty description matches the three difficulty branches actually in section 5 (5)
- C3 "Works offline / no network / no permissions" claims match the manifest — these games have no
  `INTERNET` permission, so the claim is true and **should** be stated (5)
- C4 "No ads / no in-app purchases" matches the absence of any ads or billing SDK (5)
- C5 Saved-data claims match the `SharedPreferences` keys (best score per difficulty, sound toggle)
  — never claim cloud save, accounts, leaderboards, achievements or multiplayer (5)

Inventing a feature is both an accuracy failure **and** an A-level deceptive-claim risk: if the
invented feature is a monetisation or social feature, fail A1 as well.

### D — Quality, 10 pts

| # | Check | pts |
|---|---|---|
| D1 | The loop is clear inside the first 80 characters of the long description (the fold) | 3 |
| D2 | 5–7 feature bullets, each a fact, none duplicated | 3 |
| D3 | The text is **not** a template clone of another module in this batch or a sibling batch — compare against `../*/.agents/artifacts/*.listing.md`; two games may share a structure, never sentences | 4 |

---

## Output shape

Per module:

```
<MODULE> — Play listing audit
A policy      45/45
B metadata    18/20   (B2 -2: short description is 86 chars, line 6)
C accuracy    20/25   (C5 -5: "compete with friends" — no leaderboard exists, line 21)
D quality     10/10
( نسبة النجاح 93% )   verdict: FIX BEFORE UPLOAD   blockers: 0
fixes:
  line 6  → "Slice falling fruit and keep the combo alive." (61 chars)
  line 21 → delete the sentence; best score is local only
```

Per batch, after the last module:

```
batch <BATCH_N> — <n> modules   average ( نسبة النجاح 96% )   ready: 18/20   blocked: 0
```

### Verdict thresholds

| Score | Verdict | Action |
|---|---|---|
| any A failure | `REJECTED` | rewrite now, re-score, do not upload |
| < 80% | `REWRITE` | rewrite the failing sections, re-score |
| 80–94% | `FIX BEFORE UPLOAD` | apply the listed fixes, re-score |
| ≥ 95% | `READY` | may be uploaded |

Write the scored block to `.agents/artifacts/<MODULE>.listing.md` so the release audit and the next
batch can both read it. Apply the fixes to `content/information.txt` in the same pass, then re-score
and record the final number — the artifact must end on the score the shipped text actually earns.
