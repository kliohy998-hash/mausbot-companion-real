# Provenance

- Upstream: https://github.com/milind-soni/OpenMausBot
- Snapshot commit: 900ec19a61ecc10b3d34a7af07c9bf6b2bb66ac0
  "Main green: a failed or denied tool call ends the turn, and is never
  continued by itself (#2378)", Milind Soni, 2026-10-06T14:24:56Z
- Next commit 0d6708c56a190a7cb8e0394aa0206fb5dcfa5de9 "Cleanup (#2382)"
  removed all android/ files (296+ files, status removed).
- applicationId / namespace: com.openmausbot.companion (matches Google Play
  package of MausBot by Omkar Satpute / SUPAMAUS SOFTWARE PRIVATE LIMITED;
  the Play listing names github.com/milind-soni/OpenMausBot as its open
  source home, Apache-2.0).
- Android authors in this history include Omkar Satpute (the Play
  developer) and Milind Soni (repo owner).
- Version in this source: versionName 1.0.0 / versionCode 10000 (derived).
  Google Play's current published build is newer (3.0.3 / 30005, updated
  2026-12-17) and comes from the now-private phone repository, so this
  snapshot is the real official source lineage, not the identical bytes
  of the current Play binary.
- Local change in this build repo only: ABI split restricted to arm64-v8a
  in android/app/build.gradle.kts, plus this README/PROVENANCE and the
  GitHub Actions workflow. Apache-2.0 LICENSE and NOTICE preserved.

## Virtual computer modification (1.1.1)

- Starting point: the delivered MausBot real 1.0.0 build compiled from the
  official public snapshot above (package com.openmausbot.companion). The
  earlier delivered APK/source/proof are preserved separately and unchanged.
- This modification removes the visible connect-a-computer pairing gate from
  the welcome, unpaired home and Settings entry points. The first screen now
  opens an Instabox/E2B virtual-computer area on the phone instead.
- Correction in 1.1.2: the remaining visible real-computer entries and state
  were removed completely. The home/welcome routes never select the pairing
  route (its router inputs are forced off in RootScreen), the PAIRING and
  REVOKED routes render the virtual-computer home instead of a pairing form
  or a "Pair again" recovery screen, Settings no longer shows a bound
  computer name/address, a connection status row, other-computers,
  troubleshooting/reconnect or unpair/remove entries, and the
  openmausbot://pair trampoline no longer delivers an invite to Session --
  it only relaunches the main screen sanitized and finishes. No visible
  screen exposes a physical-computer connect/pair-again entry or status.
  The :core pairing engine and the PairingScreen code remain compiled in
  the app but are not reachable from these screens; string resources from
  the original app likewise remain in res/values even where no screen
  shows them. Do not read their presence in the APK as a visible entry.
- Virtual computer support is a fresh small client written from the
  providers' published API documentation (not copied from another project's
  code), using HttpURLConnection and org.json only:
  - Instabox: POST /v1/machines (template agent-browser, Idempotency-Key),
    GET /v1/operations/{id} polling, GET /v1/machines status fallback,
    POST /v1/machines/{id}/exec, DELETE /v1/machines/{id}.
  - E2B: POST /v2/sandboxes (templateID, timeout 600), POST
    /v2/sandboxes/{id}/connect, GET /v2/sandboxes/{id}, DELETE with the
    deprecated-path fallback, and command execution through the envd
    Connect-framed POST /process.Process/Start stream.
- Provider API keys and sandbox/machine ids are stored only on the phone in
  the encrypted companion_device_token preferences (the same file already
  excluded from backup/device transfer). No key is embedded in the APK, no
  provider password is collected by the app (the official-site button only
  opens the provider's own site), and no live provider account was exercised
  while building this modification.
- Creating or running a virtual computer may consume credits in the adult
  account that owns the provider key; no free or unlimited usage is promised.
- The bot's own AI key is separate from the Instabox/E2B key. The app has a
  distinct bot provider/model/key area (OpenAI, DeepSeek, OpenRouter or a
  custom OpenAI-compatible base URL), saved only on the phone in the same
  encrypted preferences by an adult. Its test action makes one real
  chat-completions request to that provider; with no bot key saved it does
  not invent an answer.
- Version in this source after the modification: versionName 1.1.2
  (derived versionCode 10102), after the 1.1.1 build above. Apache-2.0
  LICENSE and NOTICE preserved.
