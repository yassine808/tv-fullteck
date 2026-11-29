# Package audit — Fulltech TV-E6W (Android 15)

Source data: `pkg-audit2.csv` (84 packages parsed from `dumpsys package`), plus
`ps.txt`, `alarms.txt`, `jobs.txt`, `services.txt` for runtime evidence.

Every verdict below is backed by one of: component counts, boot receivers,
`INTERNET` permission, shared UID, runtime RSS, or a direct functional test.

## Counts

| Location | Packages |
|---|---|
| `/system` | 49 |
| `/vendor` | 10 |
| `/product` | 6 |
| APEX modules | 12 |
| `/data/app` (user) | 7 |
| **Total** | **84** |

## Tier 1 — inert, removed 2026-11-28 (`pm uninstall --user 0`, verified `installed=false` after reboot)

| Package | Evidence | Effect of removal |
|---|---|---|
| `com.google.android.feedback` | 1 activity, 1 service, `INTERNET`; Google bug-report/feedback client, never launched on this TV | "Send feedback" entry in Play Store stops working. Nothing else. |
| `com.cvte.license.at` | 0 activities, 0 receivers, 0 services; `DEBUGGABLE`; UID 1000 license-info menu | None. No component can be started. |
| `com.cvte.CleanupStub` | 0 components, stub APK | None. Placeholder package. |
| `com.android.cameraextensions` | 0 components; TV has no camera | None. Camera2 extension lookups return empty either way. |
| `com.android.providers.contactkeys` | 0 components; E2EE contact-key provider, TV has no contacts/Telecom use | None. |

Removal method: `pm uninstall --user 0 <pkg>` — reversible with
`pm install-existing <pkg>`, survives reboot (proven with Seraphic), and does
not touch the APK on `/system`.

## Tier 2 — removed 2026-11-28 (`pm uninstall --user 0`, verified after reboot)

| Package | Evidence | What is lost |
|---|---|---|
| `com.google.android.apps.restore` | 9 activities, 5 receivers, `INTERNET`; Google cloud-restore client used only during initial setup | **Removed.** "Restore your apps/settings" during a future factory reset. 0 running processes, 0 bound services at removal time. |
| `com.cvte.tv.steward` | 6 activities, 2 receivers, UID 1000, `LARGE_HEAP`, 0 MB RSS; "LiteTvAssistant" — activities for app management, deep clean, network test, plus `BOOT_COMPLETED` / `SCREEN_ON` receivers | **Removed.** The TV assistant screens (`cvte.intent.action.DEEP_CLEAN`, `NET_CHECK`, `APP_MANAGEMENT`). Verified that neither `com.cvte.tv.setting` nor `com.cvte.tv.launcher.haumea` references the package or those intents. |
| `com.cvte.tv.pictorial` | 4 activities, 13 receivers, 5 services, `INTERNET`; the screensaver, but also a full ad stack — `com.seraphic.ad.AdWebService`, `com.zeasn.ad.connector.ConnectorService`, `com.zeasn.ad.connector.access.ABService` (accessibility service), `com.zeasn.dynamic.plugin.CompanionService` | **Kept, but disarmed.** The four ad services are disabled at the component level (`pm disable`, persisted in `disabledComponents`), and its ad/tracking hosts are blocked in `/system/etc/hosts`. The clock/picture screensaver still works. The accessibility service was never enabled (`enabled_accessibility_services=null`). |
| `com.cvte.factory.at` / `com.cvte.factory.service` | UID 1000, factory test apps; vendor already sets both to `DISABLED_USER` at boot | Kept. Factory/service-mode test entry points. They cost nothing while disabled. |

## Tier 3 — keep (load-bearing)

### Android platform / APEX (23)
`android`, `com.android.systemui`, `com.android.providers.settings`,
`com.android.providers.tv`, `com.android.providers.downloads`,
`com.android.providers.media.module`, `com.android.permissioncontroller`,
`com.android.packageinstaller`, `com.android.intentresolver`,
`com.android.shell`, `com.android.keychain`, `com.android.certinstaller`,
`com.android.inputmethod.latin`, `com.android.inputdevices`,
`com.android.location.fused`, `com.android.networkstack`,
`com.android.networkstack.tethering`, `com.android.connectivity.resources`,
`com.android.wifi.resources`, `com.android.wifi.dialog`, `com.android.bluetooth`,
`com.android.nfc`, `com.android.webview`, `com.android.modulemetadata`,
`com.android.appsearch.apk`, `com.android.sdksandbox`,
`com.android.server.deviceconfig.resources`, `com.android.sharedstoragebackup`,
`com.android.soundpicker`, `com.android.proxyhandler`, `com.android.htmlviewer`,
`com.android.companiondevicemanager`, `com.android.ext.shared`,
`android.ext.shared`, 3 RRO overlays, `com.android.hotspot2.osulogin`.

### Google stack (8)
| Package | Why kept |
|---|---|
| `com.google.android.gms` | Core services; YouTube, Play Store, cast all depend on it (87 MB RSS). |
| `com.google.android.gsf` | Google account / services framework; sign-in breaks without it. |
| `com.android.vending` | Play Store — now protected by `playstore_guard`. |
| `com.google.android.youtube.tv` | Genuine YouTube TV 5.30.340. |
| `com.google.android.katniss` | Google TV search / voice; referenced by the vendor allow-list. |
| `com.google.android.partnersetup` | Partner provisioning (10 receivers); part of the standard Google set. |
| `com.google.android.onetimeinitializer` | Runs once, 1 receiver, no runtime cost. |
| `com.google.android.gms.location.history` | 0 components; GMS dependency stub. |
| `com.google.android.ext.shared` | Shared GMS library. |

### Vendor stack (24)
| Package | Why kept |
|---|---|
| `com.cvte.tv.launcher.haumea` | Home screen, all tiles (126 MB RSS). |
| `com.cvte.tv.api.impl` | TV API service (78 MB RSS); owns channel/input logic. |
| `com.cvte.tv.globalui` | Volume/OSD overlays (76 MB RSS). |
| `com.cvte.tv.ucservice` | Bound by launcher `TvAuthService` (61 MB RSS). |
| `com.screenshare.platform` | Cast card (`YZWW8M`/`YQWX8M`); also the boot state enforcer (67 MB RSS). |
| `com.cvte.dssshare.dlna` | DLNA casting (72 MB RSS). |
| `com.maxhub.screenshare.server.tv` | Screen-share server (107 MB RSS). |
| `com.cvte.tv.media` | Media player. |
| `com.cvte.tv.setting` / `com.cvte.settings` | Settings UI + provider. |
| `com.cvte.tv.provision` | Setup Wizard. |
| `com.cvte.tvservice` (CBD2) | Vendor TV service, 2 services. |
| `com.cvte.tv.focushelper` | Focus management for the launcher. |
| `com.cvte.tv.bluetoothguide` | Bluetooth remote pairing guide. |
| `com.zeasn.services.general` | Zeasn platform provider; disabling it broke the provider layer in testing. |
| `com.huanglong.imstandbyservice` | Standby/power handling (56 MB RSS). |
| `com.huanglong.imdfpservice` | `PERSISTENT`, UID 1000, 0 components — framework-linked, left alone. |
| `com.huanglong.miracast` | Miracast sink. |
| `com.vendor.vnaudiomanager` | Audio routing (60 MB RSS). |
| `com.cvte.industries` | `PERSISTENT` Stark Industries service (60 MB RSS); part of the store stack. |
| `com.stark.store` | App Store tile (173 MB RSS) — the single heaviest non-Google process. |
| `com.cvte.fac.menu` | Factory/service menu; needed for panel calibration access. |
| `com.example.user.myapplication` | **FallbackHome** (`HOME`/`TV_HOME`, priority −1000). Removing it breaks boot-to-home. |

### User apps (7)
`com.google.android.youtube.tv`, `com.google.android.apps.youtube.music`,
`com.spotify.tv.android`, `com.stremio.one`, `net.mbc.shahidTV`,
`com.cvte.tv.pictorial` (see Tier 2), `com.google.android.gms` (system-installed
but user-updated).

`com.seraphic.openinet.cvte` is already `installed=false` for user 0 (browser
removed earlier); the APK stays on `/system` for rollback.

## Ad surfaces found in the installed apps

### `com.cvte.tv.pictorial` (screensaver)

Decompiling the screensaver APK shows it is not just a clock: it bundles Seraphic,
Zeasn, Metax, Huawei Ads, SpringServe and Aniview ad SDKs plus a Zeasn
accessibility connector. Domains found in its dex/resources:

| Network | Hosts |
|---|---|
| Seraphic | `adserver.srafcloud.com`, `shortx.srafx.com` |
| Zeasn SSP | `ssp.zeasn.tv`, `ssp-acc.zeasn.tv`, `staticssp.zeasn.tv` |
| SystemAdSolution | `media.systemadsolution.net` |
| Metax | `data-ads.metaxplay.com`, `policy.metaxplay.tv`, `metaxsoft.com` |
| Huawei Ads | `on-euads-o.api.leiniao.com`, `hwads-o.api.leiniao.com`, `hwads-t.api.my7v.com` |
| SpringServe | `tiles.springserve.com`, `tv.springserve.com` |
| Aniview | `track1.aniview.com`, `aniview.com` |
| Sensors | `manual.sensorsdata.cn` |
| Launcher (`com.cvte.kit.leiniao`, Huawei Ads SSP) | `euads-o.api.leiniao.com` |
| Zeasn provider | `tv.ads.spotx.tv` |
| maxhub screenshare | `ads.aralego.com` |

All of them are mapped to `127.0.0.1` in `/system/etc/hosts` (23 blocked hosts,
39 lines: 20 ad/SSP endpoints + 3 launcher update sources). Google ad hosts are
deliberately untouched so YouTube and Play Store behave exactly as before. The
four ad *services* inside `com.cvte.tv.pictorial` are additionally disabled at
the component level (`pm disable`, persisted in `disabledComponents` across
reboots), so they never start at all.
The screensaver activity still starts and renders (`Displayed ... +929 ms`, no
crash), and the accessibility service was never enabled
(`settings get secure enabled_accessibility_services` → `null`).

## Conclusion

The install is not bloated in the usual sense: 7 packages were unused and are
now removed (5 inert + 2 judgement calls), and the ad stack is disarmed at two
layers. The remaining ~76 are either Android platform components or vendor
services that other processes bind to at runtime — the RSS table shows the
weight sits in the vendor stack (launcher, Stark, cast, API service), not in
removable apps. Removing the seven frees a few MB of storage and nothing
measurable in RAM; the honest win is fewer background components and fewer
wake-up paths, not a faster TV.

The measurable win in this pass is network-side: the screensaver's ad stack and
the launcher's Leiniao kit are dead while every UI still works.

## Related: Play Store was being disabled by the vendor

`com.android.vending` was repeatedly set to `DISABLED_USER` (`enabled=3`,
`enabledCaller="android"`, i.e. from inside `system_server`) with no UI hint.
Observed once ~3.5 min after boot, absent on the following boot, so it is not a
plain boot policy. Fixed with an init service that watches the package and
re-enables it:

- `/system/bin/playstore_guard.sh`
- `/system/etc/init/playstore_guard.rc`

Revert: delete both files and reboot.
