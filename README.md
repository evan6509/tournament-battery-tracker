# Tournament Battery Direct

Version 0.2 adds a saved tablet picker. Install the same Android APK on your Android phone and up to 16 tournament tablets. This edition does **not** need a Python collector, laptop, cloud account, DNS record, or manually entered IP addresses. It is a separate app from the earlier collector-based Tournament Battery. If the Direct edition is already installed, v0.2 is an in-place update. Tablets running Direct v0.1 can keep running it; only the dashboard phone needs the update for the picker. Android 8.0+.

1. Connect the phone and tablets to the same local Wi-Fi network. They need to be on the same VLAN with device-to-device traffic and multicast discovery allowed. An internet connection is not required. If Android asks whether to keep using a Wi-Fi network without internet, choose to stay connected.
2. On your phone, choose **Dashboard → New code**, save the displayed 16-character event code, and tap **Start**. Keep the code private. Keep the same code for all tablets.
3. On each tablet, choose **Tablet**, enter the same code, pick a unique number from 1 to 16 and optionally enter a label, then tap **Start**. Approve the monitoring notification when prompted and go back to the scoring app.
4. The phone discovers tablets automatically and polls them directly while the dashboard is open. The dashboard shows percent, external power, stale readings, and recent percentage change when enough samples are available. It highlights unplugged tablets at or below 20%. It does not send background alerts or record an all-day history. If a tablet reboots or the reporting service is stopped, tap **Start** again.

### Pick tablets

On the phone, tap **Choose tablets**, uncheck any slots you do not want to monitor, and tap **Save picks**. Discovered slots are marked in the picker, and previously read tablets show their label. The app remembers the selection by event code, monitors every slot by default, and only requests battery readings for checked slots. You can also preselect a slot before that tablet comes online.

Battery replies are encrypted and authenticated with the event code. Discovery advertises a random tablet identifier, slot number and a code-derived group tag, not battery readings or tablet labels. Keep it on the tournament LAN.

## Before tournament day

Install on your phone and one tablet first. Confirm it appears, test plugging/unplugging power, try running your scoring app in front, and repeat with the tablet's screen locked. Disconnect and reconnect the tablet to verify stale and recovery behavior. Android sleep policies and Wi-Fi settings can affect reachability; test tablet models you will actually use. If discovery fails, verify they are on the same VLAN and the AP doesn't isolate its clients. Separate VLANs are not supported by this no-setup edition unless the network is explicitly configured to pass discovery and allow peer connections.

## Build and test

With JDK 17 or 21 and Android SDK platform 35 + build-tools 35.0.0, set `ANDROID_HOME` and `SIGNING_KEYSTORE`, then run `./build.sh`. The private signing key is not in the source bundle. To run the JVM protocol test, run:
```sh
mkdir -p test-classes
javac -d test-classes src/com/evan/batterydirect/Protocol.java src/com/evan/batterydirect/Selection.java ProtocolTest.java SelectionTest.java
java -cp test-classes com.evan.batterydirect.ProtocolTest
java -cp test-classes com.evan.batterydirect.SelectionTest
```

## Updates and releases

From **Dashboard**, tap **Check for updates** while online. The app reads the latest stable release, shows the release notes, checks the downloaded SHA-256, and verifies the app ID, version and signing certificate. Android asks you to approve installation. Managed devices may disallow sideloading. Updating replaces the app and stops any active reporting service; restart reporting if you update a tablet. Monitoring on the LAN still works without internet.

Develop on `codex/development` and open a pull request into `main`. Development pushes and PRs run tests only. When `main` advances, CI checks existing stable GitHub Releases, assigns the next patch version and Android build number, and creates a signed APK release from that commit. No manifest version edit or manual tag is needed. Re-running the same published commit does not make a duplicate. If main advances while a run is building, the newest main run will publish. Add optional notes at `.github/release-notes/vX.Y.Z.md`; otherwise CI summarizes the changes. The app reads the stable release from GitHub, which supplies the APK checksum.

Automatic publishing needs repository secrets `BATTERY_SIGNING_KEYSTORE_B64` and `BATTERY_SIGNING_PASSWORD`, plus repository variable `BATTERY_SIGNING_CERT` (lowercase certificate SHA-256). Use the original PKCS#12 key with alias `tournament`. Never commit the key. Until those are configured, the main workflow reports the planned version and does not publish. After configuration, use **Run workflow** on `main` to release the latest unpublished commit.
