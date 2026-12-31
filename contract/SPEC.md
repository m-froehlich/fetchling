# Download Bridge Contract

**Version 1.** It is frozen with the release of Fetchling 1.0.0. Section 8 says how it may grow.

A *download bridge* is an Android app that downloads files on behalf of apps without internet permission (*clients*). This
document defines the interface between the two. Any app may use it, and any app may implement it. Fetchling is the reference
implementation.

The key words MUST, MUST NOT, SHOULD and MAY are used as described in RFC 2119.

## 1. Trust

- A client MUST NOT trust the bridge. It MUST check the received file itself before using it, for example against a SHA-256
  checksum built into the client.
- A bridge MUST NOT trust the client. A client may try to gain network access, to smuggle data out in an address or to
  explore the user's home network.
- The bridge learns which client requests which address, and nothing else about the client's data.

## 2. Discovery and binding

- A bridge declares an exported service with this intent filter. The service MUST NOT require a permission, because the
  user confirms each client instead (section 4).

```xml
<service
    android:name=".BridgeService"
    android:exported="true">
    <intent-filter>
        <action android:name="de.froehlichmedia.downloadbridge.action.FETCH" />
    </intent-filter>
</service>
```

- A client declares the action in its manifest, otherwise it does not see the bridge from Android 11 on:

```xml
<queries>
    <intent>
        <action android:name="de.froehlichmedia.downloadbridge.action.FETCH" />
    </intent>
</queries>
```

- The client finds bridges with `PackageManager.queryIntentServices()` and binds to one of them with an explicit component
  and `Context.BIND_AUTO_CREATE`. If there are several, it SHOULD let the user choose.
- The service returns an `IDownloadBridge`. The files in `aidl/` are part of this contract, including package names and
  transaction numbers.
- The client SHOULD bind while one of its activities is visible. It MUST stay bound until `onFinished()`.

## 3. Request

`fetch( url, offset, callback )` carries everything the bridge learns. There are no further parameters, headers or
credentials.

- `url` MUST be an absolute `https` address with a host, without user info and without fragment, and at most 2048
  characters long.
- `offset` MUST be 0 or positive. See section 6.
- The bridge MUST answer a request that breaks these rules with `STATUS_INVALID_REQUEST`.
- A bridge MAY offer a strict mode that refuses addresses with a query string (`STATUS_BLOCKED`). It MUST be off by
  default, because some hosts need signed addresses. Clients SHOULD use addresses without a query string.
- Clients SHOULD use short addresses, because a bridge may ask again for long ones (section 4).

## 4. Confirmation

- The bridge MUST NOT cause any network traffic for a request, including DNS lookups, before the user has allowed it.
- The bridge determines the client with `Binder.getCallingUid()` inside `fetch()`, never from the request. If several
  packages share the UID, the confirmation MUST name all of them.
- The confirmation is shown by the bridge, never by the client. It MUST show the name of the client, the host of the address
  and the file name taken from the address. Host names with non-ASCII characters MUST be shown in their ASCII form
  (Punycode), a port other than 443 MUST be shown as well.
- The confirmation SHOULD point out a query string and let the user see the whole address as it will be sent, because a client can
  hide data in any part of it.
- The user can decline, allow the request once, or allow all future downloads of this client. The bridge MUST list the
  permanent permissions and let the user revoke each of them. A permanent permission MUST be bound to the package name and
  the signing certificate of the client.
- The bridge MAY ask again despite a permanent permission, for example for a host the user has not allowed yet, after many requests or
  for an unusual address, because a client can send out data with every request. A client MUST therefore expect
  `onConfirmationRequired()` for each request.
- The bridge SHOULD ignore touches on the confirmation while another window covers it.

If a confirmation is needed, it is opened as follows, because Android does not let the bridge open a window from the
background:

1. The bridge calls `onConfirmationRequired()` with an immutable, one-time `PendingIntent` for its own activity.
2. The client opens it from its visible activity, for example with `startIntentSender()`. A client that targets Android 14
   or later MUST pass `ActivityOptions` with `setPendingIntentBackgroundActivityStartMode()`, using
   `MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE` or, where that does not exist,
   `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`.
3. The bridge goes on by itself after the user's answer. The result of the activity has no meaning.

Android reports no error if it blocks the window. The client SHOULD therefore let the user cancel while it is waiting. If the
user leaves the confirmation without an answer, the bridge MUST treat this as declined.

## 5. Download

- The bridge MUST use `GET` over `https` with regular certificate validation. It MUST NOT send cookies, credentials or
  anything that identifies the client or the user. The `User-Agent` MUST NOT name the client.
- The bridge MUST send `Accept-Encoding: identity` and MUST pass the received bytes on unchanged. Otherwise offsets and
  sizes do not match.
- It MUST follow at most 5 redirects. Each target MUST meet the rules of section 3 and of this section; in strict mode, also
  those of strict mode; otherwise the request ends with `STATUS_BLOCKED`, or with `STATUS_SERVER_ERROR` after too many redirects.
  The user is not asked again for a redirect.
- It MUST NOT connect to loopback, link-local, private, shared (`100.64.0.0/10`), unique local, multicast or unspecified
  addresses, in IPv4 or IPv6, including IPv4 addresses embedded in IPv6. It MUST check the address it really connects to, not
  the result of a separate lookup, and MUST do so for every redirect. Such a request ends with `STATUS_BLOCKED`.
- The bridge MUST NOT store the contents of the file. It MAY keep a history for the user, on the device only, which the user can
  clear and switch off. Whole addresses do not belong in it, only host and file name.

## 6. Response

- After the server has accepted the request, the bridge calls `onStarted()` with the read end of a pipe and writes the file
  to it. If the server refuses, there is no `onStarted()`.
- `onFinished()` is always the last call and comes exactly once, whether or not there was a stream. The callbacks come from another
  process and may arrive before `fetch()` has returned.
- The end of the stream alone does not mean that the file is complete, as a broken connection looks the same. The file is
  complete only with `STATUS_OK`. `onFinished()` may arrive before the client has read everything, so the client reads the
  stream to its end and compares the number of bytes with `bytesSent`.
- A client MUST treat an unknown status as a failure.
- A client that has given up a download MUST NOT let its late data get into the file of the next one.

**Resuming.** A client that already has the first bytes of a file passes their number as `offset`.

- The bridge requests the rest with a `Range` header. It MUST check that the server's `Content-Range` begins at the requested
  offset.
- If the server ignores the range and sends the whole file, the bridge passes 0 as `offset` in `onStarted()`. The client MUST
  then discard its partial file.
- If the server has no data at the offset (HTTP 416), the request ends with `STATUS_INVALID_OFFSET`. The client discards its
  partial file and may start again at 0.
- The client keeps the partial file; the bridge stores nothing. The checksum covers the whole file. If it does not match, the
  client MUST discard everything.

## 7. Cancelling and lifetime

- `IDownload.cancel()` ends the request with `STATUS_CANCELLED`, also while the user is being asked.
- The bridge MUST stop the download when the client closes the stream or dies (`IBinder.linkToDeath()` on the callback), and
  when no client is bound any more. A client that wants to stop calls `cancel()` before it unbinds.
- The bridge MUST offer the user a way to cancel running downloads.
- The bridge SHOULD run a foreground service with a notification during a download. Android may refuse to start it if no
  window of the bridge is visible, which happens for clients with a permanent permission. The download MUST then go on
  without it, as long as the client is bound. Clients MUST expect an interruption at any time and SHOULD resume.
- The bridge SHOULD keep the device awake while data flows, but not while the client does not read.
- Android freezes a client soon after the user has left it (about 70 seconds were measured on Android 17). It does not read the
  stream then, the download stops, and after some minutes the server gives up. The foreground service of the bridge does not prevent
  that. A client with large files SHOULD therefore run a foreground service of its own during the download, unless Android keeps it
  running anyway, as it does with the current keyboard.
- The bridge MUST NOT run in the background without a request.
- The bridge MAY limit the number of simultaneous requests (`STATUS_BUSY`). It MUST accept at least one per client.

## 8. Versions

- `getVersion()` returns the version the bridge implements. A client MUST NOT call methods of a later version.
- Later versions only add methods and status values. Existing ones keep their number and meaning. An incompatible contract
  gets a new action.
