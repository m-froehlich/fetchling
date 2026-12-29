# Fetchling — plan: findings of the F-Droid test (1.0.1)

**Status: DONE (2026-12-29) — all three points are implemented, the user confirmed the confirmation on the phone, and 1.0.1 is released
on GitHub.**

Origin: the test report by fearmikey in the merge request at F-Droid
(https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64700, 2026-12-28). Nothing had to be fixed for the inclusion; the three
points below were marked as small and optional. All three have been confirmed in the code.

## 1. The history shows "-1 B"

- **Cause:** if the server names no size, `BridgeRequest.totalSize` stays -1, `BridgeService.remember()` stores it, and
  `MainActivity.describe()` formats it.
- **Change:** for `STATUS_OK`, store the size of the file as received (`BridgeRequest.received`, which includes the part from an
  earlier attempt). For entries that already contain -1, `describe()` leaves the size out.
- **Tests:** a download without `Content-Length`, also one that resumes; an old entry with -1.

## 2. The question does not show what else is in the address

- **Problem:** for `…/file.zip?secret=…` only host and file name are visible. This concerns the promise that the user sees what
  happens before allowing it.
- **Change in the confirmation:**
  - A line "The address contains additional information" if there is a query string.
  - "Show the whole address", always there, which unfolds the address in place. Data can be hidden in the path as well, so a hint about
    parameters alone would not be enough.
  - The address is shown as it is sent, in fixed-width font, unshortened and scrollable, and cleaned of invisible characters. The
    buttons must stay reachable with an address of 2048 characters.
- **Not changed:** strict mode stays off by default; the history still stores no address.
- **Contract:** `contract/SPEC.md`, section 4, gets a recommendation (SHOULD): point out a query string and let the user see the whole
  address. No new obligation, so version 1 stays valid.
- **Texts:** two to three new ones in all 32 languages.
- **Tests:** with and without a query string, unfolding, a very long address.

## 3. An outdated entry under "Always allowed"

- **Problem:** if an app is reinstalled with another certificate, it is asked again, as it should be, but the old entry stays.
- **Change:** when a client calls and an entry with its package name but another certificate exists, delete the entry. It could never
  apply again to this app.
- **Limit:** entries of apps that were only uninstalled remain until the user revokes them, because Android does not reliably let
  Fetchling see whether an app is still there.
- **Tests:** the entry disappears with another certificate and stays with the same one.

## Release

- Commits on `main` do not affect F-Droid, as the build of 1.0.0 is bound to its commit. Only a new **tag** starts something there.
- **The tag `v1.0.1` was set on 2026-12-29, before 1.0.0 was listed** (user decision). The running build cycle at F-Droid already had its
  metadata with 1.0.0 by then, so the tag could not disturb it.
- Version 1.0.1 (`versionCode` 4), changelogs `4.txt`, a short look at the confirmation on the user's phone, then
  `doc/recipes/release.md`.
