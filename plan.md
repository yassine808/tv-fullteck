# Plan — bug-fix sweep (2026-11-30)

Goal: find and fix real defects in the Fulltech TV working tree with five parallel
agents on disjoint file sets, then consolidate, verify and commit.

Constraints (from `AGENTS.md`):

- The TV is **not** touched. No `adb` writes, no device commands at all.
- `images\` is the sealed restore point. No edit, move, delete or hash change.
- Every fix is minimal and reversible in `git diff`. No drive-by rewrites.
- Agents do **not** run git. The parent session reviews the diff and commits by name.

## Work split

| # | Agent | Files (only these) | Verification |
|---|---|---|---|
| A | Backup pipeline | `backup.ps1`, `restore.ps1`, `verify.ps1`, `watch.ps1`, `progress.ps1`, `bootloop.ps1` | PowerShell parser, 0 errors |
| B | Device-state scripts | `yt-adblock.ps1`, `cleanup-pass2.ps1`, `home-projectivy.ps1`, `yt-inspect\device\*.sh` | PowerShell parser; `sh -n` where available |
| C | On-device proxy | `yt-inspect\proxy\src\Mitm.java` | `javac --release 8` |
| D | TV apps | `homebridge\`, `tv-hdmi-tiles\`, `tv-sources-app\`, `launcher\` (`.java`, `build.ps1`) | `javac --release 8`; parser for `build.ps1` |
| E | Docs | `README.md`, `AGENTS.md`, `*-AUDIT.md`, `TV-YouTube-AdBlock-2026-11-29.md`, `Fulltech-TV-Project-Story-Day1-to-Now.md` | paths/serials cross-checked against the scripts |

Known defects already confirmed (agents must fix these if in scope, plus anything
else they can prove):

- `yt-adblock.ps1:28` — stale serial `192.168.1.45:5555`; every other script uses
  `192.168.1.22:5555` (AGENTS.md §2 documents the drift).
- Docs point at the old folder `D:\projects\tv-backup\` (renamed to
  `D:\Projects\tv-fullteck\`): README 131/949/950/951/1401/1402/1403, BOOT-AUDIT 157,
  TV-YouTube-AdBlock 69/89-93, project story 30/66.
- `launcher\build.ps1` builds from `%TEMP%\opencode\launcher`, not this folder
  (AGENTS.md §5 says the artifact is stale).

## Verification (parent session)

1. `git diff --stat` — only the planned files change.
2. PowerShell parse of every edited `.ps1`; `javac` for every edited `.java`.
3. No new secret, no file >100 MB, `images\` untouched (`git status`).
4. Update this plan's checkboxes, commit by group, push.

## Status

- [x] Plan written
- [ ] 5 agents launched
- [ ] Reports reviewed
- [ ] Central verification passed
- [ ] Committed and pushed
