# Block Tracker — Complete Visual Tutorial

A step-by-step guide with screenshots covering every feature in **Block Tracker** (Android App & iOS WebApp).

---

## Quick Jump

1. [Home Dashboard, Exam Countdown & Today's Focus](#1-home-dashboard-exam-countdown--todays-focus)
2. [Import Schedules & Google Sheets Auto-Sync](#2-import-schedules--google-sheets-auto-sync)
3. [Subjects, Status Tracking, High-Yield Flagging & Bulk Actions](#3-subjects-status-tracking-high-yield-flagging--bulk-actions)
4. [Lecture Detail, Personal Notes & Built-In Pomodoro Timer](#4-lecture-detail-personal-notes--built-in-pomodoro-timer)
5. [Unified Study Material Library & In-App Viewers](#5-unified-study-material-library--in-app-viewers)
6. [Progress Analytics, Study Pace, Dark Mode & Arabic UI (EN / AR)](#6-progress-analytics-study-pace-dark-mode--arabic-ui-en--ar)
7. [Android Home Screen Widget](#7-android-home-screen-widget)
8. [Global Search, Offline Backup & Installing on iPhone (iOS)](#8-global-search-offline-backup--installing-on-iphone-ios)

---

## 1. Home Dashboard, Exam Countdown & Today's Focus

<p align="center">
  <img src="previews/01_home_focus.jpg" alt="Home & Today's Focus" width="320" />
</p>

The Home screen gives you a clean, clutter-free overview of your entire block without crowding you with long lecture lists:

- **Exam Countdown Hero Card**: Tap the dark teal banner at the top to set your **Exam Title** (e.g., *Block 2 Exam*) and **Exam Date**. It automatically counts down the days left and powers your daily study pace targets.
- **Overall Progress Card**: Shows your live completion percentage and a dual-tone progress bar separating **Studied** (teal) and **Revised** (emerald), plus exact counts of *left*, *studied*, and *revised* lectures. Tap the card to jump straight to the full **Progress** dashboard.
- **Today's Focus**: Automatically picks the **3 highest-priority lectures** for you to study right now, in smart priority order:
  1. **Flagged** (amber pill) — high-yield lectures you flagged that aren't revised yet.
  2. **Next up** (teal pill) — earliest unstudied lectures from your least-done subjects.
  3. **Revise** (green pill) — studied lectures ready for a revision pass.
  Tap any row to open that lecture immediately.
- **Quick Actions**: Tap **Import Sheet** to load a spreadsheet file, **Add Lecture** (or the floating **`+`** button) to add a lecture manually, or the **`i`** info button to view supported spreadsheet columns.

---

## 2. Import Schedules & Google Sheets Auto-Sync

<p align="center">
  <img src="previews/02_google_drive_sync.jpg" alt="Google Sheets Auto-Sync" width="320" />
</p>

Never type 70+ lectures by hand—import your block guide in seconds or keep it synced live from Google Sheets:

### Option A — Import a Local File
1. Tap **Import Sheet** on the Home screen.
2. Choose any **`.xlsx`**, **`.xls`**, **`.ods`**, **`.csv`**, or exported Google Sheets **`.html` / `.zip`** file.
3. Columns (`Subject`, `Lecture Name`, `Week`, `Day`, `Type`, `Material / Links`) are detected automatically—even if your sheet has title banners or summary tables at the top.
4. Multi-link cells (separated by `+` or new lines) and **Google Drive PDF Smart Chips** are imported as separate clickable links attached to the right lecture.

### Option B — Google Sheets Auto-Sync
1. In Google Sheets, tap **Share → Anyone with the link (Viewer)** and copy the link.
2. On the Home screen, tap **Connect** on the **Google Sheets Auto-Sync** card, paste the link, and turn on **Auto-sync when opening app**.
3. Tap **Sync** anytime to pull updates.

> **Your personal work is always safe:** Syncing updates lecture names, weeks, and sheet links automatically **without ever overwriting** your study status, personal notes, high-yield flags, or files you attached yourself.

---

## 3. Subjects, Status Tracking, High-Yield Flagging & Bulk Actions

<p align="center">
  <img src="previews/06_subjects_flagging.jpg" alt="Subjects & High-Yield Flags" width="320" />
</p>

All your lectures are cleanly organized inside the **Subjects** tab:

- **Color-Coded Subjects**: Every subject gets a distinct color dot, progress bar, lecture counts, flagged count, and material count. Sort subjects by **Custom order** (use the up/down arrows to reorder), **Name (A–Z)**, **Least done**, or **Most done**.
- **Rename & Recolor**: Tap the pencil icon on any subject card or inside the Subject Detail top bar to rename it or pick a new color swatch.
- **One-Tap Study Status**: Inside a subject, every lecture card has a 3-state control:
  - **Not studied**
  - **Studied** (teal)
  - **Revised** (emerald)
- **High-Yield Flagging**: Tap the **flag button** on any lecture card (or inside Lecture Detail) to mark difficult or high-yield exam topics. Tap the amber **`Flagged (N)`** chip at the top of a subject to filter down to only your flagged lectures.
- **Bulk Actions**: Tap the **checklist icon** in the top bar to enter multi-select mode—select multiple lectures (or tap **All**) to change their status, **Move** them to another subject, or **Delete** them in one tap.

---

## 4. Lecture Detail, Personal Notes & Built-In Pomodoro Timer

<p align="center">
  <img src="previews/03_pomodoro_notes.jpg" alt="Pomodoro Timer & Personal Notes" width="320" />
</p>

Tap any lecture to open its dedicated study workspace:

- **Header Controls**: Flag the lecture as high-yield, edit its name/week/day/type, delete it, or open global search right from the top bar.
- **Built-In Pomodoro Timer**:
  - Switch between **Focus** (`15m`, `25m`, `45m`, `60m`), **Short Break** (`5m`), and **Long Break** (`15m`).
  - Tap **Start** and lock your phone if you want—the timer tracks real wall-clock time so it stays accurate even in the background.
  - Add an optional session tag (e.g., *ECG waves review*) and tap **Finish & Log** (or let the timer finish) to automatically append a timestamped `[Pomodoro 25m]` log to that lecture's notes.
- **Personal Notes (Auto-Saved Offline)**: Write professor hints, mnemonics, and exam pearls. Notes save automatically offline as you type—no Save button needed.
- **Attached Study Materials**: View all links, PDFs, images, and text notes linked to this lecture, or tap **`+ Add Material`** to attach more.

---

## 5. Unified Study Material Library & In-App Viewers

<p align="center">
  <img src="previews/04_material_library.jpg" alt="Unified Study Material Library" width="320" />
</p>

The **Material** tab brings every study file across your entire block into one organized library:

- **4 Supported Material Types**:
  - **PDF**: Saved offline right inside the app and viewable in the built-in PDF viewer (with an **Open Externally** button).
  - **Image**: Shows a live image thumbnail on the card and opens in a distraction-free **dark full-screen image viewer** with download support.
  - **Link**: Opens Google Drive files, YouTube recordings, slides, or reference sites in one tap.
  - **Text**: Opens in an in-app note viewer with one-tap **Copy** and inline **Edit & Save**.
- **Instant Filtering**: Filter by **Type** (`All types`, `PDF`, `Image`, `Link`, `Text`) and by **Subject** (each subject chip shows its color dot and material count).
- **Add or Bulk-Delete**: Tap the floating **`+`** button to attach new materials to any subject or lecture, or tap the top bar **checklist icon** to bulk-delete multiple items at once.

---

## 6. Progress Analytics, Study Pace, Dark Mode & Arabic UI (EN / AR)

<p align="center">
  <img src="previews/05_progress_bilingual.jpg" alt="Mastery Dashboard & Bilingual EN/AR" width="320" />
</p>

Open the **Progress** tab to see exactly where you stand before exam day:

- **Mastery Donut Chart**: Calculates your weighted mastery score (50% credit for *Studied*, 100% for *Revised*) alongside exact counts.
- **Study Pace & Daily Target**: When your exam date is set, Block Tracker calculates how many lectures per day you need to finish your **First pass** and your **Full revision** on time.
- **Progress by Week**: Interactive vertical stacked bar chart showing studied and revised lectures for every week (`W1`, `W2`, `W3`…).
- **Activity Summary & Subject Readiness**: Tracks Lectures vs. Labs completed, notes written, Pomodoro focus logs, and ranks subjects with the **lowest readiness first** so you know what needs focus next.
- **Bilingual UI (English / Arabic)** & **Dark Mode**:
  - Tap **`AR` / `EN`** in the top bar anytime to switch the entire interface (including full RTL layout) between English and Arabic without translating your medical lecture names or notes.
  - Tap the **Theme** icon in the top bar to cycle between **System**, **Light**, and **Dark** themes.

---

## 7. Android Home Screen Widget

<p align="center">
  <img src="previews/07_android_widget.jpg" alt="Android Home Screen Widget" width="320" />
</p>

On Android, keep your exam countdown and top study priorities visible right on your phone's home screen:

1. Long-press an empty space on your Android home screen and tap **Widgets**.
2. Scroll to **Block Tracker** and drag the widget onto your home screen.
3. Resize it horizontally or vertically as you like.
4. The widget updates automatically whenever you study a lecture, flag a topic, change your exam date, or sync Google Sheets:
   - Shows your **Exam Countdown** badge and live completion percentage.
   - Displays a dual-tone **Progress Bar**.
   - Lists your top **Today's Focus** lectures—tap the widget to jump straight into Block Tracker.

---

## 8. Global Search, Offline Backup & Installing on iPhone (iOS)

<p align="center">
  <img src="previews/08_ios_search_backup.jpg" alt="Search, Backup & iOS WebApp" width="320" />
</p>

### Global Search
Tap the **magnifying glass** icon on any screen to search instantly across:
- Subject names
- Lecture names & personal notes
- Flagged topics (type **`flag`**, **`high`**, or **`مهم`** to pull up all flagged lectures!)
- Material titles and URLs

### Offline Persistence & JSON Backup / Restore (WebApp)
Everything you add in the WebApp is stored offline on your device in **IndexedDB** (including PDFs and images).
- Tap the **Backup & Data** icon (database icon) in the Home top bar to:
  - **Export Backup (.json)**: Save a full copy of all subjects, lectures, notes, statuses, flags, links, and attached files.
  - **Restore Backup (.json)**: Restore your data anytime or transfer it to another device.
  - **Clear All Data**: Cleanly wipe study data if you want to start fresh for a new block or re-sync a sheet from scratch (keeps your theme, language, exam date, and Google Sheet link).

### Install Block Tracker on iPhone / iPad (iOS)
1. Open the Block Tracker WebApp URL in **Safari** on your iPhone or iPad.
2. Tap Safari's **Share** button (square with upward arrow).
3. Scroll down and tap **Add to Home Screen**, then tap **Add**.
4. Launch Block Tracker from your Home Screen—it opens full-screen, works offline, and saves all your progress locally just like a native app.

---

*Built for medical students — Block Tracker by Nour Khaled.*
