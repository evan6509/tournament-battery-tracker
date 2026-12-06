# Tournament Battery Direct

Install the same Android APK on your Android phone and up to 16 tournament tablets (Android 8.0+). There is no separate collector, laptop, cloud account, DNS record or IP address to enter.

1. Connect the phone and tablets to the same Wi-Fi with device-to-device traffic and multicast discovery enabled. Internet is not required.
2. On each tablet, choose **Tablet**, set a unique number from 1 to 16 and an optional label, then tap **Show pairing QR**. This starts reporting. On the phone, choose **Dashboard → Scan tablet QR** and scan the tablet’s screen. Only the phone needs a camera. After scanning, close the QR on the tablet and return to your scoring app.
3. Repeat for the remaining tablets. The dashboard stores each pairing, starts discovery after a scan, and polls while open. Use **Manage pairings** to forget a tablet. Scanning a different tablet for an occupied slot asks before replacing it.
4. If you reopen the app or reboot a tablet, tap **Start** in the existing role to resume. You don't need to scan again. If you change a tablet’s slot, show and scan its QR again.

### Manual setup and picking tablets

On the phone, you can still use **New code** and **Start**, then enter the same 16-character event code on older tablets and tap **Start**. Manual and QR tablets can coexist on distinct slots. A QR pairing takes precedence over a manual tablet on the same slot. On the phone, **Choose tablets → Save picks** lets you monitor only certain slots.

The dashboard shows battery percentage, external power, stale readings, and recent percentage change. It highlights unplugged tablets at or below 20%, but doesn’t send background alerts or keep an all-day history.

QR codes contain a private, random key for that tablet, not a URL, Wi-Fi password or IP address. Keep the codes private. Camera frames are decoded on the phone, without saving photos or sending them anywhere. Battery replies are encrypted and authenticated with the paired tablet’s key (or the shared event key in manual mode).

### Keep a scoring tablet’s screen awake

On an updated tablet, pair by QR and check **Allow Stay awake from the paired phone**. In the dashboard, toggle **Stay awake** on that tablet’s row. The switch reflects the tablet’s reply; if it is offline you cannot change it until it reconnects. Older tablets still report their battery but don’t have this switch.

The tablet’s reporting service can hold the display on, possibly dimmed, while VEX TM Mobile or another app is in front. The dashboard phone may close after the tablet confirms. This does not wake a sleeping tablet, unlock it, or change system settings. Pressing the tablet’s power button, turning the switch off, unchecking the local permission, stopping tablet reporting, or reaching the four-hour safety limit releases the hold. The hold is not restored on restart. Test with the scoring app and original screen timeout before relying on it across the fleet; leaving displays on drains batteries faster.

### Hide the tablet monitoring notification

On a tablet, tap **Notification settings** and turn off notifications for Tournament Battery Direct (Android 13+) or the **Tablet monitoring** category if available on older Android versions. You can also find these controls in Android Settings → Apps → Tournament Battery Direct → Notifications. The app does not prompt to enable notifications when reporting starts. Android still requires the service to supply a notification; turning off its visibility in Android settings is separate from stopping the service. On Android 13 and newer, Android can still list it under **Active apps**. Do not tap **Stop** there if you want monitoring and Stay awake to continue.

## Before tournament day

Install on your phone and one tablet first. Confirm it appears, test plugging/unplugging power, try running your scoring app in front, and repeat with the tablet's screen locked. Disconnect and reconnect the tablet to verify stale and recovery behavior. Android sleep policies and Wi-Fi settings can affect reachability; test tablet models you will actually use. If discovery fails, verify they are on the same VLAN and the AP doesn't isolate its clients. Separate VLANs are not supported by this no-setup edition unless the network is explicitly configured to pass discovery and allow peer connections.

## Build and test

With JDK 17 or 21 and Android SDK platform 35 + build-tools 35.0.0, set `ANDROID_HOME` and `SIGNING_KEYSTORE`, then run `./build.sh`. The private signing key is not in the source bundle. Run `./test.sh` for JVM tests, including a QR image → simulated camera frame → encrypted battery reading test. Build and tests fetch a checksum-pinned [ZXing core](https://github.com/zxing/zxing/releases/tag/zxing-3.5.3) JAR from Maven Central; the installed app works offline.

## Updates and releases

From **Dashboard**, tap **Check for updates** while online. The app reads the latest stable release, shows the release notes, checks the downloaded SHA-256, and verifies the app ID, version and signing certificate. Android asks you to approve installation. Managed devices may disallow sideloading. Updating replaces the app and stops any active reporting service; restart reporting if you update a tablet. Monitoring on the LAN still works without internet.

Develop on `codex/development` and open a pull request into `main`. Development pushes and PRs run tests only. When `main` advances, CI checks existing stable GitHub Releases, assigns the next patch version and Android build number, and creates a signed APK release from that commit. No manifest version edit or manual tag is needed. Re-running the same published commit does not make a duplicate. If main advances while a run is building, the newest main run will publish. Add optional notes at `.github/release-notes/vX.Y.Z.md`; otherwise CI summarizes the changes. The app reads the stable release from GitHub, which supplies the APK checksum.

Automatic publishing needs repository secrets `BATTERY_SIGNING_KEYSTORE_B64` and `BATTERY_SIGNING_PASSWORD`, plus repository variable `BATTERY_SIGNING_CERT` (lowercase certificate SHA-256). Use the original PKCS#12 key with alias `tournament`. Never commit the key. Until those are configured, the main workflow reports the planned version and does not publish. After configuration, use **Run workflow** on `main` to release the latest unpublished commit.
