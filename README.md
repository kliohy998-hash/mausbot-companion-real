# MausBot Android — real official snapshot build

This repository is an unmodified snapshot of the official OpenMausBot
Android companion app (`com.openmausbot.companion`), taken from the public
history of milind-soni/OpenMausBot at commit
900ec19a61ecc10b3d34a7af07c9bf6b2bb66ac0 (2026-10-06), the last commit
before "Cleanup (#2382)" removed the whole `android/` tree from that repo.

The native phone apps were then moved to a separate, non-public repository
(see milind-soni/OpenMausBot issue #6613 and docs/phone-relay-server.md in
that repo), so this public-history commit is the newest official Android
source available on GitHub.

Only packaging change made here: ':app' ships a single arm64-v8a ABI split
(see PROVENANCE.md in the delivered proof). No app/core code changes.
The release signing key of the maintainer is not in this repo; builds here
are debug-signed and install as a fresh app (they cannot update the
Play Store build).

Pairing: this phone app is a companion. It pairs with a computer running
OpenMausBot and does not run the bots by itself on the phone.
