# Storage Lens — a TreeSize-style storage cleaner for Android

Four tabs:

| Tab | What it does |
|---|---|
| 🗂️ **Folders** | Every folder sorted by size with a size bar and % of its parent. Tap a folder to go inside, long-press to select, then Delete. Shows used/free space for internal storage and SD card. |
| 📈 **Largest** | The 300 biggest files on the phone, with a breakdown by type (Videos, Images, Audio, Documents, APKs, Archives). Tap a type to filter. |
| 📱 **Apps** | Installed apps sorted by size (app + data + cache). Tap an app to Uninstall, open App info to clear cache/data, or open it. |
| 📑 **Duplicates** | Finds files with identical contents (size → quick fingerprint → full MD5). "Keep newest" / "Keep oldest" selects all other copies for you. |

Deleting always asks first and shows exactly what will be removed. Deleted files are gone for good (Android has no recycle bin for files).

## Get the APK — option A: GitHub (no software to install)

1. Create a free account at github.com and make a **new repository** (any name, can be private).
2. On the repository page click **Add file → Upload files**, drag in **everything inside this folder**, then **Commit**.
   * Check that the `.github` folder made it (some browsers skip folders that start with a dot). If it's missing: **Add file → Create new file**, type the name `.github/workflows/build-apk.yml`, paste in the contents of that file from this folder, and commit.
3. Open the **Actions** tab. A "Build APK" run starts by itself and takes about 3–5 minutes.
4. When it's green, open the run and download **StorageLens-apk** at the bottom. Unzip it to get `app-release.apk`.
5. Copy the APK to your phone, tap it, and allow "Install unknown apps" when asked.

## Get the APK — option B: Android Studio

1. Install Android Studio (free) and choose **Open** → this folder.
2. Wait for Gradle sync, then **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
3. The APK appears in `app/build/outputs/apk/debug/`. Or plug in your phone and press ▶ Run.

## First launch

* **All files access** — needed to measure and delete files. Android opens a settings page; switch it on and go back.
* **Usage access** (Apps tab, optional) — needed to see each app's real size including data and cache. Without it you only see install size.

## Notes

* Android blocks every app from looking inside `Android/data` and `Android/obb` (on Android 11+), so those show "No access". Use Apps → App info → Clear storage for that space.
* Sizes use 1000-based units (GB = 1,000,000,000 bytes), the same as Android's Settings → Storage.
* Requires Android 8.0 or newer. No internet permission: nothing leaves the phone.
