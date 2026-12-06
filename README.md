# Pole Correctness Report System (PCRS)

Complete **Android App + PWG/Admin Web Portal** backed by **Google Sheets** (`1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY`) and **Google Drive** (`1UmQ3YZKjNz3AzH501sryAqtP7VsUVsA4`), configured for **100% free hosting, APK distribution, and updates via GitHub**.

---

## Repository Structure

```text
├── app/                                 # Android app (Jetpack Compose, Kotlin)
├── docs/                                # GitHub Pages PWG & Admin Web Portal + APK Download Hub
│   ├── index.html
│   ├── styles.css
│   ├── app.js                           # Calls your live Google Apps Script JSON API
│   └── version.json                     # Latest Android APK version & download link
├── web-portal/                          # Google Apps Script server code
│   ├── Code.gs                          # Sheets/Drive backend + doPost() JSON API
│   ├── Index.html                       # Standalone Apps Script UI fallback
│   └── appsscript.json
└── .github/workflows/
    ├── deploy-pages.yml                 # Auto-deploys docs/ to GitHub Pages on push
    └── android-release.yml              # Auto-builds APK, hosts it on GitHub Releases & updates version.json
```

---

## Step 1: Update Your Google Apps Script Backend Once (Enables GitHub Pages Portal)

Your deployed Apps Script URL is already wired into both the Android app and `docs/app.js`:
`https://script.google.com/macros/s/AKfycbwK0yBhXR1h6BAMHEu8stk75g1JVggzZ8t7lYOkBIFJXizsmZ0H7kSSjy47Sj22PxiIYA/exec`

To let the GitHub Pages portal talk to it:
1. Open your Google Sheet → **Extensions → Apps Script**.
2. Replace `Code.gs` with the updated `/web-portal/Code.gs` (which now includes `doPost(e)`).
3. Click **Deploy → Manage deployments → Edit (pencil) → Version: New version → Deploy**.
   *(Your URL stays the exact same!)*

---

## Step 2: Push This Project to GitHub (Free)

1. In Google AI Studio, click **Push to GitHub** (or create a GitHub repository and push this folder).
2. Keep the repository **Public** if you want **GitHub Pages + direct APK downloads** to be 100% free with zero extra authentication for PWG/PCOs. *(Data stays protected inside your private Google Sheet & Drive via server-side Apps Script authentication!)*

---

## Step 3: Turn On Free Web Portal Hosting (GitHub Pages)

1. Open your GitHub repository → **Settings → Pages**.
2. Under **Build and deployment → Source**, choose **GitHub Actions**.
3. Go to **Actions → Deploy PWG Web Portal (GitHub Pages) → Run workflow**.
4. Your free Web Portal is now live at:
   `https://<your-github-username>.github.io/<your-repo-name>/`

**Updating the Web Portal later:** Edit any file inside `docs/` and push to `main` — GitHub Actions redeploys automatically in ~30 seconds.

---

## Step 4: Build, Host, and Update the Android APK on GitHub (Free)

### Publish Your First APK (or Any Future Update)
1. In GitHub, open **Actions → Build & Publish Android APK Release**.
2. Click **Run workflow** and enter:
   - `tag_name`: e.g. `v1.0.0` (then `v1.1.0`, `v1.2.0` for future updates)
   - `version_code`: `1` (increment to `2`, `3`, ... on each update)
   - `release_notes`: summary of changes
3. GitHub automatically:
   - Compiles the Android APK (`PoleReport-v1.0.0.apk`)
   - Hosts it permanently on **GitHub Releases** for free
   - Updates `docs/version.json` and updates the **"Download Latest Android APK"** button on your Web Portal!

### Enable In-App Update Checks for PCOs & PWG
1. In the Android app, go to **Accounts → Cloud Endpoints & GitHub Updates**.
2. Enter your GitHub repository (`your-username/your-repo-name`) and save.
3. Whenever you publish a new GitHub Release, team members tap **Check for App Update** in the app (or visit your GitHub Pages portal) to download and install the newest APK directly—all existing data stays safely in Google Sheets!

---

## Step 5: Automatic Push to Active Allowed Users via Firebase App Distribution (100% Free)
You don't need to manually maintain a separate tester list in Firebase—GitHub Actions automatically reads every **Active** account's email directly from your Google Sheet **`Users`** tab!

1. In **Firebase Console**, create a project (e.g. `Pole-Report`) or open `gen-lang-client-0326718647`, register Android app **`com.aistudio.polereport.mrxkqv`**, and copy its **App ID** (`1:...:android:...`).
2. Open **Release & Monitor → App Distribution** and click **Get started** once.
3. Open **⚙ Project Settings → Service accounts → Generate new private key** to download the JSON key file.
4. Copy the **`client_email`** inside that JSON file (e.g. `firebase-adminsdk-...@...iam.gserviceaccount.com`) and **Share** your Google Sheet (`1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY`) with that email as **Viewer** (so GitHub Actions can read the `Users` tab).
5. In your GitHub repo → **Settings → Secrets and variables → Actions**, add two repository secrets:
   - `FIREBASE_APP_ID`: your Firebase Android App ID
   - `FIREBASE_SERVICE_ACCOUNT`: full contents of the downloaded JSON key
6. Now every time you run **Build & Publish Android APK Release** in GitHub Actions, it automatically reads all **`active = true`** emails from your `Users` sheet and pushes the APK strictly to those active allowed users via **Firebase App Tester**! Deactivating a user in Admin Accounts automatically stops future builds from going to them.

---

## Optional: Signed Release APKs on GitHub
By default, the workflow builds a debug-signed APK using the repo's consistent `debug.keystore` so in-place updates work across devices without uninstalling. For Play Store / production release signing, add three repository secrets under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: base64 of your `.jks` upload keystore
- `STORE_PASSWORD`: keystore password
- `KEY_PASSWORD`: key password
