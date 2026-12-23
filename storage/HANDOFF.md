# HANDOFF — branch `antigravity-dofaati-fix`

Written 2026-12-23 ~17:05 EET by the outgoing builder agent (agent-01MAF7Z3QJ63M0PFPJKM712KYV).
Start from the newest commit on `antigravity-dofaati-fix`; never touch `feature/mahami-final`.

## Ground rules this branch runs on
- Never run Gradle locally or in the sandbox. CI builds; the release job publishes the APK.
- One concern per commit. No dead code in a commit that ships.
- Never edit or publish `firestore.rules` from here — send exact lines to main, main publishes.
- No hardcoded tokens. The shared server token stays empty; `/batch*` and `/notify*` use `Authorization: Bearer <session|Firebase ID token>`.
- A runtime behaviour is not "verified" until it has been on a device. CI green only proves it compiles and unit tests pass.

## Build / release mechanics
- Workflow: `.github/workflows/mahami.yml`. Version code at line 27 (`MUTAALIM_VERSION_CODE`). Bump it for every APK you want published — the publish step skips silently if the tag already exists (this is why a green run once produced no APK).
- Tag: `mahami-3.8-<code>-r1`, asset `mutaalim-3.8-<code>.apk`.
- Run status without a token: `https://api.github.com/repos/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/actions/runs/<run_id>/jobs` in a signed-in browser tab. The `jobs` array carries per-step status.
- Full logs: `https://github.com/<owner>/<repo>/commit/<FULL_SHA>/checks/<job_id>/logs` in the signed-in browser returns plain text. The API logs endpoint 403s.
- Pushing to the branch cancels the in-flight run (`cancel-in-progress`). Do not push while a build you need is running.
- Release asset digest: `releases?per_page=1` gives `assets[].digest`.

## State as of this handoff
Shipped: **915** (`88fe7f0`, green, published). **916** (`62e7adc`) pushed and building at handoff time — check the release tag `mahami-3.8-916-r1` before assuming it landed.

Done and on the branch:
- P0 call accept ordering (`d163f94`), 45s ring timeout (`c864f7a`), ringback (`6db3349`), caller display-name resolution (`5b33dda`).
- Ringer: `IncomingCallService` now cancels when a call disappears from the server; `CallRinger.stop()` also stops the ringback (`88fe7f0`). `/call/incoming` does **not** pop — every poller sees the same ringing call, and the server expires it at 45s as `missed`.
- `CallViewModel.startCall` no longer returns silently: it shows why a call cannot start.
- `DofaatiViewModel.watchCloudMembers` retries the role read and never wipes the member list on a failed read.
- Batch fixes: owner-only admin card in both layouts, one batch per account, member dedupe by name+grade, members screen theme tokens.
- Image editor: `DofaatiImageEditSheet` is the live editor (crop, draw, HD switch defaulting to on, explicit wording when HD is off). The picker now decodes with `inSampleSize` fallback so large photos still open the editor (`8e6f2b7`).
- Server client groundwork: `getJson`/`postJson`/`deleteJson` with a `bearerOnly` path (`ad30631`, `72fdcaa`), and `ServerBatchClient` (batch list / detail / members).
- Push tokens: `POST /notify/token` on every token, `DELETE` on sign-out (`72fdcaa`).

Half-done / not wired:
- `ServerBatchClient` is **unreferenced** — no screen calls it yet. It compiles and does nothing.
- `ServerStorageClient.bearerOnly` is only used by `ServerBatchClient` and the push-token calls.
- No part of the Firestore → laptop-server migration is user-visible yet. Firestore is still the source of truth for batches, members, requests and chat.

## Next concrete step (the migration)
Contract: `storage/BATCH-API.md` (read section 16 for push tokens; sections 10-13 for the batch/membership/chat API). Phases the server has already shipped: 1 (batch read), 2 (membership/requests/ban + long-poll), 4 (chat).
Order agreed with main: batch read → membership and requests → chat. Chat stays on Firestore until the server agent confirms the old Firestore chat history import has run.
1. Add a `batchBackend` flag (firestore | server) next to the existing server settings.
2. Switch `DofaatiBatchesCloudRepository`'s batch read to `ServerBatchClient` behind that flag; keep Firestore as the fallback.
3. Then membership and requests, using `GET /batch/<id>/events/poll?since=` as the single long-poll per screen: one poll per screen, `since` = last id in memory only, start in `onStart`, stop in `onStop`, 403 from the poll closes the screen.
4. Every mutation carries `client_op_id` so a retry is idempotent.
5. Chat last: section 13, and note the shape differences from Firestore — `attachmentUrl` is signed and expires (re-resolve on load, never cache in the model), `deleted:true` keeps the row, ids are increasing numbers, `replyToPreview` is computed server-side, and the server returns the whole reaction map.

## Traps worth knowing
- `/batch*` returns 403 both for "not a member" and "no such batch" — the same message for both.
- The laptop server being closed means code 0 (no connection), not an error state; screens should show "not connected" rather than fail.
- Firestore's free daily read quota can be exhausted; when it is, name lookups silently fall back (e.g. «عضو في الدفعة») and role reads return null. Do not treat that as "empty".
- `DofaatiHubScreen.kt` has two tab-bar blocks in one composable (portrait + `landscapeRightPane`). Patch both.
- Reactions are per-emoji counters, not per-user toggles.
- `DofaatiBatch` (Room) has no creator field; ownership comes from the cloud doc.
