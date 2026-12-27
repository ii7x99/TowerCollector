<div align="center">

# Toctor

**Automatic, hands-off cell tower collector for Android and OpenCelliD**

[![Platform](https://img.shields.io/badge/platform-Android-D4AF37?style=flat-square&labelColor=141414&logo=android&logoColor=D4AF37)](#build--install)
[![Build](https://img.shields.io/badge/build-JDK%2021%20%7C%20no%20Android%20Studio-D4AF37?style=flat-square&labelColor=141414)](#build--install)
[![Upstream](https://img.shields.io/badge/fork%20of-zamojski%2FTowerCollector-D4AF37?style=flat-square&labelColor=141414&logo=github&logoColor=white)](https://github.com/zamojski/TowerCollector)
[![Database](https://img.shields.io/badge/database-OpenCelliD-D4AF37?style=flat-square&labelColor=141414)](#opencellid-key-guidance)
[![Maps](https://img.shields.io/badge/maps-OSM%20%2F%20osmdroid-D4AF37?style=flat-square&labelColor=141414&logo=openstreetmap&logoColor=white)](#core-collection)

[Overview](#overview) · [Features](#core-collection) · [What's New](#whats-new-in-toctor) · [OpenCelliD Keys](#opencellid-key-guidance) · [Permissions](#permissions-overview) · [Build & Install](#build--install)

</div>

---

## Overview

**Toctor** is an Android app for crowdsourced cellular network mapping. It is a fork of the open-source [TowerCollector](https://github.com/zamojski/TowerCollector) by zamojski, reworked for automatic, hands-off collection and contribution to [OpenCelliD](https://opencellid.org/).

Drive or walk with your phone in a pocket or on the dashboard: Toctor logs the mobile cells your device sees—across **2G/GSM**, **3G/UMTS**, **4G/LTE**, and **5G/NR**—along with GPS position, signal strength, and timing, then uploads new measurements in the background once auto-upload is turned on.

---

## Core Collection

- **Multi-generation logging:** Records serving and neighbour cells with location, signal strength (`dBm`, plus `RSRP`/`RSRQ` on LTE), network type, and timestamp.
- **Persistent background service:** Runs as an Android foreground service with a live status notification so collection continues reliably with the screen off.
- **Built-in map:** Plots your measurements on OpenStreetMap tiles via `osmdroid`.
- **Portable exports:** Export collected data to CSV, GPX, KML, or JSON.
- **OpenCelliD upload:** Submit measurements using either your own personal API key or the built-in shared key.
- **Other upload targets:** Optional uploads to [BeaconDB](https://beacondb.net/) and [@t0stbrot](https://t0stbrot.net/).

---

## What's New in Toctor

### Automation & Car Mode
- **Automatic background uploads** (off by default)
  - Uploads new cells while collection keeps running—no need to stop the service first.
  - Upload interval from 5 minutes to 2 hours, optional **Wi-Fi-only** mode, and a final upload triggered when you stop collecting.
  - Concurrency guard prevents the same cells from being uploaded twice at the same time.
- **Automatic car collection** (off by default)
  - Starts a collection session when your phone connects to your car's Bluetooth.
  - Stops roughly **1 minute** after disconnect so brief Bluetooth drops do not split or end a drive.
  - Only stops sessions that the car trigger itself started (manual sessions stay untouched).

### Gap Map & Smart Sampling
- **Gap map (OpenCelliD coverage)**
  - Downloads OpenCelliD's known cells for the countries you collect in.
  - Draws coverage circles coloured by network type, with cells you have seen that OpenCelliD lacks marked as **red dots**.
  - Includes an on-map legend so blank areas immediately show where new drives are most valuable.
- **Smart sampling**
  - Captures denser readings (~**20 m**) near cells new to OpenCelliD and sparser readings (~**100 m**) near well-known ones; everything else uses the standard 50 m.
  - Filters out GPS drift while parked.
  - Forces a reading whenever the serving cell changes.
- **New-cell alerts**
  - Vibrates when you reach a cell OpenCelliD does not yet have, and tracks a live **"new cells this session"** counter.

### Quality & Reliability
- **Selectable GPS accuracy threshold:** Choose between **15 m**, **25 m**, **40 m**, or **60 m** depending on your terrain and mount.
- **Network-mode reminder:** Nudges you to switch between 2G, 3G, 4G, and 5G so cells on other radio generations get mapped too.
- **Health check / watchdog:** Warns proactively when a condition would quietly break collection:
  - Missing or revoked location permission
  - Background location turned off
  - GPS / Location services disabled
  - Notifications disabled
  - Battery optimisation re-enabled by the system
  - Missing upload key
  - Pending uploads falling behind

### Data, Backups & Insights
- **Automatic daily CSV backups** (off by default): Saves a daily CSV snapshot to the app's files folder (rotating to keep the **last 5**), plus a manual **Back up now** action.
- **Trip log:** Records each drive as a session with date, duration, distance, point count, new cells, operators, and network mix.
- **Insights (Stats):**
  - Per-operator breakdown (unique cells and total measurements).
  - Per-network-type breakdown.
  - Signal strength summary.
  - **Signal-vs-distance-from-tower** profile and scatter chart, with CSV export of the distance/signal pairs for external analysis.

### Privacy & Design
- **Optional PIN lock:** Prevents others sharing the phone from opening the app or modifying your data.
- **Toctor visual identity:** Gold-on-dark antelope-horns logo, updated adaptive app icon, and gold accent styling across light and dark themes.
- **Redesigned Live screen:** Status card with a prominent Start/Stop control, dense monospace serving-cell panel, and a background-status strip.
- **Restyled Map & Stats:** Gold section headers, round gold-ringed map controls, and a clearer on-map legend.

---

## OpenCelliD Key Guidance

Toctor supports both the **built-in shared key** and your **own personal OpenCelliD API key**. If you plan to use the gap map, smart sampling, or new-cell alerts, use a personal key.

| Capability | Shared Key (built-in) | Personal OpenCelliD Key |
| :--- | :---: | :---: |
| Upload collected measurements | Yes | Yes |
| Download OpenCelliD country cell database | No | **Yes** |
| Gap map (known vs. missing cells) | No | **Yes** |
| Smart sampling (~20 m new / ~100 m known) | No | **Yes** |
| New-cell alerts & session counter | No | **Yes** |
| Personal quota isolation | Shared pool | Your own account |

### Setting up a personal key

1. Create a free account at [OpenCelliD](https://opencellid.org/) and generate an API access token in your dashboard.
2. Open Toctor's settings and paste the token into the OpenCelliD API key field.
3. Download the OpenCelliD cell database for the countries you collect in (best done on Wi-Fi).
4. Once downloaded, the gap map, smart sampling intervals, and new-cell alerts start using it; each can be switched off in settings.

> **Security & limits:** Never commit your personal OpenCelliD token to a public repository or include it in screenshots. OpenCelliD database downloads are generally subject to account rate limits or daily quotas, so avoid re-downloading the full country file more often than needed.

---

## Permissions Overview

Because Android restricts background location, radio state, and Bluetooth access, Toctor relies on the following permissions and system settings to work hands-off. The built-in **watchdog** checks location, notification, and battery settings when you open the app and every 12 hours in the background.

| Permission / Setting | Why Toctor Needs It | Requirement |
| :--- | :--- | :--- |
| **Precise location** (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`) | Ties every cell measurement to GPS coordinates and enforces your chosen accuracy limit (15–60 m). | Required |
| **Background location** (`ACCESS_BACKGROUND_LOCATION`) | Keeps logging while the screen is off, in your pocket, or behind a navigation app. | Required for background collection |
| **Phone / radio state** (`READ_PHONE_STATE`) | Reads serving/neighbour cell metadata, network type, and signal metrics. | Required |
| **Foreground service** (`FOREGROUND_SERVICE` / location type) | Keeps the collector service alive during drives without being killed immediately. | Required |
| **Notifications** (`POST_NOTIFICATIONS`, Android 13+) | Displays the live collection notification, new-cell counter, and watchdog health warnings. | Strongly recommended |
| **Nearby devices / Bluetooth** (`BLUETOOTH_CONNECT`, Android 12+) | Detects connection and disconnection from your car's Bluetooth for auto-start/stop. | Required for car mode only |
| **Internet & network state** (`INTERNET`, `ACCESS_NETWORK_STATE`) | Uploads data to OpenCelliD, downloads country coverage databases, checks Wi-Fi-only rules, and fetches OSM map tiles. | Required for upload & map tiles |
| **Vibration** (`VIBRATE`) | Buzzes when you encounter a cell missing from OpenCelliD. | Optional (alerts) |
| **Unrestricted battery usage** (system setting, changed by hand) | Stops aggressive power saving from pausing background collection and uploads mid-drive. | Strongly recommended |

*Note: Exact permission prompts vary slightly by Android version and device manufacturer.*

---

## Build & Install

Toctor includes a self-contained build script that automatically downloads a portable **JDK 21** and the **Android SDK**—**no Android Studio required**.

### macOS (one-click)
Double-click **`Build APK.command`** in the repository root. The result is `TowerCollector-dev.apk` in the same folder.

### Command line (macOS / Linux)
```bash
chmod +x build-apk.sh
./build-apk.sh
```

### Side-by-side testing
The debug build installs with a **`.dev` application ID**, so it sits alongside the official TowerCollector app without replacing it or clashing with its data.

---

## Data, Backups & Privacy

- **Local backups:** When enabled, daily CSV backups are stored in the app's files directory (keeping the 5 most recent), alongside an on-demand **Back up now** button. Note that this folder is deleted when you uninstall the app—copy important backups off-device before resetting or reinstalling.
- **Trip & stats exports:** Individual distance/signal pairs from the Insights scatter chart can be exported as CSV for spreadsheet or RF analysis.
- **PIN lock:** Enable the optional PIN lock in settings to keep the app restricted on a shared device. There is no PIN recovery: a forgotten PIN means clearing the app's storage, which deletes its data.

---

## Notes & Known Caveats

- **OpenCelliD download prerequisite:** The gap map, smart sampling, and new-cell alerts rely on the local OpenCelliD country cell download (which requires your own API key).
- **Aggressive OEM battery savers:** Some phone manufacturers re-enable battery restrictions after OS updates or inactivity. If a drive fails to start automatically, check that battery usage is still set to Unrestricted.

---

## Credits & Licence

- **Upstream project:** Forked from [TowerCollector](https://github.com/zamojski/TowerCollector) by zamojski.
- **Data & mapping:** [OpenCelliD](https://opencellid.org/) and [OpenStreetMap](https://www.openstreetmap.org/) via [osmdroid](https://github.com/osmdroid/osmdroid).
- **Licence:** [Mozilla Public License 2.0](LICENSE.txt), the same as upstream.
