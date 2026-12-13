# ERIS_AOD // REV 1 — Unihertz Titan Slim (Kali NetHunter + Flipper Zero + ERIS_RFID)

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**ERIS_AOD** (*Electronic Recon & Intrusion System - Apple of Discord*) is a dual-edition cyberdeck platform engineered for the **Unihertz Titan Slim** (`titan_slim_20220812` / `gargoyle_slim`) running **Gargoyle LineageOS 20 (Android 13)**:

- **Hardware Target:** MediaTek MT6771 (`arm64-v8a`), `4.14.186-gd5b54dace-dirty` kernel, `768×1280` LCD @ `320 DPI` (`384×640 dp`), physical QWERTY (`aw9523-key.kl` / `mtk-kpd.kl`), capacitive keyboard scroll, `Fn` (`PROG_RED`) + Red Side Key (`PROG_GREEN`), USB-C OTG, **13.56 MHz NFC**, and built-in **IR Blaster**.
- **Pixel-Exact Flipper OLED Mirror:** Flipper Zero's `128×64` OLED streams onto the Titan Slim's `768px`-wide screen at **exact 6× integer scaling (`768 / 128 = 6.0`)**.

---

## Two Editions (`dist/`)

### Version 1 — Homescreen Launcher (`dist/ERIS_AOD-Launcher-REV1.apk`)
Standalone Android 13 home launcher (`com.erisaod.deck.launcher`) that installs directly over any LineageOS 20 Titan Slim without flashing partitions.
- **6 Tactical Workspaces:** `DECK` (Home/Telemetry), `KALI` (NetHunter Chroot, `384×640` portrait KeX, `deck-bt`, USB HID Keyboard Macros, inline console), `FZ` (BLE GATT + userspace USB-OTG CDC-ACM Protobuf RPC, live 128×64 OLED mirror + physical QWERTY D-pad, App Launcher, SD Card Browser, GPIO/5V OTG, USB CLI), `RFID` (Native `ERIS_RFID` UHPPOTE UT0311-L0x access-control console, Virtual UT0311-L04 simulator, Wiegand-26/34 & `.rfid` codec, Titan Slim 13.56 MHz NFC tag capture, USB-C `UHP1` Dual-CDC relay, and 1-tap `uhppoted.fap` deploy/launch), `BRDG` (Localhost `127.0.0.1:4242` Kali ↔ Flipper TCP relay, SD-to-Kali sync, Titan Slim onboard IR Blaster playing Flipper `.ir` files), and `APPS` (QWERTY-searchable app drawer + `Alt+<Key>` speed-dial).
- **No `cdc-acm.ko` required for Flipper USB-OTG:** Uses Android `UsbManager` userspace CDC-ACM bulk transfers (`VID 0x0483`, `PID 0x5740`) directly, plus native BLE GATT Serial Service (`8fe5b3d5-2e7f-4a98-2a48-7acc60fe0000`).

### Version 2 — Full OS Replacement (`os-edition/` & `dist/ERIS_AOD-OS-REV1.zip`)
Transforms Gargoyle LineageOS 20 on the Titan Slim into the dedicated **ERIS_AOD OS**:
- **Privileged System Shell (`dist/ERIS_AOD-OS-Shell-REV1.apk`, `com.erisaod.deck.os`):** Installed in `/system/priv-app/ErisAodOS/` with `privapp-permissions`, completely replaces stock LineageOS **Trebuchet**, and adds the exclusive 7th **`OS` Control Center** tab:
  - USB-C ConfigFS Gadget Switcher (`ADB`, `HID+ADB`, `HID Only`, `Mass Storage`, `RNDIS Ethernet`, `MTP+ADB`)
  - `4.14.186` `.ko` Kernel Module Loader/Unloader (`cdc-acm.ko`, `usbserial.ko`, `hci_vhci.ko`, `mac80211.ko`, `ath9k_htc.ko`, `rt2800usb.ko`, `mt7601u.ko`, `rtl8187.ko`, `can.ko`, `vcan.ko`)
  - Hardware Ergonomics Switcher: Display DPI (`280`/`320`/`360`) + Physical Keyboard Layout (`Daily QWERTY` vs `Linux Deck: Sym=Ctrl / Red=Esc`)
  - Radio Kill Switches, Sole-Home Enforcement, Phantom Process Killer Disabler, Power/Bootloader/Fastbootd Matrix, and Boot Log Viewer (`/mnt/nethunter/logs/eris_aod_boot.log`).
- **3 Deployment Paths:**
  1. **Unified Magisk OS-Conversion ZIP (Ready to flash):** `dist/ERIS_AOD-OS-REV1.zip` — merges all `gargoyle-titan-slim-fixes` (AT&T LTE/IMS TCPMSS, MediaTek BT Audio HAL, USB-C audio, Google Calendar/Contacts permissions, fixed `aw9523-key.kl`/`mtk-kpd.kl`) + replaces Trebuchet + embeds `ErisAodOS.apk`, `flipperctl.py`, `uhppote_bridge.py`, ConfigFS USB HID, and NetHunter mounting.
  2. **Standalone Flashable `ERIS_AOD-super-REV1.img` Builder:** `os-edition/system-image-builder/build_eris_aod_super.sh` — injects `ERIS_AOD OS` directly into `gargoyle_slim_bgN.img` and repacks via `mksuper.py -no-product`.
  3. **AOSP / LineageOS 20 Source Device Overlay:** `os-edition/device-overlay/` — drop-in `device/unihertz/eris_aod_slim` makefile & framework overlay extending `device_unihertz_gargoyle`.

---

## Integrated `ERIS_RFID` (UHPPOTE UT0311-L0x Access Control Suite)

Ported natively from [`exultia-tech/eris_rfid`](https://github.com/exultia-tech/eris_rfid) directly into `ERIS_AOD`:

- **Runs 100% Natively on Titan Slim (`com.erisaod.deck.rfid` + `RFID` tab):**
  - **Full 34-command UHPPOTE 64-byte UDP/60000 Protocol Codec (`UhppoteProtocol.kt`):** Controller discovery (`255.255.255.255:60000`), status polling, remote door open, door mode/delay control, clock sync, IP/listener config, card CRUD (get/put/delete/delete-all/count), events + live UDP/60001 event listener (including v6.62 `0x19` SOM push packets), time profiles, task list, anti-passback, first-card, passcode, special events, and factory reset.
  - **Built-in Virtual UT0311-L04 Simulator (`VirtualUhppoteSimulator.kt`):** Offline 4-door access-control controller simulator for zero-hardware desk testing.
  - **RFID / Wiegand-26/34 Codec (`RfidWiegandCodec.kt`):** Even/odd Wiegand-26 & Wiegand-34 parity encode/decode, `W26 Raw24` / `W26 FC*100k` / `W34 32-bit` conversions, Flipper `.rfid` parser & H10301/EM4100 file generator.
  - **Onboard 13.56 MHz NFC Capture (`MainActivity.kt`):** Tap ISO-14443A/B/F/V badges directly to the back of the Titan Slim to decode UIDs into UHPPOTE card numbers.
  - **Native USB-C `UHP1` Dual-CDC Relay (`Uhp1BridgeRelay.kt`):** Replaces a laptop running `usb_udp_bridge.py` — plug Flipper Zero into Titan Slim USB-C and relay `uhppoted.fap` packets over Wi-Fi/LTE or into the built-in virtual simulator.
  - **Bundled `uhppoted.fap` & Kali CLI (`assets/uhppoted.fap`, `flipper-bridge/uhppote_bridge.py`):** 1-tap deploy to Flipper `/ext/apps/GPIO/uhppoted.fap` + remote RPC launch, Flipper `.rfid` pull/push/emulate, plus `uhppote-bridge` installed in Kali chroot (`/usr/local/bin/uhppote-bridge`).
- **Delegated to Flipper Zero (`uhppoted.fap`):** Bare-metal 125 kHz LF-RFID coil radio, 5 V open-drain Wiegand D0/D1 GPIO ISR/TX, SPI W5500/ENC28J60 Ethernet drivers, and ESP32-S2 UART firmware (handled by the Flipper when `uhppoted.fap` is launched from `ERIS_AOD`).

---

## Physical Keyboard Shortcuts (Titan Slim)

| Physical Key | Action |
| :--- | :--- |
| **`Fn` (`PROG_RED`, scancode 183)** or **`Ctrl+K`** | Open/close fuzzy Command Palette (Apps + Kali + Flipper + ERIS_RFID + OS) |
| **Red Side Key (`PROG_GREEN`, scancode 249)** | Quick toggle between `FZ` workspace and `DECK` |
| **`1` – `6`** (`1` – `7` in OS Edition) on `DECK` | Jump directly to workspace tab (`4` = `RFID`) |
| **`Alt + T / N / K / M / F / S / B / P`** | BlackBerry-style speed-dial (NH Terminal, NetHunter, KeX, Magisk, Flipper, Settings, Browser, Phone) |
| **`W/A/S/D` or Arrows + `Enter`/`Space` + `Del`/`Esc`** | Direct Flipper Zero D-Pad / OK / Back control while OLED stream is active |

---

## Building & Deploying

### Rebuild Both Editions & Run All Tests (WSL Ubuntu 24.04)
```bash
wsl -d Ubuntu-24.04 -- bash /mnt/z/Antigravity/scratch/ERIS_AOD/build-tools/build_all.sh
```

### Deploy Version 1 (Homescreen Launcher Only)
```powershell
powershell -ExecutionPolicy Bypass -File Z:\Antigravity\scratch\ERIS_AOD\os-edition\scripts\1_install_eris_aod_launcher.ps1
```

### Deploy Version 2 (Full OS Replacement via Magisk)
```powershell
# OS shell + fixes + ConfigFS HID + Flipper bridge:
powershell -ExecutionPolicy Bypass -File Z:\Antigravity\scratch\ERIS_AOD\os-edition\scripts\2_install_eris_aod_os_magisk.ps1

# Add -ProvisionKaliChroot to also stream the 3.4 GB Kali ARM64 rootfs from titan-nethunter-cyberdeck:
powershell -ExecutionPolicy Bypass -File Z:\Antigravity\scratch\ERIS_AOD\os-edition\scripts\2_install_eris_aod_os_magisk.ps1 -ProvisionKaliChroot
```

### Build & Flash Standalone `ERIS_AOD-super-REV1.img` (Optional)
```bash
wsl -d Ubuntu-24.04 -u root -- bash /mnt/z/Antigravity/scratch/ERIS_AOD/os-edition/system-image-builder/build_eris_aod_super.sh
```
```powershell
powershell -ExecutionPolicy Bypass -File Z:\Antigravity\scratch\ERIS_AOD\os-edition\scripts\3_flash_eris_aod_super.ps1
```

---

## Author & Attribution

Created by **William Strika / Exultia Technologies, PBC.**  
Repository: <https://github.com/exultia-tech/eris_aod>

See [`NOTICE`](NOTICE) for full attribution details and third-party upstream acknowledgments.

## License

Copyright (C) 2026 **William Strika / Exultia Technologies, PBC.**

This project is open-source software licensed under the **GNU General Public License v3.0 (GPL-3.0-or-later)**. You may use, study, share, and modify this software under the terms of the GPLv3 — derivative works must remain licensed under the GNU GPLv3 and retain all copyright and attribution notices. See [`LICENSE`](LICENSE) for the full license text.
