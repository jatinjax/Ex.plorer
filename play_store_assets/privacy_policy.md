# Privacy Policy for Ex.plorer

**Effective Date:** November 22, 2026  
**App Name:** Ex.plorer  
**Package Name:** `com.ex.plorer`  
**Developer Contact:** naturalveggies@gmail.com

**Ex.plorer** is a dual-pane Android file manager built with privacy first. We do **not** operate remote tracking servers, and we do **not** collect, sell, rent, or share your personal data, files, cloud credentials, or usage analytics with third parties.

---

## 1. Data We Do Not Collect
- **No Developer Account or Tracking:** Ex.plorer does not require creating a developer account and does not collect your contacts, call logs, precise GPS location, or advertising identifiers.
- **No Ads or Analytics SDKs:** Ex.plorer contains no third-party advertising networks, behavioral trackers, or analytics SDKs.
- **On-Device Processing:** File browsing, archive extraction/compression (ZIP, 7z, RAR), Office document viewing/editing (`.docx`, `.xlsx`, `.pptx`), PDF viewing/annotation, text/hex editing, media playback, and Instant Search indexing all run locally on your device.

---

## 2. Cloud Storage, Google Drive & Network Connections (Optional)
You can optionally connect Ex.plorer to external cloud storage or network servers that you choose:
- **Cloud Providers (Web Storage):** Google Drive, OneDrive, Dropbox, Box, pCloud, Yandex Disk, ownCloud/Nextcloud, WebDAV, and companion cloud providers via OAuth 2.0, WebDAV, or Android's Storage Access Framework (SAF).
- **Network Servers:** User-configured SMB/LAN shares, FTP/FTPS servers, SFTP/SSH hosts, and DLNA media devices.
- **Direct Client-to-Provider Communication:** When you connect a cloud or network account, Ex.plorer communicates **directly** between your device and the provider or server you configured. Your files, directory listings, email address, and OAuth tokens are never routed through or stored on developer-owned servers.
- **Credential Storage:** OAuth tokens and account metadata are stored strictly locally on your device in private app storage (`xplorer_cloud_accounts_secure.xml`), which is explicitly excluded from Android cloud auto-backup and device-to-device transfer. You can disconnect any account at any time to immediately delete its local tokens and cached directory listings.
- **Google API Services User Data Policy (Google Drive):** Ex.plorer's use and transfer to any other app of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the **Limited Use** requirements. Specifically:
  - Google Drive scopes (`https://www.googleapis.com/auth/drive` and `https://www.googleapis.com/auth/userinfo.email`) are used solely to display your account label in the file tree and to let you browse, download, upload, copy, move, rename, create folders in, and delete files in your Google Drive at your explicit request.
  - Ex.plorer does **not** use Google user data for advertising, profiling, selling to third parties, or training generalized AI/ML models.

---

## 3. Permissions Used and Why
Ex.plorer requests only permissions required for the features you use:
- **All Files Access (`MANAGE_EXTERNAL_STORAGE`) & Legacy Storage (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` on Android 12 and earlier):** Used solely to browse, search, organize, copy, move, rename, compress/extract, edit, and manage files across internal shared storage and removable media (SD cards / USB OTG). You may alternatively grant folder-only access using Android's Storage Access Framework (SAF).
- **Network & Nearby Wi-Fi (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `NEARBY_WIFI_DEVICES` with `neverForLocation`):** Used strictly for user-initiated features: cloud/WebDAV/SMB/FTP/SSH connections, LAN scanning, LocalSend-compatible peer-to-peer Wi-Fi transfers (encrypted with TLS), and the optional local Wi-Fi HTTP/FTP file servers. Ex.plorer never requests or accesses GPS/location data.
- **Notifications (`POST_NOTIFICATIONS`):** Optional on Android 13+ to display local Wi-Fi transfer alerts and progress updates.
- **Biometrics (`USE_BIOMETRIC`):** Optional, used strictly on-device via Android's system BiometricPrompt to unlock the app lock or private Vault when enabled by you. Biometric data is handled exclusively by Android OS and is never accessed or stored by Ex.plorer.
- **Vibration (`VIBRATE`):** Optional haptic feedback on completed file operations (can be disabled in Settings).
- **Launchable Apps Query (`ACTION_MAIN` / `CATEGORY_LAUNCHER`):** Used solely by the built-in App Manager to list launchable apps on your device, display version/APK size, open system app info, or export/share APK backups locally. Your installed app list never leaves your device.

---

## 4. Local Storage, Security & Data Deletion
- **Preferences, History & Search Index:** App settings (themes, display scaling, pane layout, last visited folder paths, bookmarks, linked folders, browsing/transfer history) are stored locally via Android DataStore/SharedPreferences. Instant Search maintains a local on-device Room/SQLite metadata index to speed up searches.
- **Vault, Recycle Bin & TLS Keys:** Private Vault files, soft-deleted Recycle Bin entries, local TLS certificates (`.localsend_tls.p12`), and saved cloud credentials are stored exclusively in app-private storage and excluded from Android cloud auto-backup. Optional Vault and app-lock PINs are stored locally only as SHA-256 hashes.
- **Your Control & Data Deletion:** You can disconnect cloud accounts, clear browsing/search/transfer history, empty the Recycle Bin, remove Vault items, unlink folders, or erase all app data at any time from inside Ex.plorer, via Android System Settings (**Apps → Ex.plorer → Storage → Clear data**), or by uninstalling the app.

---

## 5. Third-Party Apps & Sharing
When you use **Open with**, **Share**, cloud sync, or local Wi-Fi transfer to send files to another app, service, or device you select, the receiving app, cloud provider, or device handles those files under its own privacy policy.

---

## 6. Children's Privacy
Ex.plorer does not knowingly collect personal information from anyone, including children under 13 (or the applicable age of digital consent in your jurisdiction).

---

## 7. Changes to This Privacy Policy
We may update this Privacy Policy if future releases introduce new features or permissions. Any changes will be posted with an updated Effective Date.

---

## 8. Contact Us
If you have any questions, concerns, or privacy requests regarding Ex.plorer, please contact:

**Developer Email:** naturalveggies@gmail.com
