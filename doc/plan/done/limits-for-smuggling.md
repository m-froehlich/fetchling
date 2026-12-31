# Fetchling — plan: limits against smuggling data out in requests

**Status: DONE (2026-12-31) — implemented as version 1.0.3 (1.0.2 only existed for the first test). The user tried it on the phone and
confirmed it, including the choice of the app in the history. Not reported from the phone: the display of parameters, which is covered by
unit tests. The release of 1.0.3 is still to come and follows `doc/recipes/release.md`.**

Origin: the F-Droid tester's remark on `…/file.zip?secret=…` (see `tester-findings-1-0-1.md`) and the feasibility study that followed.

## 1. Problem

- Every request carries data chosen by the client: up to 2048 characters of address (about 1.5 KB), the offset, the choice of the
  file and the time. An app without network access can use this to send out data.
- An app that is always allowed can do so without limit and unseen. Today only three simultaneous requests per app are the limit.
- The history holds 50 entries for all apps together, so 50 harmless requests of one app push out everything older.

## 2. Decision (user, 2026-12-31): limits instead of a detector

- **Rejected: recognising data by its content.** On 921 real addresses, entropy and long hex or Base64 parts raise false alarms far too
  often, as hashes are normal in addresses. A narrower detector (readable text after decoding, e-mail addresses and the like) had
  2 false alarms, but found none of the encrypted or disguised samples. As the source is open, an app would simply avoid it.
- **Instead: limits that hold even if the app knows them.** They make the amount small and bring the user back into the loop.
- **If a limit is exceeded, Fetchling asks again; it never refuses.** A false alarm then costs one tap.

## 3. Rules

A permanent permission does not apply to a request, and the question appears, in any of these cases:

1. **New host:** the user has not yet allowed this host (with its port) for this app. Always active. Without it, an app could move its
   data into the subdomain, which rule 3 does not limit.
2. **Daily limit:** the app has already had n downloads today without a question. Default 5 (user
   decision 2026-12-31): someone who sets up AdaptKey rarely needs more than three languages and the model. An app that needs more
   asks once per further 5 downloads, and the user can raise the limit.
3. **Unusual address,** if one of these limits is exceeded:

   | Part, measured as it is sent (percent-encoded) | Limit |
   |---|---|
   | Whole path | 160 characters |
   | File name (last part of the path) | 100 characters |
   | Directory names | 32 characters each, a single one up to 64 |
   | All parameters together, with names, values and separators | 32 characters |

4. **Implausible offset:** above 100 GB. It belongs to the same setting as rule 3. The bridge cannot know the size of the file
   beforehand, so this only cuts off the upper bits.

Details:

- **Only the address from the client is checked, not the targets of redirects.** Those come from the server, and the usual ones
  (GitHub releases, Hugging Face) are long and signed.
- **Depth of the path is not limited:** Hugging Face goes down to 9 directories, and the whole length limits more effectively.
- **No list of usual parameter names:** an app would just call its parameter `version`.
- **Resuming:** a direct repetition of the app's last address does not count towards the daily limit, as a large download may take
  several attempts. At most 10 repetitions are free, then they count as well; otherwise the offset would be an unlimited channel. The
  last address is kept in memory only.
- **Strict mode** stays as it is: it refuses every query string and is off by default.

### Where the values come from

Share of the 921 real addresses (GitHub, Hugging Face, PyPI, F-Droid, npm, Debian, Wikimedia, Vosk, archive.org, podcasts) that pass
without a question, looking at the path only:

| Directory names | Path ≤ 160 | Path ≤ 140 | Path ≤ 128 |
|---|---|---|---|
| All up to 64 | 97.4 % | 96.3 % | 94.1 % |
| **Up to 32, one up to 64** | **96.5 %** | 95.4 % | 94.1 % |
| Up to 24, one up to 64 | 95.9 % | 94.8 % | 93.5 % |

- If the file name counted as one of the parts, only 83 % would pass, and hardly anything from PyPI.
- The limit for parameters costs about 5 more percentage points, mostly tracking parameters of podcasts and Wikimedia Commons (measured
  with all directories up to 64). Signed addresses (S3, Azure) always lead to a question.
- The addresses of AdaptKey, which contain a commit hash of 40 characters, pass.

## 4. What it achieves and what it does not

- About 150 bytes per request instead of 1.5 KB, and less than 1 KB a day without a question instead of an unlimited amount.
- **It prevents nothing altogether:** a password or a short message still fits into one inconspicuous address, and the choice of the file
  and the time of the request cannot be limited at all.
- The app must therefore not promise protection against smuggling and must not show anything like "address checked".

## 5. The question

- One line says why an app with a permanent permission is asked about again: new host, many downloads today, or unusual address. If
  several apply, all are shown.
- For an unusual address the whole address is unfolded from the start, also at the first question for an app.
- **Parameters are always shown,** decoded and one per line, at every question (user's idea after the test on 2026-12-31). There is no
  check whether they look suspicious: few addresses have any, and leaving out some would suggest that those are harmless.
- **"Always allow this app"** adds the host and starts a new quota for the day. It does not switch off rule 3 for later requests.
- **"Allow once"** allows this request only; host and counter stay as they are.
- **"Decline"** declines this request only; the permanent permission stays and can be revoked in the main window as before.
- **Existing permissions** stay, but have no host yet. So the next download asks once.

## 6. Settings

- "Ask again after n downloads a day": off, 5 (default), 10, 20, 50.
- "Ask again for unusual addresses": on by default.
- The individual lengths are constants in the code; hardly anyone could set them sensibly.

## 7. What is stored

- Per permanent permission: the allowed hosts, the date and the number of downloads on that day. **No addresses.**
- Everything is deleted with the permission. A changed certificate deletes it as well (`Settings.forgetOutdated()`).
- The allowed hosts are shown with the app under "Always allowed".

## 8. History

- 50 entries **per app** instead of 50 altogether.
- A choice above the list, "All apps" or one of them, visible as soon as there is an entry. At first this was a tap on an entry, which
  the user did not find in the test.
- For that, an entry also stores the package name. Old entries without one are assigned by the name of the app.

## 9. Contract

- The AIDL files, status values and version 1 stay unchanged.
- `contract/SPEC.md`, section 4, gets two additions: the bridge MAY ask again despite a permanent permission, for example for a new host,
  many requests or an unusual address; a client MUST therefore expect `onConfirmationRequired()` for every request. This is not a new
  situation for clients, as the user can revoke a permission at any time.
- Section 3 gets a recommendation for clients: short addresses, no parameters.
- **Consequence:** a client without a visible window cannot open the question. The request then waits until the client cancels or
  unbinds, and further requests of this client are answered with `STATUS_BUSY` meanwhile. This is already the case without a permanent
  permission.

## 10. Texts

- New: three reasons in the question, two settings with a summary each, and the filter of the history. In all 32 languages.
- Changed: the summary of the history setting ("the last 50 requests" becomes "per app").
- **"Fetchling uploads nothing" is too strong,** as an address can carry data. Proposal: "Fetchling sends nothing but the address the app
  asks for." This concerns `main_promises_text`; "no uploads" in the store text and in `README.md` is correct for files, but gets a
  sentence on the limits of the protection.

## 11. Steps

1. Shape of the address and offset: a class of its own in `net`, without Android classes, with tests at each limit and with real sample
   addresses, including AdaptKey's.
2. Hosts and daily counter in `Settings`, the decision in `BridgeService.accept()`. Tests: new host, limit, change of day, repetition,
   more than 10 repetitions, shared UID, existing permission without a host, revoking.
3. The question with its reasons, the settings and the hosts under "Always allowed".
4. History per app with the filter. Tests: one app does not push out another; old entries.
5. `contract/SPEC.md`, `doc/arch/00-overview.md`, texts in all languages, store text and README.
6. Version 1.0.3 (`versionCode` 6) with changelogs, release build, then a test on the user's phone. Release by `doc/recipes/release.md`
   only when the user starts it.

## 12. Test on the device

1. With the present permission of AdaptKey: the next language pack asks once because of the host, the following ones do not.
2. The model comes from another host and asks once.
3. With the default limit, 5 downloads from an allowed host run without a question; the 6th asks again and gives the reason.
4. In the demo, an address with a long parameter asks despite the permanent permission and shows the whole address.
5. Interrupting and resuming a large download does not lead to a question.
6. The history can be filtered by app and back.
