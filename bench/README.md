# bench\ — measurement lab for the Fulltech TV

Nothing here touches the TV by itself. The scripts in this folder only read state
and run timings over adb; every write is explicit and has a revert in `README.md`.

## Why

Claims like "faster" or "smoother" are only accepted with three runs and a median.
This folder holds the raw rows behind every such claim.

## File layout

```
bench\
  README.md     this file
  results.csv   append-only results, one row per measurement
  run-bench.ps1 (later) collects the suite over adb
  report.ps1    (later) median + delta table, read-only
```

## results.csv schema

```
date,tag,test,metric,value,unit,condition,notes
```

| Column | Meaning |
|---|---|
| `date` | ISO date of the run, `YYYY-MM-DD` |
| `tag` | short label for the configuration, e.g. `stock`, `hz120`, `aot-off` |
| `test` | `boot`, `launcher`, `youtube`, `jank`, `display`, `mem`, `thermal` |
| `metric` | `boot_ms`, `launch_ms`, `first_frame_ms`, `jank_pct`, `p95_frame_ms`, `hz`, `mem_available_mb`, `temp_c` |
| `value` | number, dot decimal separator |
| `unit` | `ms`, `%`, `Hz`, `MB`, `C` |
| `condition` | what was on screen / which app / which mode |
| `notes` | raw pair for deltas, or the revert id |

No spaces around commas. Append only; never rewrite an old row. A wrong row is
corrected by adding a new one and noting it.

## Test suite

1. **Boot** — `bootloop.ps1 -Count 3 -Tag <tag>`; median of `boot_ms`.
2. **Launcher cold start** — force-stop, `am start -W`, five times, median.
3. **YouTube start** — same method, plus `dumpsys gfxinfo` first frame.
4. **Jank** — `dumpsys gfxinfo <pkg> reset`, fixed scroll/D-pad script, read
   `Janky frames` and `95th percentile`.
5. **Display** — `dumpsys display`: active mode id, resolution, `vsyncRate`.
6. **Memory / thermals** — idle 60 s, `dumpsys meminfo`, `dumpsys thermalservice`.

## Display target: 4K at the highest refresh

The device pins the panel through a user preference, because
`ignore_app_preferred_refresh_rate_request=true` on this build:

```
adb shell dumpsys display | findstr /i "mSupportedModes mActiveModeId vsyncRate"
adb shell cmd display set-user-preferred-display-mode <w> <h> <hz>
```

Procedure: enumerate the modes, then pick 3840x2160 at the highest Hz the panel
lists. If no 4K mode exists, record that in `results.csv` (`test=display`) and use
1920x1080 at the highest listed Hz.

Measured 2026-11-30 (`dumpsys display`, display 0): **no 4K mode exists.** The
panel lists only `1280x720` and `1920x1080`, each at 20 / 30 / 60 / 120 Hz. The
highest real configuration is `1920x1080 @ 120`, and the TV is set to it.

Do not trust `mActiveModeId` alone: confirm `vsyncRate` from SurfaceFlinger.

## Running a comparison

1. Note the starting mode and `tag`.
2. Run the suite three times.
3. Append rows.
4. Change one thing, rerun, append rows with a new `tag`.
5. Compare medians; revert if the median regressed.
