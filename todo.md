## TODO

- [x] keep some background apps running (Spotify + Stremio unrestricted, survives reboot)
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
- [x] startup animation: plays at power-on (bootvideo_on.rc + /data/local/bootvideo.mp4); wake-from-standby copy installed, confirm by eye
- [ ] shutdown animation: power key = standby (screen off at once, no hook); only real shutdown/reboot could show shutdownanimation.zip - decide
- [x] home redesign with impeccable: TV standard at PS5/Steam craft, recents, now playing, live HDMI, features row
- [x] impeccable finish: review (in-thread) + DESIGN.md + .impeccable/design.json
- [x] language choice in Réglages: Français / English (Arabic needs RTL - later)
- [ ] sound bug at power-off: no app audio at standby in the log; need a description of the sound
- [ ] auto-updater: clarify what it means

- [x] network button on the home: drawer with cable state, Wi-Fi switch, networks, connect, password, forget
- [ ] network drawer: try joining another network with a password and the Wi-Fi switch by hand (not done remotely: it would drop adb)
- [x] particles + light matched to the second reference (ParticleStats.java, mean |dL| 7.9 -> 3.3)
- [x] Manrope font; Réglages and the network drawer on the home's glass
