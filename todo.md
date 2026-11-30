## TODO

- [ ] keep some background apps running (like spotify etc) - Spotify + Stremio unrestricted 2026-11-30; verify after a reboot
- [ ] bug sound when tv turned off
- [ ] auto-updater

## 2026-11-30 batch

- [x] organise the folder (scripts into folders) + update AGENTS.md
- [x] launcher settings screen: idle time, standby, sounds on/off, Wi-Fi on/off, hour format, idle-screen options, system info
- [x] home redesign: minimal + premium, animated particle background
- [x] idle screen: smooth animated background, no sharp detail, reads the new settings
- [ ] startup animation instead of the plain "fullteck" screen (generator + frames done; MP4 encode needs ffmpeg approval, then install as /data/local/bootvideo.mp4)
- [x] 4 CI checks (build, PowerShell, shell/init scripts, repo hygiene)
- [x] secrets: .env ignored, CI check 5 scans full history (no secrets found; the "7 tokens" were JS code)
- [x] make the GitHub repo public (account e-mail scrubbed from history first)
- [x] push the CI commits (all 5 checks green on GitHub)

## Next

- [x] vendor design skills (impeccable, taste-skill) into .claude/skills; impeccable teach -> PRODUCT.md
- [ ] startup animation: encode with ffmpeg (needs winget install Gyan.FFmpeg or approval), install /data/local/bootvideo.mp4, prove with a reboot
- [ ] shutdown animation: check what the firmware supports (shutdownanimation / vendor hook)
- [ ] home redesign with impeccable (new-work: DESIGN.md first), all TV features in one row, resume / what's on
- [ ] language choice in Réglages (which languages: undecided)
- [ ] sound bug at power-off: TV must be on to read /data/local/tmp/sleep.log
- [ ] auto-updater: clarify what it means

