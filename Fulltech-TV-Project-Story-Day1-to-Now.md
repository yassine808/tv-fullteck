# Fulltech TV project — the whole story, day 1 to now

*Reconstructed from the OpenCode conversation history (its SQLite database) plus today's Claude Code session. Covers 2026-11-27 → 2026-11-29.*

---

## Day 1 — Thursday 2026-11-27

### A. Side quest: Windows login reset + an IP-rotation button
- You first asked about getting past a Windows sign-in password (own machine, education). I explained the standard SYSTEM-prompt reset at the login screen (the utilman/sethc swap from recovery), then how to reset a forgotten local password and reach an admin account.
- You pivoted to **IP rotation** — making the router hand out a new public IP, and a button in the OpenCode CLI to trigger it.
- I tested every password-free lever on your router (a ZTE F6600P GPON ONT at 192.168.1.1):
  - UPnP `ForceTermination` / `RequestConnection` → **501, not implemented** (connection type is `IP_Routed`).
  - Web UI reboot → needs a login; `getpage.gch` reboot endpoint → 404 (not that firmware).
  - **Verdict:** no software on the LAN can force this router to re-dial. Only an authenticated admin session or a power cycle does it.
  - What *does* work password-free: UPnP `GetExternalIPAddress` reads your WAN IP instantly and locally.
- I rebuilt the plugin button around what's real: it reads the WAN IP via UPnP (falls back to ipify), tries ForceTermination, and otherwise **watches** for the natural re-dial (your line changes IP every few minutes). For instant rotation it supports an optional smart plug on the router's power.

### B. The main event: getting into the locked TV
- You have a **Fulltech TV** that was locked — settings and the app store blocked, shop/demo launcher.
- I scanned your network from your PC (no nmap, so PowerShell). First pass of `192.168.1.0/24` found the ZTE gateway, a TP-Link box, a Dahua camera, and phones — **but no TV**.
- After you confirmed the TV was on the **TP-Link extender**, a rescan found it: **`192.168.1.22`**, announcing as a UPnP MediaRenderer, kernel `Linux/6.6.47 shaolinfist` → a Hisilicon Android board (`TV-E6W`).
- ADB (5555) was closed and can't be turned on over the network. But the box turned out to be a **`userdebug` Android 15 build**, so once ADB was reachable, `adb root` gave a full root shell.
- From there I:
  - Opened the Settings app directly — **no PIN** (the lock was only at the launcher's entry point). That was the bypass.
  - Found and opened the **factory menu** (`MENU 1 1 4 7`, gated by `sys.factorymenu`).
  - Read the hardware: board `TPSK759S.PC822` (CVTE), SoC Hi3751V570, firmware `allupgrade_hisi570_an15_8G_1P5G_ref60.bin`, Android 15, 8 GB eMMC / 1.5 GB RAM, serial `J25110522-0A00144`, Morocco/French market. The lock came from the shop launcher `com.stark.store`.
  - Made **ADB persist across reboots** (`persist.adb.tcp.port=5555` + `persist.sys.usb.config=adb` written to the binary persistent store) and **verified it by rebooting** — ADB came back by itself.
- Set up a **live mirror + controller**: scrcpy window plus a custom always-on-top WinForms side panel firing ADB key events (D-pad, Back/Home/Menu, volume, power, a Settings shortcut). Fixed a 125% DPI scaling bug that pushed the panel off-screen.
- Started a **full system backup** into `D:\Projects\tv-fullteck\`.

### C. Completing the backup (same evening, resumed session)
- Built a proper backup toolchain: `backup.ps1` (phased, resumable, hash-verified raw dumper), `restore.ps1`, `verify.ps1`, a README with the full partition map, plus `images\`, `meta\`, `logs\`.
- **Key bug caught:** `adb exec-out` was merging `dd`'s statistics into the image (78 extra bytes → silently corrupt). Fix: `dd status=none`, then every image is SHA-256 checked **against the device's own hash** so a bad transfer fails loudly.
- Result: **18 partitions dumped, every one SHA-256 verified.** You had a true replica of the TV to roll back to.
- Then optimization/cleanup work began: killing RAM/CPU hogs, debloating packages (removed TCL browser, dev options, ad/bloat packages), auditing the boot process to strip the Fulltech background and speed up boot while keeping vital services (ADB, network) alive — always with a rollback plan. Diagnosed why YouTube was crashing on launch and why the store/YouTube kept popping up on their own.
- **Important discovery:** the vendor launcher is also a **YouTube recommendation client** — being persistent, it stayed alive and deep-linked into YouTube ~80 s after boot. Disabling just its `HomeActivity` stopped that without breaking package installs.

---

## Day 2 — Friday 2026-11-28

### D. Building the PC toolchain
- Installed **Python 3.14** and **Rust 1.100** machine-wide, on PATH.
- Installed a full **Android reverse-engineering kit**: JDK 21, apktool, jadx, baksmali/smali, dex2jar, uber-apk-signer, adb/fastboot, aapt2/apksigner/zipalign (build-tools 35), plus frida, objection, apkid, androguard — all verified end-to-end on a real APK (decompile → rebuild → re-sign → verify).
- **Snag documented:** Windows **Smart App Control** (enforce mode) intermittently blocks unsigned native Python extensions, so androguard is a coin flip until a reboot clears the kernel policy.

### E. Launcher + YouTube ad-blocking
- Made **Projectivy Launcher** the real home UI instead of the vendor one — pointing at it directly without the vendor home flashing first and without crashing anything. (This is where the black-screen-boot risk lives: the vendor HomeActivity must stay enabled as the real HOME, or the TV boots to a black screen.)
- Started the **ad-free YouTube** work. Explored it as a wrapper/adblock approach (like Brave), then went to a **patched APK + SmartTube**, and worked through the **certificate-trust problem** — YouTube TV (Cobalt) only trusts the roots bundled inside its own base.apk, so a CA-patched copy of base.apk has to be bind-mounted over the stock one. A mitmproxy-style on-device proxy strips the ads.

---

## Day 3 — Saturday 2026-11-29 (today)

### F. Claude models native in OpenCode
- Wired Claude in as OpenCode's **default provider** (global `opencode.jsonc` → `claude-agent/claude-sonnet-5`), billed through your Claude Pro login.
- Tested each model: **Sonnet 5, Opus 4.8, Haiku 5.5 all work.** Sonnet 5.5 and Opus 5.5 get blocked by Anthropic's session `[cyber]` classifier (because your global `AGENTS.md` is a security-heavy spec); Fable 5.2 needs credits Pro doesn't include.
- Found why `/models` looked empty: your TUI was a `--standalone` server that loaded its provider list at boot, before Claude was connected — so it needed a `/reload`, `/connect`, or relaunch to pick Claude up.

### G. The outage fix + the rebuilt on-TV ad blocker (this Claude Code session)
- **Problem:** the TV had network but apps couldn't connect. **Cause:** leftover iptables rules from the earlier ad-proxy experiments redirected *every* app's HTTPS to a proxy that wasn't running (and blocked QUIC). I removed them and everything connected again.
- **Rebuilt the YouTube ad blocker to run entirely on the TV** (no PC needed), redirecting **only YouTube's uid** via policy routing + route realms (this kernel has no `xt_owner`/BPF), and **fail-open**: the redirect only exists while the proxy is healthy and the patched APK is mounted — otherwise YouTube just runs stock instead of losing network.
- **Fixed two real proxy bugs:** large responses were truncated (~224 KiB) because the socket closed mid-send; and ad-stripping could corrupt the JSON. Added a "if it doesn't parse, send the original" safety net.
- **Verified:** clean cold start with no masthead ad, pre-rolls dropped and video playing, other apps untouched, kill-the-proxy test recovers in ~1.5 s, `stop` restores the stock APK.
- **Control:** `D:\Projects\tv-fullteck\yt-adblock.ps1  status | start | stop | deploy | install-boot`.
- **Open item:** it won't auto-start after a reboot until the service is copied into `/system` — writing there was blocked by the permission check, so run `.\yt-adblock.ps1 install-boot` yourself (or `start` it after each reboot).

---

## Where things stand now

| Area | State |
|---|---|
| TV access | ADB + root, persistent across reboot, settings & factory menu unlocked |
| Backup | Full 18-partition replica, SHA-256 verified; restore/verify scripts ready |
| Launcher | Projectivy is the home UI; vendor HomeActivity kept enabled (don't disable it) |
| YouTube ads | Blocked on-device, YouTube-only, fail-open; `yt-adblock.ps1` controls it |
| PC toolchain | Python, Rust, full Android RE kit installed and verified |
| OpenCode | Claude is the default provider; Sonnet 5 / Opus 4.8 / Haiku 5.5 usable |
| Reboot persistence of ad blocker | **Pending** — run `yt-adblock.ps1 install-boot` |

**Known landmine:** never disable the vendor launcher's HOME/COMMON_HOME role, and never do an all-apps 443 redirect again — both can make the TV look dead.
