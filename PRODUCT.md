# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

The whole household, mixed ages: adults, children and possibly elderly relatives, several of whom are
not tech-savvy. They sit at a distance (living room or bedroom, often in the evening) holding a TV
remote. Nobody should need help or a second explanation to get from switching the TV on to watching
something.

## Product Purpose

The home screen of one physical Android TV (Fulltech TV-E6W, `com.tvhome.modern`). It is the first
thing shown at power-on and after every Home press, and its job is to get the family into what they
want to watch or play fast:

1. launch streaming apps (YouTube, SmartTube, Stremio, Spotify, Shahid, Play Store and others installed);
2. switch HDMI inputs (HDMI 1-3: console, set-top box, PC);
3. resume what was playing / see what is on (recent apps, now-playing music);
4. reach every TV feature from one row: HDMI inputs, screen casting/sharing, network, TV settings and the
   home's own Réglages, side by side.

Success: from power-on to playing in a few presses, with no hunting and no dead ends.

## Positioning

A home built for this one TV and this one family instead of a generic launcher: it knows the TV's real
HDMI inputs and live signal state (CVTE TvApi), its network, its idle screen with Rabat prayer times, and
its own boot path (`homebridge`), and it stays light enough for the TV's weak GPU.

## Operating Context

- Input is the remote only: D-pad, OK, Back, Home, Menu. No pointer, no touch, no keyboard.
- Viewed from several metres on a 1920x1080 panel; text and focus must read at that distance.
- Often used at night in a dark room: low glare, nothing flashing, sounds soft.
- After a few minutes idle, the ClockDream screensaver (time, French and Hijri dates, prayer timeline) takes
  over; its timing and options are set from the home's Réglages.
- The TV boots through a vendor boot video, then `homebridge` forwards Home to this app.

## Capabilities and Constraints

- Smooth on weak hardware: HiSilicon Hi3751V570 (armeabi-v7a), ~1.4 GB RAM, Mali GPU. Navigation must stay at
  the panel's frame rate; measured costs so far: ~36 ms/frame median while navigating with the current
  background (see README). Heavy full-screen effects are out unless measured.
- Native Android Views and Canvas, Java 8, no Gradle, no AndroidX (build: `apps\launcher\build.ps1`).
- Interface language today: French. **Required next: a language choice in Réglages.** Which languages
  (French, Arabic, English, ...) is undecided; Arabic would need right-to-left layout.
- Existing Réglages: idle screen timing and options, sounds, 12/24 h, background motion, particles, app
  artwork, Wi-Fi switch, system info.
- Undecided: whether a "resume / what's on" row can rely on Android's recent-tasks and media-session data
  on this firmware (not yet checked).

## Brand Commitments

None binding. The device brand ("Fulltech") is not to be featured; the user asked to replace the plain
"fullteck" start-up screen with a proper animation.

## Evidence on Hand

- The installed app list and banners on the TV (no fabricated apps or artwork).
- Live HDMI signal state and network state from the TV itself.
- No user photos, profiles or accounts are part of the product; do not invent any.

## Product Principles

1. Two presses to anything the family uses daily; everything the TV can do reachable from one row.
2. Obvious with a remote for every age: one clear focus, plain words, no hidden gestures.
3. Calm by default: dark, quiet and low-glare, because it is watched at night.
4. Smoothness beats richness on this hardware: an effect that drops frames does not ship.
5. Truthful: show real inputs, real signal and real apps; never placeholders presented as content.

## Accessibility & Inclusion

Mixed ages including non-technical and possibly elderly users: large type readable from the sofa, strong
focus indication, labels in words (not icons alone), no time-limited interactions.
