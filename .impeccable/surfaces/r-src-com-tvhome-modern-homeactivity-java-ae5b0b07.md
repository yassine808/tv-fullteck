---
version: 1
slug: "r-src-com-tvhome-modern-homeactivity-java-ae5b0b07"
primary_target: "apps/launcher/src/com/tvhome/modern/HomeActivity.java"
related_targets: []
---

# Surface brief: console home (com.tvhome.modern HomeActivity)

Scope: the TV's home screen, 1920x1080, remote only. Mode: Operate.
Audience and job: the whole family, mixed ages, evening, from the sofa: open an app, switch an HDMI input,
get back to what is playing, reach any TV feature. Constraints: Hi3751 GPU (no frame drops), calm at night,
no clutter, must not read as a copy.

## Direction contract

THESIS: The TV standard executed at the craft of PS5 home and Steam Big Picture: one featured area that is
always about the thing in focus, then two rows. It refuses the generic launcher's ad banner and endless rows:
three rows maximum, every pixel about this family's apps and this TV's inputs.

OWN-WORLD: Dark slate ground (#0E1116 to #1A1F27), white type, one blue (#4C8DFF) reserved for focus and the
primary button only; amber for live state (signal, playing). App banners at full colour are the only other
colour. Drawn line icons, one stroke weight. Roboto (system), tabular figures for time and states.

STORY: The family sees what is selected in the large area, presses OK to open or resume it; down reaches
the inputs-and-features row; nothing needs reading twice.

FIRST VIEWPORT: Top bar (y 50): "Accueil", network icon + name, clock. Featured area (y 130-550): the focused
item's artwork blurred full-width behind, title 72 px, one meta line, primary button "Ouvrir" or "Reprendre",
and "En cours" when media plays. Row "Récents" (y ~600): recently used apps first, 16:9 tiles, focused tile
grows with a white ring. Row "Entrées et fonctions" (y ~830): HDMI 1-3 with live signal, Partage d'écran,
Réseau, Réglages, Langue, Téléviseur, all in one row. Primary action: OK on the focused tile.

FORM: canon (the category standard, played straight); craft bar PS5 home + Steam Big Picture. seed:c90cb05b4a67edd7

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict,
DESIGN.md, and every shipping raster carrying its provenance
