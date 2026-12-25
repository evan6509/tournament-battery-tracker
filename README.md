# Tablet Manager

Install the same Android APK on your Android phone and up to 16 tournament tablets (Android 8.0+). There is no separate collector, laptop, cloud account, DNS record or IP address to enter.

1. Connect the phone and tablets to the same local network with device-to-device traffic and multicast discovery enabled (Wi-Fi or Ethernet). Internet is not required.
2. Open Tablet Manager on both devices. On first launch, tablet-sized Android devices (smallest width of at least 600 dp) default to **Tablet**, and smaller devices default to **Dashboard**. Existing saved modes take precedence. A reporting tablet starts automatically and shows a pairing QR. Scan it with the dashboard’s top-right **QR icon**; only the dashboard needs a camera.
3. Scan the tablets in the order you want them numbered. The phone assigns **Tablet 1**, **Tablet 2**, and so on. Existing pairings keep their numbers, and rescanning a paired tablet doesn’t move it. Use **Menu → Manage pairings → Forget** to remove a pairing without renumbering others. New scans fill the lowest unused pairing number. A paired tablet keeps its assignment even when offline.
4. Reporting resumes after reboot (after first unlock) or an in-place app update. If Android has force-stopped or restricted the app, reopen it. Update the dashboard phones before scanning new tablet QRs; new phones can still scan the older numbered QR format.

To change modes, go to **Menu → Settings → Device mode** and confirm the switch. Switching does not erase pairings or battery history. The app remembers your choice and does not switch modes on rotation or resize.

### Existing event-code setups and picking tablets

**Event codes** accept 6–16 case-sensitive letters (A–Z, a–z), digits, hyphens and underscores. **New code** still generates a stronger 16-character code. For 6–15 characters, update the dashboards and any tablets using that code first. Short codes are easier to guess and allow monitoring only, even with an earlier Stay awake opt-in. Pair privately by QR for control. Existing 16-character codes and QR pairings work as before.

Existing manual event-code tablets keep reporting on their previously configured slots. On the dashboard, use **Menu → Settings → Event code** to join their event. An already configured legacy tablet can use **Menu → Settings → Change legacy event code**, and it still shows a private QR. New tablets use QR pairing instead of manual numbers. A QR pairing takes precedence on its assigned dashboard slot. On the phone, **Menu → Choose tablets → Save picks** shows saved pairings and tablets the dashboard has actually seen, not unused slot placeholders. A saved pairing with no current discovery is labeled **Paired, not seen**.

The dashboard remembers where each tablet last answered for up to 12 hours, on that phone only. When you reopen it, it asks those addresses straight away while discovery runs. A tablet only shows as online after it gives a new encrypted reading, and one that has moved is found by discovery as usual.

The dashboard shows battery percentage, external power, stale readings, and recent percentage change. It highlights unplugged tablets at or below 20%, but doesn’t send background alerts or collect while the dashboard is closed.

QR codes contain a private, random key for that tablet, not a URL, Wi-Fi password or IP address. Keep the codes private. Camera frames are decoded on the phone, without saving photos or sending them anywhere. Battery replies are encrypted and authenticated with the paired tablet’s key (or the shared event key in manual mode).

### Add another dashboard phone

On the first phone, open **Dashboard → Menu → Add another dashboard**. On the second phone, open **Dashboard** and use the top-right QR icon to scan the first phone’s setup code, then confirm. Both dashboards can monitor the same tablets simultaneously on the same reachable LAN. No tablet needs to be re-paired. If you only use an event code, entering that same code on both dashboards also works.

The QR copies the first phone’s pairings, event code (if configured), and selected slots. Importing on an already configured phone replaces its setup only after confirmation; it does not affect the first phone or the tablets. Changes to pairings or selected slots after copying are independent. Battery history and tablet nicknames are local to each phone. Keep the setup code private: it gives the second dashboard the same access as the first, including shared Stay awake controls where authorized. Either trusted dashboard can change that tablet-side setting; both see its state on their next poll.

### Appearance and settings

Open **Menu → Settings → Appearance** to choose **Light**, **Dark**, or **Follow system** on this device. Light is the default. The setting also applies to history, dialogs, and the QR scanner controls. The camera preview and scannable black-on-white QR codes are unchanged.

To change this device’s accent, open **Menu → Settings → Accent color**. Use the RGB sliders or enter a six-digit hex color. The battery warning colors do not change. **Match launcher icon** is on by default and switches the home-screen/app-drawer icon to the closest preset; the app keeps the exact hex color. Turn it off to keep the original teal icon. Some Android launchers may cache the old icon or require you to re-add the home-screen shortcut. Android’s own themed icons can override these colors.

### Reset app data

In either mode, open **Menu → Settings → Reset app data** and confirm **Erase app data** to return just this device to a fresh install. Pairings, event code, selections, nicknames, battery history, and app settings are erased, and the app closes. Android also resets the app’s runtime permissions. The app remains installed and nothing is erased on other devices. If you reset a reporting tablet, set it up again and re-scan its new QR on dashboards that were paired to it.

### Keep a scoring tablet’s screen awake

While tablet reporting runs, the app keeps an already awake, unlocked screen on (possibly dimmed) by default **only on battery**. Plugging in USB or another power source releases the app’s hold, even at 100% or if charging is paused. Enable Android’s Developer options → **Stay awake** for plugged-in operation. The app does not change that system setting. Unplugging resumes the hold if the tablet is awake and unlocked, including while VEX TM Mobile is in front.

The tablet screen has no checkboxes to configure. Pause or resume Stay awake from a QR-paired dashboard. Existing event-code setups that previously opted into remote control retain that permission; other event-code connections can read battery status but must pair by QR to control Stay awake. While plugged in, the dashboard cannot turn on an app-managed hold. A dashboard pause lasts for the current reporting session until resumed. The power button can still turn the screen off; the app never wakes or unlocks it.

### View battery history

Tablets get a name from their number, such as Tablet 1, with no name entry during setup. On the dashboard, open **Menu → Settings → Rename tablets** to set a local name without changing the tablet. Old tablet-side names are ignored; only intentional dashboard nicknames override the generated name. Unambiguous, reachable tablets show their local IP address and whether they’re reporting over Wi-Fi or Ethernet. An older tablet app can still report battery data, but its network type will be unknown until it’s updated.

On the dashboard, tap **Battery history** and select 1, 6, or 24 hours. Each selected tablet has its own battery percentage chart. The phone samples about once a minute while the dashboard or history page is open and monitoring; the phone keeps and displays its latest 24 hours of history. Solid lines link nearby readings; dashed lines mark longer gaps with no recorded readings. Drag across a chart to see the time and percentage of a recorded point. Gaps display no reading. History begins after updating and is not reconstructed from earlier readings. Open the dashboard again to resume recording after leaving the app.

Tablet cards show an estimated time left when recent discharge is steady. The estimate starts after at least 15 minutes and a drop of at least three percentage points, using up to an hour of readings collected in the current dashboard session. It hides while plugged in, stale, or reporting a duplicate slot. Charging, a rise in battery percentage, or a gap longer than three minutes starts a fresh trend. Estimates are approximate and change with usage. The dashboard compares battery percentages from the first on-battery reading after an observed unplug, or from the first reading if it starts monitoring partway through a discharge. A gap longer than three minutes resets that baseline because the dashboard may have missed a charge.

### Updating older tablets

If v0.3.2 or v0.3.3 rejects an update on Android 9 or 10 with “APK version or signing key did not match,” install the first fixed, officially signed release over the existing app once, using Android's installer or USB (`adb install -r <official-release.apk>`). Do not uninstall the app or clear its data. Then use **Menu → Check for updates** inside the app for later releases. A genuine signing-key mismatch is still rejected.

### Hide the tablet monitoring notification

On a tablet, tap **Menu → Settings → Notification settings** and turn off notifications for Tablet Manager (Android 13+) or the **Tablet monitoring** category if available on older Android versions. You can also find these controls in Android Settings → Apps → Tablet Manager → Notifications. The app does not prompt to enable notifications when reporting starts. Android still requires the service to supply a notification; turning off its visibility in Android settings is separate from stopping the service. On Android 13 and newer, Android can still list it under **Active apps**. Do not tap **Stop** there if you want monitoring and Stay awake to continue.

## Before tournament day

Install on your phone and one tablet first. Confirm it appears, test plugging/unplugging power, try running your scoring app in front, and repeat with the tablet's screen locked. Disconnect and reconnect the tablet to verify stale and recovery behavior. Android sleep policies and Wi-Fi settings can affect reachability; test tablet models you will actually use. If discovery fails, verify they are on the same VLAN and the AP doesn't isolate its clients. Separate VLANs are not supported by this no-setup edition unless the network is explicitly configured to pass discovery and allow peer connections.

## Build and test

With JDK 17 or 21 and Android SDK platform 35 + build-tools 35.0.0, set `ANDROID_HOME` and `SIGNING_KEYSTORE`, then run `./build.sh`. The private signing key is not in the source bundle. Run `./test.sh` for JVM tests, including a QR image → simulated camera frame → encrypted battery reading test. Build and tests fetch a checksum-pinned [ZXing core](https://github.com/zxing/zxing/releases/tag/zxing-3.5.3) JAR from Maven Central; the installed app works offline.

## Updates and releases

In either role, open **Menu → Check for updates** while online. The app reads the latest stable release, shows the release notes, checks the downloaded SHA-256, and verifies the app ID, version and signing certificate. Android asks you to approve installation. Managed devices may disallow sideloading. Updating replaces the app and stops any active reporting service; restart reporting if you update a tablet. Monitoring on the LAN still works without internet.

Develop on `codex/development` and open a pull request into `main`. Development pushes and PRs run tests only. When `main` advances, CI checks existing stable GitHub Releases, assigns the next patch version and Android build number, and creates a signed APK release from that commit. No manifest version edit or manual tag is needed. Re-running the same published commit does not make a duplicate. If main advances while a run is building, the newest main run will publish. Add optional notes at `.github/release-notes/vX.Y.Z.md`; otherwise CI summarizes the changes. The app reads the stable release from GitHub, which supplies the APK checksum.

Automatic publishing needs repository secrets `BATTERY_SIGNING_KEYSTORE_B64` and `BATTERY_SIGNING_PASSWORD`, plus repository variable `BATTERY_SIGNING_CERT` (lowercase certificate SHA-256). Use the original PKCS#12 key with alias `tournament`. Never commit the key. Until those are configured, the main workflow reports the planned version and does not publish. After configuration, use **Run workflow** on `main` to release the latest unpublished commit.
