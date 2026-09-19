---
name: play-data-safety
description: Fill the Data safety form for an offline game correctly — and know exactly when "no data collected" stops being true.
---

# play-data-safety

Every app must complete the **Data safety** form before release. For a game from this pipeline the
honest answer is "no data collected, no data shared" — and that answer is only defensible if you
can prove the binary has no way to send anything.

> Confirm the form's current sections in **Play Console → App content → Data safety**. The
> categories below are the ones in force when this file shipped.

---

## The answers for a generated game

| Question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No** | no network code, no SDK, nothing leaves the device |
| Is all of the user data encrypted in transit? | n/a | nothing is transmitted |
| Do you provide a way for users to request data deletion? | n/a | no account, no server-side data |
| Is your app's data collection verified against a security review? | n/a | — |
| Does your app contain ads? | **No** | no ads SDK; must match the ads declaration and the rating |

**Stored on device ≠ collected.** Best score, difficulty and the sound toggle live in
`SharedPreferences` and never leave the phone, so they are not "collected" for the form. Say so in
the listing ("best score is saved on your device"), not in the data safety answers.

## Privacy policy

- A privacy policy URL is required in **App content → Privacy policy** for apps that target
  children, and Play expects one for essentially every listing today. Provide one even when nothing
  is collected — it costs nothing and removes a whole class of review friction.
- The policy must be reachable, public, non-geo-blocked, and must name the app or the whole
  catalogue explicitly.
- Text for a no-collection game, in plain language: what the app does, that it collects nothing,
  that scores are stored only on the device, that there are no ads and no third-party SDKs, that
  there is no account, and a contact email.
- Keep one policy URL per developer account and list every app it covers, or one per app. Do not
  point at a page that talks about a different app.

## Account deletion

If a future version adds sign-in, Play requires an in-app path **and** a web URL to request account
and data deletion. A game with no accounts declares nothing here — and must not claim to have
profiles in its store text.

## Proving the answer before you submit

```bash
# no network permission anywhere
grep -rn "android.permission.INTERNET" app/src/main/AndroidManifest.xml || echo "no INTERNET ✓"

# no SDK that phones home
grep -rniE "firebase|crashlytics|analytics|admob|gms\.ads|applovin|unity\.ads|appsflyer|adjust" \
  app/build.gradle app/src/main/java/ || echo "no telemetry SDK ✓"

# what the binary actually declares
aapt2 dump badging app-release.apk | grep -E "uses-permission|feature"
```

Paste those three results into the release audit. "No data collected" without this evidence is a
guess, and a wrong guess here is a policy violation rather than a mistake.

## What changes the answer

Adding any of these flips the form and must be declared in the same release:

| Addition | Newly collected |
|---|---|
| Ads SDK | Device or other IDs, app activity, sometimes approximate location |
| Crash reporting | Crash logs, diagnostics, device ID |
| Analytics | App interactions, device ID |
| Cloud save / accounts | User IDs, personal info, plus deletion obligations |
| Leaderboards (Play Games Services) | Player ID and app activity |
