# Advanced Reboot

[![Release](https://img.shields.io/github/v/release/uniqueselect/Advanced-Reboot?color=FF453A&style=flat-square)](https://github.com/uniqueselect/Advanced-Reboot/releases)
[![Android](https://img.shields.io/badge/Android-4.4%E2%80%9317%2B%20(API%2019%E2%80%9337)-FF453A?style=flat-square)](https://developer.android.com)
[![Root](https://img.shields.io/badge/Root-KernelSU%20%7C%20APatch%20%7C%20Magisk-1f2937?style=flat-square)](https://github.com/uniqueselect/Advanced-Reboot)
[![Developer](https://img.shields.io/badge/By-Unique%20Select-111827?style=flat-square)](https://github.com/uniqueselect)

Offline-first Root Power Menu by **Unique Select** — an alternative to NyaReboot with a one-glance zero-scroll dark UI, bottom thumb-reach controls, and custom HEX theming.

---

> [!WARNING]
> **Not tested on physical hardware — use at your own risk.**
> Executes privileged root power commands (`svc power`, `setprop sys.powerctl`, `reboot`, `pkill`). Verify recovery/EDL/bootloader options before running; the developer assumes no liability for bootloops or data loss.

> [!TIP]
> **Branches & Release**
> * **`main`**: Documentation (`README.md` only).
> * **`1.0`**: Full v1.0 source, build script, and release binaries under `releases/v1.0/`.
> * **Download**: [Unique-Select-Advanced-Reboot-v1.0.apk](https://github.com/uniqueselect/Advanced-Reboot/releases/download/v1.0/Unique-Select-Advanced-Reboot-v1.0.apk) · [Source ZIP](https://github.com/uniqueselect/Advanced-Reboot/releases/download/v1.0/Unique-Select-Advanced-Reboot-v1.0-source.zip)

---

## Features

- **Power Grid**: Reboot, Shutdown, Recovery, Bootloader, Fastbootd, and Soft Reboot in one glance.
- **More Modes**: Safe Mode, Userspace Reboot (Android 11+), Download Mode, EDL (9008), Restart SystemUI, and Lock Screen.
- **Safety & Controls**: Confirmation toggle, optional `sync` storage flush before reboot, and live root status (`KernelSU` / `APatch` / `Magisk`).
- **Custom HEX Theme**: Power Scarlet (`#FF453A`) default with `#RRGGBB` HEX accent support.

## Specs & Build

| Item | Details |
| :--- | :--- |
| **Compatibility** | `minSdkVersion 19` (Android 4.4) → `targetSdkVersion 37` (Android 17+) |
| **Permissions** | Zero permissions required (100% offline, uses root `su`) |
| **Build (`1.0`)** | `bash tools/build-apk.sh` (`aapt2`, `d8`, `zipalign`, `apksigner`, SDK 37) |
