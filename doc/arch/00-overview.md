# Architecture overview

Fetchling downloads files for apps without internet permission. The interface is defined in `contract/SPEC.md`; read it first, as
most of the code implements one of its rules.

| Module     | Contents                                                                                                  | License    |
|------------|-----------------------------------------------------------------------------------------------------------|------------|
| `contract` | The spec and the AIDL files, compiled into a library for the other two                                    | Apache-2.0 |
| `app`      | Fetchling                                                                                                 | GPL-3.0    |
| `demo`     | A client; `BridgeClient` and `PartialFile` are the template for other apps                                | Apache-2.0 |
| `diagnostics` | The diagnostic log and its window, used by both apps                                                 | Apache-2.0 |
| `design`   | Colours, icons and styles of both apps; resources only                                                    | Apache-2.0 |

## Fetchling (`app`)

- **`net`** knows no Android classes and is tested against a real https server on the JVM.
  - `RequestRules` checks addresses, `AddressRules` checks IP addresses. `AddressShape` tells usual addresses from unusually long ones.
  - `GuardedSocketFactory` applies the latter at the moment of connecting. No name lookup lies in between, so a changing DNS answer
    cannot get around it.
  - `Downloader` does one download: redirects, ranges, status. OkHttp follows no redirect by itself, so that every hop is checked.
- **`bridge`** is the Android side.
  - `BridgeService` is the entry point for clients, `Client` identifies them, `Settings` holds the permanent permissions,
    `History` the last 50 requests of each app.
  - `Policy` decides whether the user is asked. A permanent permission does not cover new hosts, more than a few downloads a day and
    unusual requests, as every request can carry data out. The reasons are in the plan `limits-for-smuggling.md`.
  - `BridgeRequest` is one request with its states WAITING, RUNNING and ENDED. All ways to its end lead through `finish()`, so that
    a client is told exactly once.
  - `Requests` holds the active requests in memory. Nothing survives the process.
  - `PipeOutput` writes to the client without blocking for good if it does not read.
- **`ui`**: `ConfirmActivity` asks the user, `MainActivity` shows downloads, permissions and history, `OptionsActivity`
  the rest. Framework widgets only, with colours and shapes from `design`.

The only library in the APK besides Kotlin's is OkHttp. `HttpURLConnection` would have saved it, but offers no way to check the
address a connection really goes to.

## Diagnostic log

`DiagnosticLog` writes to a file, not to memory, so that the lines survive when Android ends the process. The head of the log states
why that happened the last times. Off by default in Fetchling, always on in the demo.

## Pitfalls

- **Indonesian lives in `values-in`**, the old code that Android expects for resources, but is `id` in `locales_config.xml`.
- **New texts need all 32 languages.** Lint fails on a missing one. Names are never put into the middle of a sentence, as many
  languages would have to inflect them.
- **Android freezes the client, not the bridge.** See `contract/SPEC.md`, section 7. `KeepAliveService` in the demo prevents it.
- **One connection pool per download.** With a shared pool that keeps no idle connections, OkHttp closed connections too early, and
  about 8 % of small downloads failed. The test `deliversManySmallFiles` guards against that.
- **`mipmap-anydpi-v26` keeps its suffix**, although lint finds it unnecessary: the resource compiler of the present plugin version
  does not find the icon otherwise.
- **Robolectric has no real pipe.** The tests replace `BridgeRequest.pipeOutput`; the real one can only be tested on a device.
