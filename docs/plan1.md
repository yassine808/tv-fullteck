# plan1.md — "Console" home screen for the Fulltech TV-E6W

Goal: replace the Projectivy look with an original, console-style home screen —
the *feel* of a PS5 home / Steam Big Picture (one big horizontal row, a hero
area that re-colours itself around the focused app, calm sounds, fluid motion)
without copying either product's branding, art or sounds.

Built as a rewrite of `launcher\` (`com.tvhome.modern`), same no-Gradle
toolchain (`launcher\build.ps1`).

---

## 1. Constraints (from AGENTS.md and the device)

| Fact | Consequence |
|---|---|
| Hi3751V570, armeabi-v7a, 1920×1080 @ 240 dpi, Android 15 | Layout in absolute px for 1920×1080. Budget the GPU: no full-screen shader layers at 60 fps. |
| HOME today = `homebridge` → forwards to Projectivy (hardcoded) | Phase A runs the new home as a normal app (`am start`). Making it HOME needs a homebridge change → **separate, approved step** with revert. |
| Never disable the vendor HOME | The vendor launcher and Projectivy stay installed and enabled as fallbacks. |
| No Gradle, Java 8 language level | Plain `android.view.View` subclasses, no AndroidX. |
| Every device change ships with its revert | Install → `adb uninstall com.tvhome.modern`. Logged in README. |

## 2. Layout (1920×1080)

```
┌───────────────────────────────────────────────────────────────────────────┐
│  ACCUEIL                                           ◔ Wi-Fi ▂▄▆█   21:30    │  top bar  y 56
│                                                         lundi 30 novembre │
│                                                                           │
│  ┌──────────────┐ ┌────────┐ ┌────────┐ ┌────────┐ ┌────────┐ ┌──────     │  app row  y 250
│  │  (focused,   │ │        │ │        │ │        │ │        │ │           │  focused 352×198
│  │  16:9 banner)│ └────────┘ └────────┘ └────────┘ └────────┘ └──────     │  idle    240×135
│  └──────────────┘                                                         │
│  YouTube                                                                  │  hero title y 500
│  Application · Appuyez sur OK pour ouvrir                                 │
│                                                                           │
│  ENTRÉES & SYSTÈME                                                        │  y 690
│  [▭ HDMI 1] [▭ HDMI 2] [▭ HDMI 3] [⇄ Partage] [≋ Réseau] [⚙ Paramètres]    │  system row y 740
│                                                                           │
│  ⓞ Ouvrir    ☰ Infos de l'appli    ◀ ▶ Naviguer                           │  hint bar y 1000
└───────────────────────────────────────────────────────────────────────────┘
```

- **App row** (PS5-style): every launchable TV app, favourites first
  (YouTube, SmartTube, Stremio, Spotify, Play Store), then A→Z. The focused
  tile grows and stays pinned at a left anchor (x 120); the row slides under it.
- **Hero**: big app name + one sub-line under the row; the whole background
  re-tints to the focused app's dominant colour.
- **System row**: HDMI 1–3 (live "Connecté / Aucun signal" from the CVTE
  middleware via the existing `TvApi`), screen share, network, settings.
- **Status** (Windows-tray style): Wi-Fi fan with 0–4 lit bars from RSSI, an
  RJ45 glyph when on Ethernet, a crossed glyph when offline; network name
  next to it when Android exposes it.

## 3. Design tokens

| Token | Value |
|---|---|
| bg base | `#06080E` → `#0B1020` |
| ink / ink-2 / ink-3 | `#F4F6FA` / `#F4F6FA` @ 64 % / @ 36 % |
| accent (focus ring) | `#FFFFFF` ring 3 px, 6 px offset, + soft glow |
| tint | per-app dominant colour, saturation capped 0.65, value 0.55 |
| radius | tiles 18 px, system cards 18 px, pills 999 |
| type | `sans-serif` (Roboto on device): hero 64 px medium, label 26 px caps tracking .18 em, body 28 px |
| spacing | 8-pt grid: gaps 24, margins 120 |
| motion | spring-ish exponential smoothing, τ ≈ 90 ms for focus, 160 ms for row scroll; tint cross-fade 1.2 s; shine sweep 650 ms |

## 4. Components

| Component | States | Notes |
|---|---|---|
| `Tile` (app) | idle · focused · row-inactive · pressed | rounded banner via `BitmapShader`; icon-on-tint fallback when the app has no banner; shine sweep on focus; press pulse 0.95 → 1 |
| `Tile` (system) | idle · focused · pressed | painted glyph + title + live sub-label |
| `NetIcon` | wifi 0–4 · ethernet · offline | painted, no bitmaps |
| `Glyphs` | hdmi, share, network, settings, apps, ok, menu, dpad | one stroke style (2.6 px @ 48 px, round caps) so every icon matches |
| `AuroraView` | follows tint | 4 soft colour blobs drifting on slow Lissajous paths, rendered to a 384×216 offscreen bitmap at 30 fps and scaled up filtered → ~0.1 % of the GPU cost of drawing it full-size |
| `Sfx` | move · row · select · back · bump · intro | synthesised at start-up (sine + soft bell partials, 3 ms attack, exponential decay), written once to cache as WAV, played through `SoundPool` at low volume with ±2 % pitch jitter so repeated moves don't sound mechanical |

## 5. Interaction

| Key | Action | Sound |
|---|---|---|
| ◀ ▶ | move in the row (hold = repeat, sound rate-limited) | `move` (`bump` at the ends) |
| ▲ ▼ | switch row | `row` |
| OK | press pulse, then launch (fade transition) | `select` |
| MENU / long-press OK | app details for the focused app | `select` |
| BACK | return focus to the first app | `back` |

First show: tiles cascade in (40 ms stagger), `intro` swell.

## 6. Phases

- **A — build & preview — DONE 2026-11-30** (58 fps delivered while navigating, see README): rewrite `launcher\`, build
  `tvhome.apk`, `adb install`, open it with
  `am start -n com.tvhome.modern/.HomeActivity`, screenshot, iterate.
  Revert: `adb uninstall com.tvhome.modern`.
- **B — make it HOME — DONE 2026-11-30** (approved; also stood down `projectivy_guard.sh`, see README): teach `homebridge` to forward to
  `com.tvhome.modern` when installed, else Projectivy, else vendor; rebuild,
  push to `/system/priv-app/HomeBridge`, prove with `topResumedActivity` after
  a reboot. Revert: push the previous `homebridge.apk` back (kept as `.orig`).
- **C — polish:** usage-ordered row, per-app hero art, sound on/off option.

## 7. Done when

- Home runs on the TV, navigation is smooth (no dropped focus frames visible),
  sounds are calm and never clip, network icon matches `dumpsys connectivity`.
- Screenshot of the running screen captured from the TV.
- README entry with the exact install/revert commands.
