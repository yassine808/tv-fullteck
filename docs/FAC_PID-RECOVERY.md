# FAC_PID-RECOVERY.md - factory reset from a USB stick, no remote, no console

Found 2026-12-01 while the TV was frozen at the fullteck logo after the
`setVirtScreen(0,2)` (3840x2160) probe + reboot. Everything below was read from
`images\sbl.img` (u-boot, ARM, base `0x10C00000`) and the recovery binary inside
`images\recovery.img` (ELF32 at file offset `0x1E79204`). Not yet run on the TV.

## Why baseparam

`vendor.img` -> `MwDispCtrl::SetVirtualScreenhw` imports `uapi_pdm_update_disp_param`.
PDM writes the `baseparam` partition, which holds `BASE_KEY_VIRSCW` / `BASE_KEY_VIRSCH`
(backup `images\baseparam.img`: `0x780` / `0x438` = 1920x1080, three copies).
So the 4K call most likely persisted 3840x2160 there. Unproven: the TV cannot be read.

## The chain

| Step | Where | What |
|---|---|---|
| 1 | u-boot cmd `cvte_uboot_parse_udish_file` (`0x10C5911C` -> `0x10C59018`), run first by `0x10C89938` | Reads `FAC_PID.cvt` from a FAT32 stick. Line `idx:N` (`cvte_parse_pid_index`, `0x10C9786C`), N in 1..100 -> writes atcfg `IDX_SYS_PROJECT_ID` = N (`0x10C99BE0(1,N)`). Skipped on a hot boot (`*0xF8408AB4 == 0x5A5AA5A5`) |
| 2 | u-boot cmd `cvte_uboot_parse_project_id` (`0x10C8678C` -> `0x10C86590`), run second | Reads `/cdata/project_id/project_id.ini` (`pid_total=1`, `default_index=1`). N > `pid_total` -> "bigger than pid_total" -> pid reset to `default_index` (1), `setenv cvte_pid_changed 1`, `saveenv` |
| 3 | boot-type check `0x10C5A38C` | `cvte_pid_changed == "1"` -> "pid change, custom recovery mode." -> `0x10C5A0D0` writes misc BCB `boot-recovery` / `recovery\n--wipe_data\n`, sets `cvte_pid_changed 0`, `saveenv` |
| 4 | recovery `start_recovery` (`0xBDF3C`, `0xBC08A`) | `--wipe_data` -> `wipe_data()` (`0xC9A3C`); on success -> reset `/baseparam` (`0xD4338`, `roots.cpp`) -> "start_recovery reset baseparam successed!" |

`idx:2` is chosen because it is out of range: the project id ends back at 1
(`default_index`), so no panel/project config changes. `idx:1` would not trigger
(no change).

## Procedure

1. FAT32 stick on an **MBR** partition table, root file `FAC_PID.cvt`, content
   `idx:2` + CRLF (7 bytes). u-boot here has only the DOS partition driver (`MBR
   sector signature`, no `EFI PART` string): a GPT stick is invisible, and Windows
   `Format-Volume` keeps GPT. First attempt (GPT) did nothing. Make it with
   `diskpart`: `clean`, `convert mbr`, `create partition primary`,
   `format fs=fat32 quick`.
2. TV unplugged at the wall (cold boot; a hot boot skips step 1).
3. Insert stick, plug power in.
4. Remove the stick after ~30 s. The file is read only at bootloader start; left
   in, every boot repeats the factory reset.
5. Wait up to 10 min for recovery to wipe and reboot.

## Cost

`/data` and `/cache` are wiped (all apps, accounts, settings). `baseparam` goes
back to defaults. Backups: `images\userdata.img`, `images\baseparam.img`.

## Rejected routes (same session)

- Recovery `update.zip` from USB: verified against `otacerts.zip` = Huanglong
  key (`O=Huanglong, CN=Ubuntu`, SHA-1 `4C:BE:8B:97:...:9D:15`), not AOSP testkey.
- u-boot AT-over-Ethernet (`0x10C95368`): UDP handler exists, but its command
  table (`0x10D51D64`, 10 x `0x25C`) is never populated -> every command "not found".
