#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
qr_jar="$(bash scripts/qr-dependency.sh)"
mkdir -p test-classes
javac -cp "$qr_jar" -d test-classes src/com/evan/batterydirect/{Protocol,Selection,ReleaseRules,Pairing,PairQr,ReadingAge,AwakeProtocol,ScreenHoldPolicy,DashboardAwakePolicy,BatteryHistory,BatteryLevelColor,BatteryRuntime,TabletNames,DashboardSetup,TabletReporting,AccentPalette,LauncherPalette,DeviceMode,TabletLocalAddress,Appearance,UiColors,KnownAddresses}.java \
    ProtocolTest.java SelectionTest.java ReleaseRulesTest.java PairingTest.java ReadingAgeTest.java AwakeProtocolTest.java ScreenHoldPolicyTest.java DashboardAwakePolicyTest.java BatteryHistoryTest.java BatteryLevelColorTest.java BatteryRuntimeTest.java TabletNamesTest.java DashboardSetupTest.java TabletReportingTest.java AccentPaletteTest.java LauncherPaletteTest.java DeviceModeTest.java EventCodeTest.java TabletLocalAddressTest.java AppearanceTest.java KnownAddressesTest.java
for test in ProtocolTest SelectionTest ReleaseRulesTest PairingTest ReadingAgeTest AwakeProtocolTest ScreenHoldPolicyTest DashboardAwakePolicyTest BatteryHistoryTest BatteryLevelColorTest BatteryRuntimeTest TabletNamesTest DashboardSetupTest TabletReportingTest AccentPaletteTest LauncherPaletteTest DeviceModeTest EventCodeTest TabletLocalAddressTest AppearanceTest KnownAddressesTest; do
    java -cp "test-classes:$qr_jar" "com.evan.batterydirect.$test"
done
