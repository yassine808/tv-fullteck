---
name: Accueil (com.tvhome.modern)
description: The family TV's home screen - le salon du soir.
colors:
  night-slate: "#0E1116"
  dusk-slate: "#1A1F27"
  sofa-white: "#F4F6FA"
  focus-white: "#FFFFFF"
  secondary-ink: "#B3F4F6FA"
  stage-ground: "#101219"
  stage-ray: "#E9B9A0"
  stage-mote: "#FFB27A"
  lamp-amber: "#F2B233"
  lamp-amber-text: "#F2C66A"
  hdmi-indigo: "#4B5BD6"
  share-teal: "#2E9C9A"
  network-blue: "#2F7FD0"
  settings-blue: "#3A6FD8"
  tv-slate: "#5D6B82"
typography:
  display:
    fontFamily: "sans-serif-light (Roboto Light)"
    fontSize: "76px"
    fontWeight: 300
    letterSpacing: "-0.02em"
  headline:
    fontFamily: "sans-serif-medium (Roboto Medium)"
    fontSize: "34px"
    fontWeight: 500
  title:
    fontFamily: "sans-serif-medium (Roboto Medium)"
    fontSize: "28px"
    fontWeight: 500
  body:
    fontFamily: "sans-serif (Roboto)"
    fontSize: "26px"
    fontWeight: 400
    letterSpacing: "0.04em"
  label:
    fontFamily: "sans-serif (Roboto)"
    fontSize: "22px"
    fontWeight: 400
  clock:
    fontFamily: "sans-serif-light (Roboto Light)"
    fontSize: "52px"
    fontWeight: 300
    fontFeature: "tnum"
rounded:
  tile: "22px"
  pill: "32px"
  focus-ring: "30px"
spacing:
  margin: "120px"
  gap: "26px"
  row-label: "48px"
components:
  app-tile:
    rounded: "{rounded.tile}"
    width: "400px"
    height: "225px"
  app-tile-idle:
    width: "304px"
    height: "171px"
  feature-tile:
    rounded: "{rounded.tile}"
    width: "300px"
    height: "169px"
  feature-tile-idle:
    width: "248px"
    height: "140px"
  button-primary:
    backgroundColor: "{colors.sofa-white}"
    textColor: "{colors.night-slate}"
    rounded: "{rounded.pill}"
    height: "64px"
  button-more:
    backgroundColor: "#2EFFFFFF"
    textColor: "{colors.sofa-white}"
    rounded: "{rounded.pill}"
    size: "64px"
---

# Design System: Accueil

## Overview

**Creative North Star: "Le salon du soir"** - the evening living room. The home is watched from the sofa, in a
dark room, by every age in the family. Everything is big enough to read at three metres, nothing glares, and
nothing moves faster than the eye can follow. The layout is the category standard (a featured area, then rows)
played straight at the craft of a console home: one clear focus, one primary action, real artwork and real
state. It refuses ad banners, endless rows, small type, and any colour that is not doing a job.

The home itself is three bands on a 1920x1080 panel: a top panel of line cards (**Récents** - apps last used
first; **Applications** - every app A to Z; **Entrées et fonctions** - HDMI inputs with live signal, screen
sharing, network, Réglages, language, TV settings) beside the network and clock, a featured area about whatever
has focus, and the one row of the chosen line. UP reaches the panel, LEFT/RIGHT there changes line (and the
light), DOWN or OK returns to the row. The idle screen (ClockDream) is a separate world and is not governed by this file.

## Colors

The ground is dark slate; colour comes from the apps' own banners and from four jobs only.

### Primary
- **Sofa White** (#F4F6FA): all primary text and the primary button. At night it is the only bright surface
  besides artwork.
- **Focus White** (#FFFFFF): the focus ring and nothing else. No other element may use pure white.

### Secondary
- **Lamp Amber** (#F2B233, text #F2C66A): live state only - an HDMI input with signal, "En cours" (now playing).
  If nothing is live, there is no amber on screen.

### Neutral
- **Stage** (`LightStage`): ground from warm dark grey on the lit left (#17151A) to deep navy on the right
  (#0B0E18); one broad, very soft cone of light from just above the top-left with faint streaks inside it and a
  warm spill over the left half; cool haze as a horizontal band low on the left, a vignette, and a deep field of light
  motes (300: sharp pin-points, glowing mid motes, large out-of-focus discs at the bottom left and on the
  right) in a band rising from the lower left to the right. Each line has its own light, cross-faded in 0.9 s:
  **gold** for Récents (rays #E6CFC0, motes #E2A85A), **violet** for Applications (#DCC8EC, #B98AF2), **azure**
  for Entrées et fonctions (#C2D6F2, #6FB2F0). Start-up: the ground lifts from black, the light blooms out of its
  source, the motes stream out of the light into the band, then the text and the tiles arrive.

### Feature tints
- HDMI indigo (#4B5BD6 / #6A4BD6 / #8A4BC8), share teal (#2E9C9A), network blue (#2F7FD0), settings blue
  (#3A6FD8), TV slate (#5D6B82): low-saturation card gradients that tell the features apart at a glance.

## Typography

One family, Manrope (variable, SIL OFL; `apps/launcher/assets/fonts/`), cut at 300 for display and clock,
400 for body and values, 600 for labels and tile titles (one step heavier than on a light ground, as light
text on a dark stage needs), 700 for emphasis. `Fonts.get()` maps the old system names onto these cuts and falls
back to Roboto if the asset cannot load. Screen titles (Réglages, Réseau) are 64 px Light at -0.01 em.

- **Display** (76 px, Light, -0.02 em): the focused item's name in the featured area.
- **Headline** (34 px, Medium): the screen title "Accueil".
- **Title** (28 px, Medium): row headings ("Récents", "Entrées et fonctions") and tile titles.
- **Body** (26 px, tracked 0.04 em, upper case): the one meta line under the display title.
- **Label** (22 px): status lines on tiles, hints.
- **Clock** (52 px, Light, tabular figures).

Every label exists in French and English (`L.t(fr, en)`); Arabic is planned with a right-to-left layout.

## Layout

- Fixed 1920x1080 canvas in absolute pixels; 120 px side margins; 26 px between tiles.
- Top bar at y 50-130. Featured area from y 196 (title, meta line, buttons at y 356).
- Row headings 48 px above each row: "Récents" row at y 540, "Entrées et fonctions" at y 836, hints at y 1028.
- Rows scroll horizontally with the focused tile pinned at the left margin; tiles to its left fade to 25 %.
- The row without focus stays visible at 62 % opacity: both rows are always on screen.

## Elevation & Depth

Flat, layered by light rather than shadow: blurred artwork behind, a glass sheen and a 1.5 px hairline on each
tile, and a soft drop shadow only under the primary button. No elevation shadows on tiles (they cost GPU time on
this hardware).

## Shapes

- Tiles: 22 px corners, 16:9. The focused tile grows (app 304 -> 400 px wide) and takes a 4 px white ring 8 px
  outside it, with a faint 14 px halo.
- Buttons are full pills (64 px high); the "more" button is a 64 px circle.
- Icons are drawn on a 24-unit grid, 1.6-unit round-cap strokes, one family (Glyphs.java); never Unicode glyphs.

## Components

- **App tile**: the app's own TV banner at full colour, sampled 1:1 at focused size; apps without a banner show
  their icon on a lit card of the icon's dominant colour. A light sweep crosses it once when it gains focus.
- **Feature tile**: tinted glass card, icon top-left, title, status line; an amber lamp before the status when
  the input is live.
- **Featured area**: the focused item's name, one upper-case meta line (category and version, or input and
  signal, or "En cours" and title), primary pill ("Ouvrir", "Afficher", "Reprendre") and, for apps, the "more"
  circle (app info, also on MENU).
- **Top bar**: "Accueil", "En cours · app · title" in amber only when the playing app is known, network icon
  and name, clock (12/24 h per Réglages) and optional date.
- **Network button and drawer**: the network icon and name sit in a glass pill (white ring when focused,
  reached with RIGHT past the last line card). OK slides a 720 px opaque drawer in from the left over a dimmed
  home (300 ms in, 240 ms out): Ethernet card (plugged in / connected + address), Wi-Fi switch, "Réseaux
  disponibles" strongest first (bars, lock, amber "Connecté"), advanced settings; OK connects, MENU forgets,
  BACK or RIGHT closes. Messages appear as a toast above the hint line for 3.2 s.
- **Glass** (`Glass.java`, shared by the home, Réglages and the network drawer): *card* = smoked glass
  (A6 navy base so motes never cross text, 7 % white body, top sheen, 15 % hairline rim, 26-30 px radius);
  *focus* = surface brightens to 18 % white and a 3.5 px white ring stands 7 px off it, as on the home tiles;
  *selected* = quiet 11 % fill, no ring; *pill* = toast capsule; *toggle* = white capsule with a dark knob.
- **Réglages**: categories as pills on the left (selected fill, ring when focused); the options of the category
  on one glass card under a tracked upper-case heading, hairlines between rows, the focused row ringed.
- **Hints**: drawn remote-button glyphs with their action, 22 px at 45 % ink.
- **Motion**: exponential smoothing (focus 85 ms, scroll 130 ms); hero text slides 16 px out, 22 px in over
  380 ms; tiles cascade in on first show; the bokeh answers every move (push against it, relax over ~0.8 s).

## Do's and Don'ts

- Do keep one row on screen; add a new kind of content as a line card in the top panel, never as a second row.
- Do reserve amber for live state and pure white for focus.
- Do measure delivered frame rate on the TV after visual changes (58-59 fps target while navigating); keep the
  background to one full-screen layer.
- Don't add a second row, ad or "featured content" banners, or small text below 22 px.
- Don't add eyebrow labels above headings, gradient text, glass as decoration, or emoji/Unicode icons.
- Don't show a state you cannot name ("En cours" without the app stays hidden).
- Don't add colour that has no job; the apps' banners carry the colour.
