---
name: play-release-management
description: Ship a build to Google Play correctly — bundle, signing, versioning, target API, tracks, testing rules, vitals.
---

# play-release-management

Everything between "it builds" and "it is live", in the order the console asks for it.

> Requirement levels and thresholds change every year. The numbers here were current when this file
> shipped; the authority is **Play Console → Release → App bundle explorer / Policy status** and the
> "Target API level" notice on the release page. If they disagree with this file, they win.

---

## 1. Artifact

- Play accepts **Android App Bundle (.aab)** for new apps — `./gradlew bundleRelease`.
  APKs are for your own device testing (`assembleRelease`), not for upload.
- Base module must stay under the console's size limit (currently 150 MB compressed download for
  the base; these games are a fraction of that).
- No native libraries here, so the **16 KB page-size** requirement for newer Android versions is
  satisfied automatically. If a native lib is ever added, it must be built 16 KB-aligned.

## 2. Signing

- **Play App Signing** holds the app signing key; you upload with an **upload key**.
- The upload key in this pipeline is the `.jks` selected in the Java tab (for example
  `keys/key15.jks`) — the same key must sign every update of the same package forever.
- `key.properties` lives beside the module and must never be committed. Verify:
  `grep -n "key.properties\|\.jks" .gitignore`
- Losing the upload key is recoverable (Play can reset it); losing an app signing key on a legacy
  app is not. Back up `keys/` off the machine.
- Verify a build before upload:
  `apksigner verify --print-certs app-release.apk` → expect your alias, SHA-256 stable across builds.

## 3. Versioning

| Field | Rule |
|---|---|
| `versionCode` | integer, **strictly increasing** per upload, never reused even after a rollback |
| `versionName` | human string; may repeat across tracks, shown in the listing |
| `applicationId` | immutable after first publish — a typo means a new app forever |

Per-batch convention: keep `versionCode` monotonic across the whole catalogue you manage, so a
re-upload of any module never collides with a previous one.

## 4. SDK levels

- `compileSdk` = the highest API you compile against; keep it at or above `targetSdk`.
- `targetSdk` must meet Play's current requirement for new apps and updates — the console shows the
  exact level and deadline on the release page. This pipeline targets **SDK 36**, which is at or
  above the requirement in force at shipping time.
- `minSdk 21` keeps reach wide; every API you call above 21 needs a `Build.VERSION.SDK_INT` guard.
- Targeting SDK 35+ means **edge-to-edge is enforced**: the system bars draw over your canvas. The
  HUD must respect insets — see `android-java-essentials`.

## 5. Tracks and testing

| Track | Use |
|---|---|
| Internal testing | up to 100 testers, instant; where every batch goes first |
| Closed testing | required for the personal-account testing rule (below) |
| Open testing | public beta, real vitals data |
| Production | staged rollout: 5% → 20% → 50% → 100%, watching vitals at each step |

**Personal developer accounts** created after Play's policy change must run a **closed test with a
minimum number of opted-in testers for a continuous period** (at the time of writing: 12 testers,
14 days) before applying for production access. Organisation accounts are exempt. Check
**Play Console → Publishing overview** for your account's exact state before planning a launch
wave — this single rule is what most first-time catalogue launches trip on.

## 6. Pre-launch report and vitals

- The **pre-launch report** runs your build on real devices and returns crashes, ANRs, accessibility
  and security findings. Read it for every first upload of a module; a crash there is a blocker.
- **Android vitals bad-behaviour thresholds** (user-perceived): crash rate **1.09%**, ANR rate
  **0.47%**. Exceeding them costs visibility. For a single-activity canvas game, both should be
  effectively zero — anything above that means a real bug, usually a first-frame or resume bug.
- Watch the report's screenshots: a black frame in the crawler usually means the canvas drew before
  `onSizeChanged`, which the `w <= 0f` guard exists to prevent.

## 7. Release notes

- ≤500 characters per language, plain and factual. "Bug fixes and improvements" is acceptable but
  weak; name what changed.
- Never advertise a promotion, another app, or a platform in release notes.

## 8. Upload checklist (per module)

```
[ ] bundleRelease built from a clean tree, signed with the catalogue upload key
[ ] versionCode > the last uploaded one for this applicationId
[ ] targetSdk meets the console's current requirement
[ ] apksigner verify shows the expected certificate
[ ] store listing scored ≥95% by audit-play-listing
[ ] data safety, content rating, target audience, ads declaration all filed and mutually consistent
[ ] screenshots captured from THIS build
[ ] internal track first; production only after the pre-launch report is clean
```
