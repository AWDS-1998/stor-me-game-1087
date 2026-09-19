---
name: play-store-listing
description: Write Google Play store text and graphic assets that pass review — exact limits, banned wording, and the asset specs.
---

# play-store-listing

The rules the console enforces and the ones reviewers enforce. `audit-play-listing` scores against
this file; `2-content-assets.md` writes against it.

> Numeric limits and asset specs change. These are the values in force when this file shipped.
> Before a release wave, confirm them in **Play Console → Store presence → Main store listing** and
> in the Policy Center; if the console disagrees with this file, the console wins.

---

## Text fields and their limits

| Field | Limit | Notes |
|---|---|---|
| App name (title) | **30 chars** | the name only; no keywords, no emoji, no ALL CAPS word, no price |
| Short description | **80 chars** | one sentence, verb-first, the core loop; shown above the fold |
| Full description | **4000 chars** | plain text; Play accepts a small set of simple tags, never rely on them |
| Release notes | **500 chars** per language | what changed, in plain language |
| Developer name | 50 chars | real, consistent across your catalogue |

## Banned in metadata (title, short, full, screenshots, icon)

1. **Emoji, emoticons, ASCII art, decorative unicode** (`🔥 ★ ➤`), repeated punctuation (`!!!`).
2. **ALL-CAPS words**, unless the word is genuinely an acronym.
3. **Price or promotion**: "free", "sale", "off", "limited time", "discount", "giveaway".
4. **Calls to action**: "download now", "install today", "click here", "play now" as a headline.
5. **Rankings and superlatives you cannot prove**: "#1", "best", "top", "most popular",
   "award-winning", "as seen on".
6. **Testimonials or review quotes**, star ratings, user counts you cannot evidence.
7. **Third-party marks**: other games, studios, franchises, characters, devices, platforms —
   including "like <famous game>" and misspelled look-alikes.
8. **Keyword stuffing**: comma lists, a keyword repeated more than three times, unrelated tags.
9. **Other stores or platforms**: "also on the App Store", any store link. A privacy-policy URL is
   the only link that belongs in the listing.
10. **Anything untrue about the app** — the single most common rejection for small games is a
    described feature that does not exist.

## What a strong listing for these games looks like

**Title** — the game's own name. 2–3 words, readable, unique in your catalogue.

**Short description** — verb first, names the loop, no adjectives stacked:
> `Stack falling slabs and keep the tower straight as long as you can.` (67 chars)

**Full description** — four short paragraphs, then bullets:
1. The loop in one or two sentences (this is what the fold shows).
2. What makes a run tense: the failure condition and how speed/space tightens.
3. The three difficulties and what each one actually changes (take it from section 5 of the code).
4. What is saved locally, and the honest platform facts: works offline, no account, no ads,
   no in-app purchases, no permissions, no data collected.

**Feature bullets** — 5–7 lines, each a fact that exists in the code:
> `- Three difficulties that change speed and spacing, not just score`
> `- Best score saved per difficulty, on the device`
> `- One-hand play, no tutorial needed`
> `- Cartoon art drawn on the fly — no downloads`
> `- Works offline, no account, no ads`

## Graphic assets

| Asset | Spec | Rules that get listings rejected |
|---|---|---|
| App icon | 512×512 PNG, 32-bit, ≤1 MB | no text promising features, no store badges, no "new/sale" flashes, no emoji, must match the in-app icon |
| Feature graphic | 1024×500 JPG/PNG, no alpha | no screenshots of other apps, no device frames implying a platform, keep text away from the edges |
| Phone screenshots | 2–8 required, 16:9 or 9:16, min side ≥320 px, max ≥3840 px, ratio ≤ 2:1 | must be real captures of *this* game; no fake UI, no ratings overlay, no "install" arrows |
| Tablet screenshots | recommended when the app targets tablets | reuse the same moments, not stretched phone shots |
| Preview video (optional) | YouTube link, public, no ads on it | must show real gameplay in the first seconds |

**Screenshot plan for these games (6 shots):** menu with the art direction visible · a mid-action
frame · a reward/combo frame · the pause panel · the game-over panel with a real score · the
difficulty chips. HUD must stay legible at thumbnail size.

## Localisation

- Each locale's text must actually be in that language — machine-mixed text is a metadata violation.
- Keep the same facts across locales; do not add a feature in one language only.
- The title may differ per locale but must stay within 30 characters in each.

## Before you save the listing

- Read the short description aloud: if it does not name what the player does, rewrite it.
- Grep the text for every word in the banned list above.
- Diff the claims against the code one by one.
- Run `audit-play-listing` and record `( نسبة النجاح NN% )`.
