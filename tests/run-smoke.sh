#!/usr/bin/env bash
# Pure-JVM tests. No Volkswagen account, phone, Home Assistant or private screenshots required.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JSON:?Set JSON to the absolute path of org.json 20240303 JAR}"
: "${PAHO:?Set PAHO to the absolute path of Eclipse Paho 1.2.5 JAR}"
[[ -f "$JSON" && -f "$PAHO" ]] || { echo "Dependency JAR not found" >&2; exit 1; }
classes=build/jvm-smoke
mkdir -p "$classes"
src=app/src/main/java/nl/twanjaarsveld/vwbridge
names=(VehicleTelemetry HomeAssistantDiscovery LocationShare MqttSettings RefreshKind ChargingRefreshSchedule VwPresetRules VwLabels VwTapGeometry VwBatteryReading VwChargeLimitFlow VwChargingReading VwClimatePanel VwTemperatureWheel VwTemperatureFlow VwMapCaptureGeometry VwMapTapPlan VwMapVision VwMapTarget VwTouchCalibration ScreenWakePolicy PhoneBatteryVoltage VwMapSemantic ChargingPublishQueue VwClimateSync VwOdometer GithubRelease)
files=()
for n in "${names[@]}"; do files+=("$src/$n.java"); done
if command -v javac >/dev/null 2>&1; then
    javac -encoding UTF-8 -cp "$JSON:$PAHO" -d "$classes" "${files[@]}" tests/*.java
elif [[ -n "${ECJ:-}" && -f "$ECJ" ]]; then
    java -jar "$ECJ" -nowarn -source 1.8 -target 1.8 -encoding UTF-8 -cp "$JSON:$PAHO" -d "$classes" "${files[@]}" tests/*.java
else
    echo "Install a JDK (javac), or set ECJ to a compatible Eclipse Java compiler JAR." >&2
    exit 1
fi
for t in tests/*Smoke.java; do
    name="$(basename "$t" .java)"
    [[ "$name" == MqttSmoke ]] && continue
    java -cp "$classes:$JSON:$PAHO" "nl.twanjaarsveld.vwbridge.$name"
done
python3 tests/root-window-lifecycle.py
# Uses an ephemeral loopback broker; no external broker or real credentials.
python3 tests/broker.py "$classes:$JSON:$PAHO"
