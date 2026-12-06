# Pole Correctness Report System — FREE PWG & Admin Web Portal

This folder contains a **100% free-to-host** Web Portal for **Power & Water Group (PWG) Engineers** and **System Administrators**. It connects directly to the exact same Google Sheet (`1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY`) and Google Drive folder (`1UmQ3YZKjNz3AzH501sryAqtP7VsUVsA4`) used by the Android app, with compatible PBKDF2-SHA256 user accounts.

## 1. Deploy the Web Portal for FREE (2 Minutes)
1. Open your Google Sheet: `https://docs.google.com/spreadsheets/d/1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY/edit`
2. Click **Extensions → Apps Script**.
3. Replace the default `Code.gs` contents with `/web-portal/Code.gs`.
4. Click **+ (Add a file) → HTML**, name it **`Index`** (case-sensitive), and paste `/web-portal/Index.html`.
5. Click **Deploy → New deployment → Select type: Web app**.
   - **Execute as:** `Me` (the Sheet/Drive owner)
   - **Who has access:** `Anyone` (or `Anyone within your organization` if on Google Workspace) — the portal enforces its own role-based login against the `Users` sheet tab.
6. Click **Deploy**, authorize the Sheet & Drive permissions once, and copy your free `https://script.google.com/macros/s/.../exec` URL!
7. Paste that URL into **Accounts → Cloud Endpoints → PWG Web Portal URL** inside the Android app for one-tap access.

## 2. How to Share Both Web & Android App for FREE
- **Web Portal (PWG & Admin):** Share the deployed `script.google.com` URL and create their account in the **Admin Accounts** tab. Zero server costs, no Google Workspace license needed.
- **Android App (PCO Inspectors & PWG):**
  - Export an APK from AI Studio's settings menu and distribute it directly via Google Drive or chat (no $25 Google Play Console fee required for internal team use).
  - Share the Google Sheet and Google Drive folder with each team member's Google email (Editor access).
  - In Google Cloud Console (**APIs & Services → OAuth consent screen → Test users**), add your team's Gmail addresses (free for up to 100 test users without paid/formal OAuth verification).

## 3. How Updating Works
- **Data updates:** Both the Web Portal and Android app read/write the exact same 7 tabs in your Google Sheet (`Users`, `Projects`, `Batches`, `Poles`, `FieldUpdates`, `Issues`, `FinalInspections`) and upload photos to the same Drive folder.
- **Web Portal code updates:** Edit `Code.gs` or `Index.html` in Apps Script → **Deploy → Manage deployments → Edit (pencil) → Version: New version → Deploy**. The URL stays identical and users get the update immediately on refresh.
- **Android app updates:** Make changes here in AI Studio (or Android Studio), bump `versionCode` in `app/build.gradle.kts`, generate a new APK, and send it to your team. Installing the new APK updates in place while keeping all cloud data in Google Sheets.
