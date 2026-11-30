## TODO

- [ ] keep some background apps running (like spotify etc)
- [ ] bug sound when tv turned off
- [ ] auto-updater

## 2026-11-30 batch

- [x] organise the folder (scripts into folders) + update AGENTS.md
- [x] launcher settings screen: idle time, standby, sounds on/off, Wi-Fi on/off, hour format, idle-screen options, system info
- [x] home redesign: minimal + premium, animated particle background
- [x] idle screen: smooth animated background, no sharp detail, reads the new settings
- [ ] startup animation instead of the plain "fullteck" screen (generator + frames done; MP4 encode needs ffmpeg approval, then install as /data/local/bootvideo.mp4)
- [x] 4 CI checks (build, PowerShell, shell/init scripts, repo hygiene)
- [ ] make the GitHub repo public: BLOCKED - 7 Google OAuth refresh tokens in yt-inspect/proxy/dump*/ (in history since ca4811d); revoke + purge history first
- [ ] push the CI commit: needs `gh auth refresh -h github.com -s workflow`
