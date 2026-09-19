---
name: play-content-rating
description: Answer the IARC rating questionnaire and the target-audience section correctly for a cartoon arcade game — including the Families trap.
---

# play-content-rating

Two separate sections in **App content**, and they interact:

1. **Content rating** — the IARC questionnaire. A wrong answer voids the rating and can pull the app.
2. **Target audience and content** — which age bands you are marketing to. Selecting any band under
   13 puts the app under the **Families** policy in full.

> Confirm the current questionnaire wording in **Play Console → App content**. The mapping below is
> for the games this pipeline produces: cartoon, no blood, no text chat, no purchases, no ads.

---

## IARC answers for a generated game

| Question area | Answer | Note |
|---|---|---|
| Violence | **None** — or "cartoon/fantasy, no injury" if the game has hazards | a spike that ends a run is not violence; a character being hurt on screen is |
| Blood / gore / horror | None | the palette has a `DANGER_COLOR`; that does not mean blood |
| Sexuality, nudity | None | — |
| Language | None | no text beyond the HUD and panels |
| Controlled substances | None | — |
| Gambling & simulated gambling | **None** | if you ever add a prize wheel, a slot reel or a loot box, this becomes Yes and the rating changes |
| User interaction / chat / UGC | **None** | no network, no sharing, no comments |
| Location sharing | None | — |
| Personal info sharing | None | — |
| In-app purchases | **No** | must match the store listing and the binary |
| Ads | **No** | must match the ads declaration and the data safety form |

Answer from the **code**, not from memory: open `MainActivity.java` and check what actually happens
on failure, on reward, and on every drawn string, then answer.

## Target audience — the trap

Cartoon art with round eyes and bright colours is *child-appealing by design*. Two honest routes:

**Route A — 13+ only (simplest).** Select 13+ bands. Then:
- The listing, icon and screenshots must not be aimed at young children.
- No Families policy obligations.

**Route B — includes under-13.** Then the whole Families policy applies:
- Every SDK in the app must be Play-certified for families (these games have no SDKs — fine).
- No collection of personal information from children, no ads ID, no interest-based ads.
- A privacy policy is **required**.
- The content rating must be appropriate for the youngest band selected.
- "Designed for Families" is optional and adds further requirements.
- Neither the app nor the listing may push children to rate, share or buy.

A no-SDK, no-ads, no-network game satisfies Route B easily — but only if you also keep the listing
free of purchase or social hooks. Choose one route per catalogue and keep it consistent; mixing
audiences across near-identical games looks careless in review.

## Consistency the reviewer will check

```
rating questionnaire     target audience        data safety        store listing
──────────────────────────────────────────────────────────────────────────────────
ads: No                ↔ ads: none            ↔ no ads ID        ↔ "no ads"
IAP: No                ↔ —                    ↔ —                ↔ "no in-app purchases"
interaction: None      ↔ —                    ↔ no data          ↔ no "play with friends"
violence: None/cartoon ↔ age band suits it    ↔ —                ↔ no violent wording
```

Any disagreement between these four is a violation in itself. `audit-play-listing` check A9 exists
to catch the listing side of it before upload.

## When the rating must be redone

Re-run the questionnaire when you add: ads, purchases, any social or online feature, any chance-based
reward, or content that raises the violence level. A stale rating on a changed app is treated as a
false declaration, not as an oversight.
