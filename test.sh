#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p test-classes
javac -d test-classes src/com/evan/batterydirect/{Protocol,Selection,ReleaseRules}.java ProtocolTest.java SelectionTest.java ReleaseRulesTest.java
for test in ProtocolTest SelectionTest ReleaseRulesTest; do java -cp test-classes "com.evan.batterydirect.$test"; done
