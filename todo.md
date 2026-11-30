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
- [ ] make the GitHub repo public: waiting on a decision about images/ (device data), third-party APKs, and the account email in 3 evidence files
- [x] push the CI commits (all 5 checks green on GitHub)
