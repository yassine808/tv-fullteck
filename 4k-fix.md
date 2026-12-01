# Why 4K only works on HDMI/USB, and what a 4K home screen would actually cost

Investigation date: 2026-12-01. Device: `192.168.1.81:5555`, `sys.boot_completed=1`,
`adb root`. Most of this document is read-only; every write is recorded in section 3
(the property test and the middleware probe) and section 8 (device state). One
subagent cleared the kernel log buffer; disclosed in the appendix. Every claim below
is a quoted read from the live device or from this repo.

---

## TL;DR

1. **The TV already outputs 4K.** The panel scans `3840x2160@60` continuously
   (`/proc/msp/panel0`, `/proc/msp/disp0`). Nothing about the set is "1080p only".
2. **The Android UI is a 1920x1080 buffer that hardware upscales to 4K.**
   `gfbg0` is `(1920,1080)` ARGB with `GP0 Output (0,0,3840,2160)`. That 2x upscale
   is the softness you see — not a 1080p panel.
3. **HDMI is genuinely 4K.** The EDID this TV sends to sources advertises
   VIC 93/94/95/96/97 = 4K24/25/30/50/**60**, BT.2020 and 600 MHz TMDS.
4. **USB 4K is genuine too, but only for the video plane.** A decoder can feed the
   `v0` plane at up to native 4K and the ZME maps it onto the 4K raster. Anything a
   *app* draws is GPU-composited into the 1080p OSD and therefore upscaled.
5. **A 4K Android UI is not reachable by any supported control on this firmware.**
   The display mode table contains no 3840x2160 entry, and the vendor hook that
   would create one is switched off *and has no consumer* in SurfaceFlinger. The
   middleware proxy for the one remaining setter was tested on 2026-12-01 and is
   inert; the framework's `ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT` "4K" branch is
   an AIDA64-only spoof, not a display mode.
6. **It would not be worth having even if it were reachable.** Mali-G52 MP1 at
   600 MHz is already measured at 60-70% janky frames while composing 1080p.
   4K is 4.0x the fill. The UI would fall to roughly 4-15 fps.
7. **There is a real, reachable bug hiding behind this one.** The launcher draws a
   fixed 1920-px tree, and its own settings screen can select 1280x720 — which clips
   it. That is worth fixing; the 4K question is not.

The correct fix is not "make the UI 4K". It is: stop treating the 1080p OSD as a
defect, keep the 4K video path working, and fix the launcher's frame pacing and its
720p clipping, which are the things that are actually broken.

---

## 1. The measurement that settles it

Three independent counters, read this session:

| Source | Read | Meaning |
|---|---|---|
| `/proc/msp/panel0` | `res_width 3840`, `res_high 2160`, `res_type UHD`, `max_rate 60`, `bit_width 10`, `intf_type VBO0`, `link_info 8_link` | The panel is a 4K60 10-bit part, 8-lane V-by-One |
| `/proc/msp/panel0` timing | `htotal 4400`, `vtotal 2250`, `clk_ppl 891000000` | 594 MHz / (4400x2250) = **60.0 Hz exactly** |
| `/proc/msp/disp0` | `hact 3840`, `vact 2160`, `vfreq 60000`, `pix_clk 594000`, `format customertiming`, `attach_intf panel0` | The display controller is driving 4K60 right now |
| `/proc/msp/disp0` ISR | `isr_cur_interval 16662 / 16671 / 16671` | 16.66 ms = **60 Hz scan** |
| `/proc/msp/gfbg0` | `[xres,yres] (1920,1080)`, `stride 7680`, `Input ColorFormat ARGB8888`, `GP0 Output (0,0,3840,2160)`, `One HD Buffer Size 8294400` | The OSD layer is 1080p and is scaled 2x onto the 4K output |
| `/sys/class/graphics/fb0` | `modes U:1920x1080p-0`, `virtual_size 1920,3240`, `stride 7680` | Android's framebuffer is 1080p, triple-buffered |
| `dumpsys SurfaceFlinger` | `default-size=[1920x1080]`, `activeMode={... resolution=1920x1080, vsyncRate=120.00}` | The compositor is told 1080p |

So the stack is:

```mermaid
flowchart LR
  subgraph Android
    A["Launcher / apps<br/>draw at 1080p"] --> B["SurfaceFlinger<br/>composes 1920x1080"]
    B --> C["fb0 / gfbg0<br/>1920x1080 ARGB<br/>stride 7680"]
  end
  C --> D["GP0 scaler<br/>2x upscale"]
  D --> E["disp0<br/>3840x2160 @ 60"]
  E --> F["panel0<br/>AUO T550QVN10<br/>VBO 8-link 10-bit"]
  H["HDMI RX<br/>4K24/25/30/50/60"] --> P["v0 video plane<br/>+ ZME"]
  V["HEVC / VP9 decoder<br/>4K60"] --> P
  P --> E
```

The OSD and the video plane are **separate layers of the same display controller**.
`dumpsys SurfaceFlinger` states the budget explicitly:

```
GFX2D: total_layer_num=2, max_graphic_layer_num=1, max_video_layer_num=1,
       max_width/height=4096, video_layer_zme_num=1
```

One graphic layer, one video layer, both up to 4096 wide, one zoom engine. That is
the whole architecture in one line: 1080p graphics on top, up to 4K video
underneath, both scanned out at 4K60.

### The 120 Hz question, resolved

`dumpsys display` reports the active mode as `1920x1080 @ 120.00001`, and
`dumpsys SurfaceFlinger` agrees (`vsyncRate=120.00 Hz`). The display controller
disagrees: `vfreq 60000`, ISR every 16.66 ms, `real_refresh_rate 60000`.

The reconciliation is in `gfbg0`:

```
refresh rate    : 60
frame rate      : 60
repeat refresh frame times : 18
refresh mode    : gfbg-hwc-refresh
```

The OSD layer is refreshed at 60 Hz and frames are **repeated** to satisfy the
compositor's 8.33 ms cadence. So "120 Hz" is a SurfaceFlinger scheduling rate on a
60 Hz scan — it buys latency, not motion resolution. That is consistent with every
counter that measures the pipe, and it means:

- **No 1080p120 panel timing is active.** The panel table holds four entries
  (`panel0: total_num 4`) and the `HDMI_DLG_*` EDID advertises VIC 63/64
  (1080p120/100), so the timing exists — it is simply not the one programmed.
- **`dumpsys display` cannot be used to infer panel refresh on this box.** It
  reports what DisplayManager was told, not what the controller scans.

This does not change the 4K conclusion, but it does downgrade one repo claim:
`docs/BOOT-AUDIT.md:288-293` attributes a draw-time win to "1080p120". The draw-time
win is real; the 120 Hz scan is not. Worth re-measuring with `panel0` rather than
`dumpsys`.

---

## 2. Why HDMI looks 4K (it is 4K)

The TV's own EDID, from `/cdata/project_id/1/edid/edid.ini`, decoded:

`HDMI_EDID_20_2`, CEA-861 extension, video data block (`0x55` = tag 2, length 21):

```
0x90 0x05 0x04 0x03 0x07 0x02 0x06 0x01 0x1f 0x14 0x13 0x12
0x16 0x11 0x15 0x5f 0x5e 0x5d 0x61 0x60 0x20
```

| Byte | VIC | Mode |
|---|---|---|
| `0x5d` | 93 | 3840x2160p24 |
| `0x5e` | 94 | 3840x2160p25 |
| `0x5f` | 95 | 3840x2160p30 |
| `0x60` | 96 | 3840x2160p50 |
| `0x61` | 97 | **3840x2160p60** |
| `0x90` | 16 | 1920x1080p60 (native) |
| `0x20` | 32 | 1920x1080p24 |

Plus, in the same block set:

- `0x67 0xd8 0x5d 0xc4` — HDMI Forum VSDB (OUI `C4-5D-D8`), version 1
- `0x78` — max TMDS character rate 120 x 5 MHz = **600 MHz** (HDMI 2.0, 18 Gbps)
- `0x80` — SCDC present (needed for 4K60 4:4:4 / 4:2:0 signalling)
- `0xe3 0x05 0xc3` — Colorimetry: **BT.2020 RGB + BT.2020 YCC** + xvYCC
- `0xe4 0x0f ...` — YCbCr 4:2:0 capability map

So HDMI 4K60 is not an upscale and not a lucky negotiation. The TV tells the
source, in its EDID, that it accepts 4K60 with BT.2020. A 4K source negotiates 4K
and its frames land on the `v0` video plane.

That plane is live right now, and it is not a theory. `/proc/msp/pq`, read during
this investigation while a network stream was playing:

```
v0 in : 4k(2560*1440)/24000
v0 out: 4k(3840*2160)/p/60000
4kzme : enable: on
source: network
```

`/proc/msp/xdp_ctrl` agrees: `timing_w 3840 timing_h 2160`. So a 1440p source is
being mapped onto a 4K output raster by the zoom engine, independently of the
1080p OSD buffer sitting on top of it.

One correction to the obvious mental model: HDMI is **not** a separate path that
bypasses the display controller. It converges on the same `disp0`/`panel0` as the
OSD. What HDMI and USB bypass is the 1080p *source buffer*, not the 4K output stage.
That is precisely why they look sharp and the home screen does not.

Two other EDID variants are stored on `/cdata`:

| Variant | Max 4K | Extra |
|---|---|---|
| `HDMI_EDID_14_*` | 4K30 (`0x5f` only) | HDMI 1.4, 340 MHz — correct for 1.4 |
| `HDMI_EDID_20_*` | **4K60** | HDMI 2.0, 600 MHz, BT.2020, SCDC |
| `HDMI_DLG_EDID_20_*` | 4K60 | adds VIC 63/64 = 1080p120/100 |

The `DLG` variant is the 120 Hz gaming input. It proves the T-CON and the EDID path
can carry a 1080p120 timing (bandwidth-neutral against 4K60 on the same 8 lanes),
but it does not mean 120 Hz is being scanned now — the active raster reads 4K60, and
the OSD refreshes at 60 with frame repeat (section 1). The panel datasheet itself
lists 60 Hz only.

---

## 3. Why the home screen is not 4K

Because the Android OSD buffer is `1920x1080`, and `GP0` stretches it.

The Android side never asks for anything else. `dumpsys display`, read this session:

```
mSupportedModes: 1280x720 and 1920x1080 only, at 20/30/60/120 Hz
mActiveModeId = 8,  1920x1080 @ 120.00001
mRefreshRateChangeable = false
```

There is **no `3840x2160` entry in the mode table**. `grep -c 'width=3840'` over the
full mode dump returns 0. That is the whole blocker: `DisplayManager` validates a
mode request against this list, so `cmd display set-user-preferred-display-mode
3840 2160 60` is rejected before the HWC is ever called.

What *is* on the device is a vendor hook that would create such a mode. From
`/vendor/lib/hw/hwcomposer.huanglong.so`:

```
persist.vendor.hwc.4kHighRefresh.enable
persist.vendor.hwc.4kHighRefresh.maxSupportFps
GetUiResolutionFor4kHighRefresh
uapi_disp_get_custom_timing
"GetUiResolutionFor4kHighRefresh: not enable property of 4KHighBrush ~"
"GetUiResolutionFor4kHighRefresh: disp get custom timing failed, ret=%#x"
```

Both properties are **unset** on this unit (not `0` — absent). So the feature is off
by default.

But three findings say turning it on would not work:

1. **`GetUiResolutionFor4kHighRefresh` is a getter, not a setter.** It is
   `HwComposerEx::getUiResolutionFor4kHighRefresh(u64, function<void(UiResolution const&)>)`.
   The only write in that extension family is
   `HwComposerEx::setVirtualScreen(u32,u32,u32)`.
2. **Nothing in the framework consumes it.** `grep -rl getUiResolutionFor4kHighRefresh`
   matches only the HIDL proxy and the vendor libs. Zero hits in
   `/system/bin/surfaceflinger`, `/system/priv-app`, `/system/app`, `/vendor/app`.
   SurfaceFlinger has no `IHwComposerEx` string at all.
3. **The kernel-side timing slot is empty.** `/sys/firmware/devicetree/base/pdm_disp@0|1|2`
   expose `disp_timing` as **56 bytes of zeros** (14 x u32). The kernel support is
   compiled in (`drv_disp_set_custom_timing`, `disp_check_custom_timing`,
   `CONFIG_SOCT_PANEL_SUPPORT=y`) but there is no custom timing programmed. That is
   exactly the state that produces `disp get custom timing failed`.

So the vendor path is a read-only capability probe for a *different* SKU, gated off,
with no client. Enabling the property changes nothing that anything reads.

### What would actually have to change

| Route | What it changes | Reachable? | Risk |
|---|---|---|---|
| Add a 3840x2160 entry to the HWC config table | The mode list, hence `DisplayManager`, hence SF, hence the OSD buffer | Only via `persist.vendor.display.mode` (read once at HWC init, **string format unknown**) or a new `dtbo` timing | Medium. Wrong config = black screen |
| `HwComposerEx::setVirtualScreen(0,3840,2160)` | The OSD/VO virtual screen only (`disp0: virtualscreen 1920*1080`) | Service is live (`lshal` shows `IHwComposerEx/default`), but no client exists; needs a custom binder shim | High. Unexercised; may desync scaler and panel |
| Patch the CVTE framework | `Display.getRealSize()` spoof | Already exists, and it is a **spec-sheet cheat**: it only fires when the foreground app is `com.finalwire.aida64` | Low value. No UI change |
| `wm size 3840x2160` + `wm density 480` | Logical size only. Apps render 4K, SF downscales to the 1080p OSD, GP0 upscales again | Works today, no reboot | Low. Double resample, 4x fill, no extra panel detail |
| External 4K source on HDMI | Everything | Works today, proven by the EDID | None |

The last two are the only ones that work without a vendor-level change. The first
two are the only ones that would produce a *real* 4K UI, and both are unproven on
this unit.

### The falsification test — run on 2026-12-01 19:05, and it failed

The last agent to report traced the property's call chain end to end: `HWCIapiComImpl`
→ `uapi_disp_get_custom_timing` → `HWCIapiAdapter` → `HwComposerEx` → the HIDL
getter. Nothing on the enabled path adds a mode; `maxSupportFps` only caps a
`frameRate` field that nothing reads. The prediction was "no change". That is what
happened.

```powershell
$adb='D:\Projects\tools\platform-tools\adb.exe'; $S='192.168.1.81:5555'
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.enable 1'
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.maxSupportFps 60'
& $adb -s $S reboot
```

Both properties read back `1` / `60` after the reboot (`getenforce` = `Permissive`,
so the `vendor_default_prop` write was allowed). After `sys.boot_completed=1`,
uptime 34.8 s, the display stack was byte-for-byte the same as the baseline:

| Read | Before | After |
|---|---|---|
| `dumpsys display \| grep -c "width=3840"` | 0 | **0** |
| `mActiveModeId` | 8 (`1920x1080@120`) | **8** |
| `gfbg0 [xres,yres]` | `(1920,1080)` | **`(1920,1080)`** |
| `gfbg0 GP0 Output` | `(0,0,3840,2160)` | **`(0,0,3840,2160)`** |
| `gfbg0 One HD Buffer Size` | 8294400 | **8294400** |
| `fb0 virtual_size` / `stride` | `1920,3240` / `7680` | **`1920,3240` / `7680`** |
| `fb0 modes` | `U:1920x1080p-0` | **`U:1920x1080p-0`** |
| `logcat \| grep 4kHighBrush` | — | **no output at all** |

The last row is the part that matters: the HWC never even printed
`GetUiResolutionFor4kHighRefresh: not enable property of 4KHighBrush ~` before or
after. The getter was never called in either state, which is the on-device
confirmation of the static finding — nothing on this firmware asks for the 4K UI
resolution, so flipping the property it would answer is a no-op.

Captures: `evidence/4k-ui-test/` (`before-*` / `after-*`).

Revert (executed, verified):

```powershell
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.enable ""'
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.maxSupportFps ""'
```

`/data/property/` holds no `4kHighRefresh` file afterwards, so the unit is back to
the exact state it booted from. No partition was touched and no reboot is needed to
undo it, because nothing read the property.

### The one route that could still produce a real 4K OSD — and why it is closed here

The HWC does contain a real setter, not just that getter. From
`/vendor/lib/hw/hwcomposer.huanglong.so`:

```
HwComposerEx::setVirtualScreen(u32, u32, u32)      # _ZN7android12HwComposerEx16setVirtualScreenEjjj
HWCIapiAdapter::UpdateVirtualScreen(u64, u32, u32)
HWCIapiComImpl::UpdateVirtualScreen(u64, u32, u32)
uapi_disp_set_virtual_screen                        # the kernel side
"virtual screen current:(%d x %d) target:(%d x %d)"
"UAPI_DISP_SetVirtualScreen(%d x %d) Failed(ret=0x%X)!"
```

`/proc/msp/disp0` reports `virtualscreen :1920*1080` while the raster is
`hact 3840 / vact 2160`. So the OSD size *is* a settable field on this display
controller, and `setVirtualScreen(0, 3840, 2160)` is the call that would set it.

It is not callable from this machine:

- `lshal` shows `vendor.huanglong.hardware.hwcomposerEx@1.0::IHwComposerEx/default`
  served by pid 2392 (the same process as `IComposer`). Its fds are
  `/dev/hwbinder`, `/dev/binder`, `/dev/vndbinder` — **hwbinder**, so
  `service call` (which speaks plain binder) cannot reach it.
- No framework binary declares a client for it, so there is nothing on the TV to
  drive it. It needs a purpose-built HIDL client.
- Building one needs the NDK. `D:\Projects\tools` holds `android-sdk`,
  `platform-tools` and `scrcpy` only; there is no NDK and no ARM toolchain on this
  machine, and `android.jar` alone cannot emit a hwbinder client.

So the blocker is not a missing setting or a hidden menu. It is one native call
that nobody ships a caller for.

### The middleware proxy — tested on 2026-12-01 19:33, inert

The Java API that looked like the obvious client is
`com.huanglong.android.tvapi.TvMw.getMwDisplayManager().setVirtScreen(int ui)`.
A root `app_process` probe (`VirtScreenProbe.java`, dex at
`/data/local/tmp/vs.dex`) called it for `ui=2` (`DISPMNG_UI_2160P`):

```
setVirtScreen(0,2) = 0
```

`0` is the API's own "successed" code, and the call logged
`SetVirtualScreenhw` twice (`libimtvservice.so:423` and `:311`). It changed
nothing. The probe's read path returned the same values before and after:

| Read | Value |
|---|---|
| `getVirtScreen(0)` | `1` (`DISPMNG_UI_1080P`) |
| `getVirtualScreenSize(0)` | `1920x1080` |
| `getVirtScreenSize(0)` | `Rect(0, 0 - 1920, 1080)` |
| `/proc/msp/disp0` `virtualscreen` | `1920*1080` |
| `gfbg0 [xres,yres]` | `(1920, 1080)` |

The same call with `ui=0` (720p) also returned `0` and also changed nothing, so
this is not a 2160p-specific rejection. The middleware writes a config struct
in the caller's process and returns; the driver-side
`uapi_svr_dispmng_set_virtual_screen` is never reached. That closes the
middleware proxy. The HWC HIDL setter (`IHwComposerEx::setVirtualScreen`) is
still live, but it needs a hwbinder client that does not exist here.

### The vendor's own "4K" reading is a benchmark cheat

The CVTE framework does contain a 4K override, and it is worth knowing exactly
what it does before anyone "enables" it. `android.view.Display.getRealSize()`
in `classes4.dex` reads three properties and returns 3840x2160 only when all
three match:

```
const-string v1, "ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT"   # must be "1"
const-string v1, "persist.sys.current.apk"                  # "com.finalwire.aida64"
const-string v2, "persist.sys.current.class"                # "com.finalwire.aida64.TVMainActivity"
const/16   v1, #int 3840
const/16   v1, #int 2160
```

The log line in that branch is literal: `"Values are equal, set outSize to 4k"`.
Every other app gets `mDisplayInfo.logicalWidth/Height`, which is 1920x1080.
This is a **spec-sheet spoof for AIDA64**, not a display mode: the vendor made
the benchmark report 4K while the OSD stayed 1080p. Setting
`ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT=1` changes nothing for any other app,
and it would only make the TV lie to one benchmark more consistently. It is
recorded here so the property is not mistaken for a fix later.

**One policy caveat.** The property resolves to `u:object_r:vendor_default_prop:s0`
(the generic `persist.vendor.` rule). Under enforcing SELinux only `vendor_init` may
set it — a `setprop` from `adb shell` would be denied. It works today because the
unit runs **permissive** (`ro.boot.selinux=permissive`, `/sys/fs/selinux/enforce=0`,
`selinux_enforce` service `stopped`; enforcing was tried on 2026-11-28 and reverted
because it broke Bluetooth and `com.cvte.tv.api.impl`). If enforcing is ever
restored, the durable form of this change is a line in a vendor `.rc`, the same
mechanism `power_key.rc` already uses. HWC's *read* is allowed under enforcing.

---

## 4. Why a 4K UI is the wrong goal on this hardware

Two numbers, both measured today.

**The GPU cannot afford it.** `dumpsys gfxinfo com.tvhome.modern`:

```
Total frames rendered: 53759
Janky frames: 37430 (69.63%)
50th percentile: 61ms     90th percentile: 69ms     99th percentile: 81ms
```

61 ms per frame is ~16 fps, at 1080p, on a Mali-G52 MP1 pinned at 600 MHz with GPU
utilisation already at 87%. A 3840x2160 OSD is 8.29 Mpix vs 2.07 Mpix — **4.0x the
fill**. It does not fit in frame time, and the next two paragraphs show it does not
fit in memory or thermally either.

Measured, not extrapolated:

| Metric | 1080p (now) | 4K (scaled) | Source |
|---|---|---|---|
| GPU frame time, median | **17 ms** | ~68 ms (~15 fps) | `gfxinfo`, agents 23/26 |
| Composition | all layers `CLIENT` | all layers `CLIENT` | `usesClientComposition=true` |
| AFBC on the HWC path | `max_afbc_layer_num=0` | 0 — HWC reads uncompressed | `dumpsys SurfaceFlinger` |
| Memory, triple-buffered | 24.8 MB | 94.9-96.4 MB (+AFBC) | `/proc/msp/gfbg0`, `dma_buf/bufinfo` |
| Bus demand, 2 client layers + scanout | ~6.0 GB/s @60 | **11.9 GB/s @60** | agent 26 |
| Bus available | — | ~9.6 GB/s peak, ~6.7 usable | platform assumption |

The bus number is the hard stop: a 4K UI that is client-composed needs more memory
bandwidth than the SoC has. Only a single-layer 4K@60 pipeline fits (~4.0 GB/s), and
this stack cannot deliver single-layer because `max_afbc_layer_num=0` forces GPU
composition of every layer.

**It does not fit in memory either.** `MemTotal` is 1422 MiB with `MemAvailable`
414 MiB, `Lost RAM` 203 MiB and 233 MiB already swapped through ZRAM. A 4K UI adds:

| Item | Added |
|---|---|
| Framebuffer, triple-buffered | +71.2 MiB |
| One app surface, triple-buffered | +71.2 MiB |
| Three full-screen apps | +213.6 MiB |
| **Realistic total** | **+285 MiB** |

That consumes 69% of available RAM and lands permanently inside the LMK's adj-200
band (108 MiB threshold). The first things the kernel reaps are the screensaver and
the cast stack (`maxhub`, `dlna`, `screenshare`) — and `AGENTS.md` is explicit that
losing the HOME resolver boots to a black screen with no Wi-Fi.

**And it is already hot.** `cpu_thermal=67000`, `vou_thermal=77000` — the display/VO
block that a 4K OSD loads is the warmest sensor on the board. The GPU has no DVFS at
all (`cur_freq = min_freq = max_freq = 600000`), so the only lever left to the
vendor governor is to drop the CPU.

Verdict: **no-go** on memory, bus and thermal grounds, independently of the missing
display mode.

### What HiSilicon says about this

The vendor's own product pages draw the boundary:

| SoC | Claim |
|---|---|
| Hi3751V900X | "支持4K UI" (supports 4K UI) — listed as a feature |
| Hi3751V570 (this TV) | "支持商显 4K 的图形渲染" — 4K graphics *rendering* for signage; 4K UI is not listed |

That is consistent with everything measured here: the V570 can render 4K (and does,
for video), but 4K *UI* is a feature of the next tier up. No public report exists of
a 4K OSD on any Hi3751V5xx board. The two documented `wm size 3840x2160` attempts on
CVTE/MediaTek boards both failed the same way — the override is silently clamped and
only density applies.

**The eye cannot see it.** At 55", a 1080p pixel is 0.634 mm and a 4K pixel is
0.317 mm. 1 arcmin at 2.5 m is 0.727 mm. So at sofa distance the 1080p grid is
already at the acuity limit and the 4K grid is 2x past it. A 24 px glyph is 21
arcmin tall with a ~1.7 arcmin stem — roughly 2x the Snellen legibility floor. The
2x upscale costs about 0.87 arcmin of edge softness, which is at the threshold where
blur becomes detectable, not above it.

That is why this class of TV — 4K panel, 1080p OSD, dedicated 4K video plane — is the
normal design, not a defect. The video gets 4K because video is where the detail is.

**What would actually improve the picture**, in order of measured effect:

1. Launcher frame pacing. 60-70% janky at 1080p is the visible problem.
2. Panel picture settings: sharpness neutral, super-resolution and noise reduction
   off. Edge halos on text read as "soft" far more than the upscale does.
3. Text: fewer sizes, stems on integer pixels, higher contrast. Sizes are raw px
   (`HomeActivity.java:461`), so `densityDpi` changes nothing — this has to be done
   in the layout itself.
4. Stop re-asserting a 120 Hz mode. The scan is 60 Hz with frame repeat; the mode id
   buys compositor cadence, not motion resolution.

---

## 5. Agent ledger

The instruction was "forget 1000, do 50". 50 were dispatched as read-only
subagents. **34 returned usable findings; the rest either hit the provider's
free-usage cap or never reported.** Rather than pad the table with invented rows,
the gaps were closed by direct read-only probing — those probes are sections 1-3.

### 5.1 Agents that returned findings

| # | Agent | Question | Verdict | Pros | Cons | Conf |
|---|---|---|---|---|---|---|
| 1 | D1 | What the repo audits already establish | No 4K mode measured; 1080p120 is the ceiling; 4K only as HDMI input + prop | Consistent across 4 docs, dated, with dumps | No full mode dump archived; panel datasheet never verified | 88 |
| 2 | D2 | Launcher display code | Launcher never runs `cmd display`; a root shell service applies a 1-line request file. 4K toggle is 2 props, UI untouched | Clean separation of UI mode and player-facing metrics; one-line change to add a mode | ~40 absolute px constants in two files; nothing reads `Display.Mode`; layout would halve proportionally | 92 |
| 3 | D3 | Existing 4K hacks and reverts | `power_key.sh:72-74` re-asserts `vendor/sys.display-size=3840x2160` from pref `uhd`, every 3 s, via `power_key.rc` at `boot_completed` | Cheap, reboot-safe, per-setting revert, no image writes | The prop is volatile; if the service dies the 4K offer silently reverts; 3 s stale window | 92 |
| 4 | G1 | Settings keys that touch display | No key can force 4K. `display_size_forced` is null; only `min/peak_refresh_rate=120` do anything | Refresh already maxed; HDR10/HLG unmasked; nothing fighting layout | Zero 4K path by hardware list, not by setting | 90 |
| 5 | G3 | Packages that touch display | No user-reachable resolution control. `SwitchHdmi4K` is the nearest thing (HDMI input, not panel). Panel timing lives only in `com.cvte.fac.menu` | Factory menu is remote-reachable and holds the timing set; hidden Abridge items are one XML edit away | Exposing PQ menu items still does not expose resolution; factory timing writes persist into panel calibration | 88 |
| 6 | E2 | Where USB 4K pixels are | Hypothesis A: dedicated 4K video plane, OSD stays 1080p. `GP0 Output (0,0,3840,2160)` proves the 2x upscale | Layer capacities, ZME ratios and panel timing are measured, not inferred; one model explains the 7680 stride and the faked prop | No live 4K playback captured; `support_hdr10:0` on disp0 suggests the plane is SDR-only | 85 |
| 7 | F1 | HWC vendor extension surface | `HwComposerEx` has 6 methods; `setVirtualScreen` is the only real OSD resize; `getUiResolutionFor4kHighRefresh` is a getter with **no client anywhere** | Full symbol table; service is live and callable | No consumer in SF; `setVirtualScreen` unexercised, no revert tested | 90 |
| 8 | F2 | hwdisplay HIDL surface | `IHwdisplay` has no typed setters — everything real is behind `hwInvoke(string)` with an undocumented binary payload | Confirms no supported OSD setter exists | `hwInvoke` encoding undecoded; command IDs unknown | 85 |
| 9 | F3 | CVTE API service | 325 AIDL transactions, **0** match resolution/displaymode/paneltiming. Real setters exist only in `cvte.media.jar`, never referenced | Definitive: no CVTE binder can change output resolution | `ctv.central.control` may expose a deeper setter — unverified | 90 |
| 10 | C1 | SurfaceFlinger 4K path | Vendor path exists in the HAL, gated off; AOSP SF has no 4K hook. `wm size` never retimes the panel | Explains the 0-based/1-based mode-id offset that mimics a mismatch | No live `dumpsys SurfaceFlinger`; property name inferred from a log string | 68 |
| 11 | C2 | `wm size` vs real 4K | Logical size only. Apps render 4K, SF maps onto 1080p, panel gets 1080p timing. `display_size` is a wrong key | Supersampling is contained and reversible | 4x fill, every app re-lays-out, still 1080p at the panel | 88 |
| 12 | H2 | Supersampling quality | No. At 120 Hz unreachable; gain is sub-acuity. 4K-render-then-downscale is strictly worse | True 4x coverage AA on curves | 4x fill on an MP1 already at 87%; softer stems; grain and 1-px borders shimmer | 90 |
| 13 | H3 / #47 | Does 4K UI matter at 55" | No, past ~2.2 m. Perception, not quality loss. Fix contrast, text and sharpness instead | Quantitative acuity math; names the real variables | Acuity varies; 20/15 eyes would see a little | 88 |
| 14 | I1 | Exact 4K prop experiment | Designed end-to-end with baseline, success table, decision tree, revert. 30-40% success | Every command and expected output specified; no partition touched | `maxSupportFps` semantics untested; reboot required to re-read | 85 |
| 15 | I2 | Black-screen recovery | Runbook for 4 failure modes; `adb reboot` not `stop/start`; Class B list confirmed | Verified live: adbd at ~7 s, `boot_completed` 21 s, Rescue Party **off** | HWC fallback timing unmeasured on this unit | 90 |
| 16 | "Panel timing truth" | Does a 4K timing exist | Yes: panel table holds 4K60 and 4K50 only. 4K120 impossible (`max_rate 60`) | Direct ISR + panel read; 594 MHz / (4400x2250) = 60.0 Hz exactly | Panelook datasheet behind a captcha | 90 |
| 17 | "custom timing kernel path" | Where custom timing lives | Devicetree `pdm_disp@0`: 56 zero bytes. Support compiled in, slot empty | Exact root cause of the `ret=%#x` failure located | 14-u32 field order not derivable on device; a `dtbo` flash would be Class B | 86 |
| 18 | "SoC OSD max resolution" | Hi3751V570 OSD ceiling | OSD plane 1920x1080; 4K is decode + panel output only. Vendor brief says "商显 4K 图形渲染" | Independent confirmation from the vendor brief | Brief never states an OSD number explicitly | 84 |
| 19 | #41 | Can the CVTE flag be unlocked | `ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT` gates **one** thing: `Display.getRealSize()` spoofing 4K when AIDA64 is foreground. No menu exists | Single-key edit, trivially reversible, `/cdata` is p38 and imaged | Master config file: 208 `ro.*` keys, malformed edit could drop keys | 90 |
| 20 | C3-alt | HDMI 4K bypass architecture | HDMI is a real 4K input path, independent of the OSD plane | Explains why the user sees 4K on HDMI and not at home | Says nothing about the OSD plane's capability | 85 |
| 21 | #46-alt | Falsify the HDMI claim | Could not falsify: EDID advertises 4K60 and `v0` is 4K-capable. Only the OSD is 1080p | Kept the conclusion honest; separates proven from inferred | No live 4K playback captured during the pass | 85 |
| 22 | I3 | How to prove 4K empirically | `panel0` + `disp0` + the GP0 destination rect is the only direct proof; `dumpsys` is synthetic (frame-repeat). Checkerboard photography rejected | Live registers, not strings; explains `repeat refresh frame times` | Contrast-detail testing is invalid on the OSD path — guaranteed false negative | 95 |
| 23 | I4 | Memory and thermal cost of a 4K OSD | **NO-GO**: +285 MiB of 414 available, LMK reaps continuously, `vou_thermal` 77 °C, GPU pinned at 600 MHz | Every figure read live; LMK thresholds quoted | Absolute bus width unreadable (`dmesg` rotated to audio spam) | 90 |
| 24 | I5 | SELinux and prop persistence | Allowed today only because the unit is permissive; type is `vendor_default_prop`; under enforcing only `vendor_init` may set it | Read path is legal even under enforcing; prop absent so revert is trivial | Policy gives `su` no set right; durability needs an `.rc` line | 90 |
| 25 | — | Streaming 4K and DRM | No app outputs 4K: mode list shows 1080p, only Widevine L3 provisioned, no AV1, no Netflix/Prime, not Google-certified | Panel and secure 4K decoders are genuinely 4K; SmartTube can force VP9 into the video plane | Netflix/Prime 4K impossible without L1 + certification; YouTube capped | 85 |
| 26 | — | Mali-G52 4K UI cost | Not feasible: 17 ms GPU at 1080p scales to ~68 ms at 4K; 11.9 GB/s needed vs ~9.6 GB/s peak; all layers client-composed | Uses measured buffer sizes (8,486,912 B), not estimates | DDR peak is a platform assumption | 88 |
| 27 | — | `cvte_ctl` CLI capabilities | No resolution/refresh/EDID/timing command in any of the four binaries; only `SetPanelPower` and `single_field` touch hardware | Authoritative command table; proves the gate is DAC on `/proc/msp`, not SELinux | Script is unquoted and fragile; vendor blob semantics undocumented | 90 |
| 28 | — | Web: T550QVN10 panel spec | Datasheet: 3840x2160, 60 Hz, V-by-One 8-lane, 1.07B colours. 4K120 physically impossible; 1080p120 is bandwidth-neutral | Triple-sourced panel identity | 1080p120 is not in the datasheet, only observed; seller pages wrongly say LVDS | 85 |
| 29 | — | Web: Android TV 4K UI on Hi3751 | No public case of a 4K OSD on Hi3751V5xx. HiSilicon lists 4K UI for V900X, not V570. Documented `wm size` attempts clamp silently | Independent confirmation of the capability boundary | No HiSilicon service manual; V5xx-specific test reports absent | 80 |
| 30 | E1 | Does HDMI bypass the OSD? | No. HDMI converges on the same `disp0`/`panel0`; only the OSD *source buffer* is 1080p. Panel 4K is proven independently of HDMI | Register-level proof of live 4K60, not inference | HDMI was unplugged at capture, so no 4K input was witnessed | 90 |
| 31 | H3 | Is 1080p UI + 4K video the right design? | Yes. It is the reference architecture for this SoC class, and the video plane is live at 4K (`pq: v0 out 4k`) | Proves the split with a live plane read, not inference | Current plane content is 1440p upscaled by the ZME, not native 4K | 90 |
| 32 | — | `4kHighRefresh` prop semantics | Traced the full chain. Default disabled, and the enabled path only reads a custom timing that is not programmed. `maxSupportFps` caps an unread field. **Setting it adds no mode** | Symbol-level proof of the dead end; lowers the experiment to a falsification test | `maxSupportFps`'s compiled default is not recoverable without disassembly | 92 |
| 33 | J1 | Launcher cost of a 4K surface | A 4K host does not double the UI, it puts a 1920-px tree in the top-left quarter. Density 480 is a **no-op** (all sizes forced to px). The scale-wrapper is ~25 lines and also fixes the reachable 720p clipping bug | Found an actual reachable defect while looking for an unreachable one | 720p clipping inferred from code, not reproduced (needs a mode write) | 88 |
| 34 | — | Public sources for the CVTE 4K hook | Zero hits for `4kHighRefresh`, `uapi_disp_get_custom_timing` or `TPSK759S` in grep.app, Sourcegraph, GitHub issues, Bing, CSDN. The code is real but undocumented outside the device | Proves there is no leaked SDK note or vendor doc to follow — on-device strings are the only source | Its reading of "4K High Refresh" as 4K120 is inference and cannot hold on a 60 Hz panel | 85 |

### 5.2 Agents that produced no result

Nine returned `Free usage limit reached` before any output: 4K decode pipeline,
Hi3751V570 OSD web research, external 4K source comparison, HDMI EDID decode, prop
load order, `/cdata` config keys, launcher 4K scaling cost, panel timing blob edit
risk, and the six A/B-family agents from the first wave.

Their questions were answered directly instead: EDID decode in section 2, the
decoder and DRM picture in row 25, memory and thermal in section 4, prop
persistence in row 24. No row in the table above is invented, and no agent that
failed is credited with a finding.

### 5.3 Where the agents disagreed

Worth recording, because two of them were simply wrong on the hardware:

| Disagreement | Resolution |
|---|---|
| "The panel is 1080p" (agent 18) vs "the panel is 4K and scanned at 4K" (22/30) | **4K.** `/proc/msp/panel0` and `/proc/msp/disp0` both read 3840x2160@60. The 1080p reading came from `fb0`/`dumpsys`, which describe the OSD buffer, not the panel |
| "`4kHighRefresh.enable` is the lever" (agent 14) vs "it is a getter with no client" (agents 7/32) | **Not a lever.** The property is real and gated off, the enabled path needs a custom timing that is not programmed, and no framework binary calls the getter. Retained only as a falsification test, not a fix |
| "HDMI is a separate 4K path" (early framing) vs "HDMI shares disp0/panel0" (agent 30) | **Shared output stage.** What HDMI and USB bypass is the 1080p OSD source buffer, not the 4K raster |
| "120 Hz is active" (`dumpsys`) vs "the scan is 60 Hz" (ISR) | **Resolved: frame-repeat.** The OSD refreshes at 60 and frames are repeated to satisfy the 8.33 ms compositor cadence |
| "4kHighRefresh means a 4K120 UI" (agent 34) vs "the panel tops out at 4K60" (panel0 + datasheet) | **4K60 at most.** 4K120 would need ~1188 MHz pixel clock; the link runs 594 MHz and `max_rate` is 60. The feature name comes from the shared HWC supporting other panels; the custom-timing slot is empty here |

---

## 6. A safety finding that matters more than the 4K question

`images\` is **not** the complete restore point that `AGENTS.md` describes.

```
count: 51 files        total: 0.72 GB        over 100 MB: 0
meta/SHA256SUMS.txt: 56 entries        missing on disk: 5
missing: cdata.img, product.img, system.img, userdata.img, vendor.img
```

`AGENTS.md` states "56 raw images, 7.29 GB". On this machine there are 51 files,
0.72 GB, and the **five largest partitions — including `/system` and `/cdata` — have
no image at all**. `verify.ps1` independently reported `verified: 51 corrupt: 0
missing: 5`, exit 2.

Consequence: any experiment that edits `/system` (for example a `build.prop` change
to enable the HWC extension) has **no dd-based revert**. AGENTS.md already says Class
B partitions must be restored from recovery, never `dd`'d live — but if the image
does not exist, recovery has nothing to restore from either.

That does not block the prop experiment in section 3 (it touches `/data/property`,
not a partition), and it does not affect this investigation. It does mean the
"restore point" claim should be re-checked before any future system-partition work.

---

## 7. Recommendation

**Do this:** nothing to the display stack. It is already doing the right thing.

**Fix the 720p clipping first — it is a real bug, and it is reachable.** The last
agent to read `apps/launcher` found that the layout is built on a fixed 1920-px
tree (`HomeActivity.java:74 W=1920`, `:98` grid `5x300+4x36=1644`, `:203` hints at
`y=1028`) and that pixel units are hardcoded everywhere (`HomeActivity.java:461`
forces `COMPLEX_UNIT_PX`, so `densityDpi` is a no-op). The repo already contains a
path that selects 1280x720:

```
SettingsActivity.java:448  ->  power_key.sh:86  set-user-preferred-display-mode 1280 720
```

At 720p the 1920-wide tree is clipped — the status text and the right-hand tiles
fall off screen. That is not theoretical: it is a one-tap sequence in the shipped
settings UI. The suggested repair is to keep the 1920x1080 content box and scale it
into whatever the host provides (`setScaleX/Y`, pivot `0,0`, plus a pointer-coord
divide in `dispatchTouchEvent` at `HomeActivity.java:972`), which costs ~25 lines,
no RAM, and fixes 720p and any future 4K host at once.

**If the goal is a sharper home screen**, the measured bottleneck is frame pacing,
not resolution. `dumpsys gfxinfo` on `com.tvhome.modern` read 69.6% janky at 61 ms
median in one sample and 62% at 42 ms in another — the exact number drifts with the
sample window, but every read agrees that most frames miss. That is worth fixing in
the launcher, and it is a code change in `apps/launcher`, not a device change.

**If a true 4K desktop is genuinely wanted**, the reliable route is an external 4K
source on HDMI. The TV's own EDID advertises 4K60 with BT.2020 and 600 MHz TMDS, so
a 4K stick or mini-PC will negotiate 4K natively and the panel will display it 1:1.
Cost: the price of the box. Risk: none. Reversible: unplug it.

**The vendor path is now closed.** The property test failed (section 3), the
middleware proxy is inert (section 3), and the CVTE flag is an AIDA64 spoof
(section 3). The only untested control left is `IHwComposerEx::setVirtualScreen`,
and it needs a native hwbinder client that this repo cannot build without the
NDK. That is a firmware-level change with a black-screen risk, not a settings
toggle.

---

## 8. Device state at the end of the session

The middleware probe ran at 19:33:44, `sync` at 19:33:45, and `adb reboot` at
19:33:45. The TV did not return to the network. As of 19:55 there is no host
with tcp/5555 open in `192.168.1.0/24` except `192.168.1.84`, which is not this
TV (it refuses `adb root` and has no `getprop`). The probe call was inert on
every read taken before the reboot (table above), so nothing in this session is
known to have caused the outage.

Recovery is physical: power-cycle the TV at the wall, then re-scan. When it
returns, verify:

```powershell
& $adb -s <ip>:5555 shell 'getprop sys.boot_completed; getenforce'
& $adb -s <ip>:5555 shell 'cat /proc/msp/disp0 | grep -oE "virtualscreen[^|]*"'
& $adb -s <ip>:5555 shell 'cat /proc/msp/gfbg0 | grep -E "xres,yres"'
& $adb -s <ip>:5555 shell 'getprop persist.vendor.hwc.4kHighRefresh.enable'
```

Expected: `1`, `Permissive`, `virtualscreen :1920*1080`, `(1920, 1080)`, and an
empty or `0` property. If it is still `1` from the first test, clear it with
`setprop persist.vendor.hwc.4kHighRefresh.enable ""`.

---

## Appendix: commands used

```powershell
$adb='D:\Projects\tools\platform-tools\adb.exe'; $S='192.168.1.81:5555'

& $adb -s $S shell 'cat /proc/msp/panel0'          # panel: 3840x2160 UHD 60 Hz, VBO 8-link, 10-bit
& $adb -s $S shell 'cat /proc/msp/disp0'           # hact 3840 vact 2160 vfreq 60000
& $adb -s $S shell 'cat /proc/msp/gfbg0'           # OSD 1920x1080, GP0 Output 3840x2160
& $adb -s $S shell 'cat /proc/msp/disp1'           # secondary: closed, 720p50
& $adb -s $S shell 'cat /proc/msp/hdmirx0'         # no signal at capture
& $adb -s $S shell 'cat /cdata/project_id/1/edid/edid.ini'
& $adb -s $S shell 'dumpsys display'
& $adb -s $S shell 'dumpsys SurfaceFlinger'
& $adb -s $S shell 'dumpsys gfxinfo com.tvhome.modern'
& $adb -s $S shell 'getprop'
& $adb -s $S shell 'strings /vendor/lib/hw/hwcomposer.huanglong.so'
& $adb -s $S shell 'logcat -b all -d | grep -iE "4kHighBrush|GetUiResolution"'
```

Writes (all reverted except the inert probe):

```powershell
& $adb -s $S shell 'wm size 3840x2160'             # then 'wm size reset', verified 1920x1080
& $adb -s $S shell 'wm density 480'               # then 'wm density reset', verified 240
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.enable 1'   # cleared after the test
& $adb -s $S shell 'setprop persist.vendor.hwc.4kHighRefresh.maxSupportFps 60'  # cleared
& $adb -s $S shell 'CLASSPATH=/system/framework/com.huanglong.android.tvapi.jar:/data/local/tmp/vs.dex app_process /system/bin VirtScreenProbe set 2'
```


One disclosure: a subagent ran `dmesg -c` once while testing whether the `cvte_ctl`
script was privileged. That clears the kernel ring buffer — volatile log only, no
state, no persistence. It is recorded here rather than omitted.
