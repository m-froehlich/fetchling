# Fetchling — plan: download bridge as an open one-way standard

**Status: DONE (2026-12-31) — M0, M1 and M2 are done. 1.0.0 was released on 2026-12-28, which freezes version 1 of the contract, and is
listed at https://f-droid.org/packages/de.froehlichmedia.fetchling/ since 2026-12-31 at the latest. The request there was
https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64700. Later work has plans of its own: `tester-findings-1-0-1.md` and
`limits-for-smuggling.md`.**

Origin: grew out of the AdaptKey plan `one-way-download-bridge.md` (user discussions on 2026-12-22 and 2026-12-27, topic D-679
there). Everything about the bridge and the interface is in this repository; the AdaptKey repository only keeps the
integration. AdaptKey is the first client, but not a special case.

---

## 1. Starting point

- An app without the `INTERNET` permission provably cannot send anything home. If it does need a file once, only a detour is
  left: download in the browser, then import through the file picker. With large files (AdaptKey's model has ~378 MB) and on
  weak devices this is painful.
- Fetchling provides incoming downloads ONLY: strictly speaking not a road "into" the internet, but one "out of the internet".
- Android has no "incoming only" permission; `INTERNET` is all-or-nothing. Should that ever change, the contract is the seam at
  which clients switch over.

## 2. What is built

- **Contract spec:** neutral, in English; usable by any app and implementable by any app.
- **Fetchling:** the reference implementation, package ID `de.froehlichmedia.fetchling` (user decision 2026-12-27). One
  activity, one service, tiny enough to be audited by a single person.
- **Demo app** in the same repository (user decision 2026-12-27): without a client the bridge does nothing visible. The demo
  makes it testable for F-Droid reviewers and is the template for clients of other developers.
- **Conformance description** for other implementations.

Why open: a proprietary bridge would only ever be audited on its own, and it would be the natural target for a supply chain attack.
Realistically, small utility apps get little voluntary audit attention; it is most likely to come from third-party apps that
depend on a correct bridge themselves.

## 3. Threat model

- **From the client's point of view, every bridge is a HOSTILE actor.** The spec never requires clients to trust the bridge, but
  to check the contents themselves (checksum in the client). The contract contains no path to the client's data.
- **From the bridge's point of view, every client may try to abuse it:** an app without network access could use the bridge to
  gain it, smuggle data out in the URL or probe the home network. The confirmation (§6), the network rules (§7) and the strict
  mode (§8) stand against that.
- **What the bridge learns:** which app downloaded which URL and when; as much as browser and server learn today.

## 4. The contract

`contract/SPEC.md` is binding, together with the AIDL files in `contract/aidl/`; only the decisions and their reasons are listed
here.

- **Transport: AIDL service (user decision 2026-12-27)** instead of a ContentProvider: start offset, total size, error codes and
  cancelling can be expressed more cleanly. The contents are streamed through a `ParcelFileDescriptor`.
- **Request:** URL and start offset, nothing else.
- **Resuming (user decision 2026-12-27):** so that an interruption at 370 of 378 MB does not start from scratch. The partial file
  stays with the client; the bridge stores nothing on disk.
- **The end of the stream is not a success:** an interruption looks the same on the stream. Only
  `onFinished( STATUS_OK, bytesSent )` confirms the complete file.
- **Caller identity:** through Binder, never from the request. A client cannot disguise itself.
- **Redirects:** at most 5, https throughout, each one checked again; no second confirmation.

## 5. Discovery

- Action string `de.froehlichmedia.downloadbridge.action.FETCH` (user decision 2026-12-27). It does not carry the name Fetchling,
  because bridges of other developers declare it as well.
- **No broadcast:** prone to spoofing and timing problems, and the answer would have to be verified through the PackageManager
  anyway.

## 6. Confirmation and permission (user decision 2026-12-27)

- Every request is confirmed in the bridge itself, never in the requesting app: "AdaptKey wants to download foo.zip from
  host.example. Allow?" Answers: "Decline", "Allow once", "Always allow this app".
- The bridge lists the permanently allowed apps; each permission can be revoked there. It is bound to the package name AND the
  signature of the requesting app.
- **How it gets onto the screen:** the bridge sends the client a `PendingIntent`, which the client opens from its visible activity.
  The bridge itself must not open a window from the background. Clients that target Android 14 or later have to allow the launch
  explicitly, otherwise it is blocked without an error message
  (https://developer.android.com/guide/components/activities/background-starts).
- Rejected: a time window of 5 minutes. 378 MB in 5 minutes require a constant rate of about 10 Mbit/s; the hard stop would hit
  exactly the case the bridge exists for.

## 7. Runtime and network rules

- **Inactive by default:** no `BOOT_COMPLETED` receiver, no WorkManager, no alarms, no sync adapter.
- **During a download:** foreground service with a notification, progress and cancelling; it ends afterwards. If the client has a
  permanent permission, no window of the bridge is visible, and Android may refuse to start the foreground service
  (https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). The download then goes on without it
  as long as the client is bound. On Android 17 the
  foreground service was allowed. What does stop is the client: Android freezes it soon after the user has left it (§11).
- **Home network blocked:** loopback, link-local and private address ranges (IPv4 and IPv6), checked against the resolved IP and
  again for every redirect.
- No content cache, no telemetry.

## 8. Strict mode: only URLs without GET parameters (user idea 2026-12-22)

- **What it closes:** the most convenient way of smuggling, data in the query string (`?data=...`).
- **What it does NOT close:** path segments and subdomains carry data just as well (`/log/word1/word2`, `data.host.example`). The
  form of a URL never proves that it contains no data.
- Optional in the settings, OFF by default (user decision 2026-12-27), because hosts with signed URLs (presigned S3, Azure SAS)
  would fail otherwise.

## 9. Milestones

- **M0 — contract draft:** `contract/SPEC.md` and the AIDL files. Version 1 is only frozen with the first release (M2), so that
  findings from M1 can still go in.
- **M1 — Fetchling and the demo app:** everything from §4 to §8, with tests; verification on a DEVICE with a large file, including
  interruption and resuming.
- **M2 — release:** reproducible build, inclusion in F-Droid.

None of this waits for AdaptKey. Conversely, the integration in AdaptKey waits for M2.

## 10. Licenses (user decision 2026-12-27)

- Fetchling: GPL-3.0-or-later, like AdaptKey (`LICENSE`).
- Contract spec, AIDL files (`contract/LICENSE`), demo app and diagnostic log: Apache-2.0, so that apps under other licenses can adopt them too.

## 11. Verification on a device

**Results (Pixel 9a, Android 17, version 0.1.0, 2026-12-27):**

- Passed: the preset file with the right checksum; 397 MB in 34 s, identical to the original; declining, also with the home key and by
  swiping the app away; the permanent permission without a further question; cancelling and resuming at 199 of 3447 MB; progress in
  Fetchling and in its notification, also while the demo is in the background. Android allowed the foreground service even with a permanent permission, when no window of Fetchling is visible.
- Failed: the download stopped 70 s after the demo had been left, twice, and went on when it was opened again. Android had frozen the
  demo, which no longer read. After more than two minutes the server gave up. Fetchling itself kept running. In addition the device
  slept with the screen off.
- Hence 0.1.1: a foreground service in the demo, a wake lock in Fetchling, and both logs name freezing and sleeping.

**Results with 0.1.1 (same device, 2026-12-28):**

- Passed: 3447 MB in 5 minutes with the demo in the background nearly all the time, without a gap, and with the right checksum;
  cancelling in the notification; flight mode (network error at once); resuming after both, again with the right checksum over the
  whole file; `https://192.168.178.1/` refused.
- The demo was frozen after the download while it calculated the checksum. Hence its foreground service now lasts until the end of
  the check (demo 0.1.2).

**Not tried on the device:** revoking a permission (2) and cancelling in Fetchling (4), both covered by unit tests, and killing the
demo during a download (7).

The unit tests run on the JVM with a simulated Android. They cover the rules, the HTTP side, the course of a request and the
windows, but not the points below, for which two real processes are needed. They are tested with release builds; the diagnostic logs
of both apps show what happened:

1. The demo app downloads its preset file: the question appears on top of the demo, "Allow once" delivers the file, the checksum is
   right. A second download asks again.
2. "Always allow this app": the next download starts without a question. After revoking it in Fetchling, it asks again.
3. Decline, back key, home key and switching the screen off while the question is open all end as declined.
4. A large file (hundreds of MB): progress in the demo and in the notification, cancelling in the demo, in the notification and in
   Fetchling, resuming each time.
5. The same with a permanent permission: does the notification appear, and does the download go on when the user switches to another app
   for a few minutes and when the screen is off?
6. Flight mode during a download ends as a network error after at most a minute, and resuming works.
7. The demo is killed during a download: Fetchling stops as well.
8. An address in the home network, such as `https://192.168.178.1/`, is refused.

## 12. Appearance and version (user decisions 2026-12-28)

- The first release is **1.0.0**: a version below 1 looks unfinished, and the contract is frozen with it.
- The appearance is meant to inspire trust: solid and technical, neither home-made nor showy. One accent colour, no effects, names of
  files and hosts in a fixed-width font.
- The confirmation shows the way of the file, from the host to the app, as a line in one direction.
- A **history** of the last 50 requests lets everyone check what went through the bridge. On by default, on the device only, can be
  cleared and switched off.
- No UI library: the app stays small and easy to review.

**On the device (1.0.0):** confirmation, main window, history and per-app language checked with the store screenshots, in English and
German. Not reported separately: dark mode, revoking a permission, cancelling in Fetchling.
