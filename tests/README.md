# Running the VW Bridge tests

The tests use only synthetic or anonymised fixtures. They do not operate a real vehicle.

Requirements: JDK 17+, Python 3, and these JARs from Maven Central:

- `org.json:json:20240303`
- `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5`

Download the two dependency JARs, then run from the project root (Linux/macOS or Git Bash on Windows with Java/Python configured):

```sh
export JSON=/absolute/path/json-20240303.jar
export PAHO=/absolute/path/org.eclipse.paho.client.mqttv3-1.2.5.jar
bash tests/run-smoke.sh
```

The runner compiles all pure-Java classes and exercises the current regression tests, including Dutch/English UI parsing, MQTT discovery and isolated loopback connection, charging duration, climate controls, screen wake logic, GPS parsing, and phone voltage. It never uses an actual account or broker. Optional private screenshot tests in MapVisionSmoke are not run; synthetic image tests run by default. Physical Android gestures, OEM wake/lock and real vehicle responses require testing on the target device.

## Historical regression notes

## 0.6.1 climate-touch geometry
Compile `VwTapGeometry.java` and `VwTapSmoke.java` alongside the 0.6.0 test sources. The fixtures test merged accessibility labels, right-side card selection relative to current visible neighboring controls, refusal of disjoint or full-screen candidates, partial-dashboard guards, and the lower climate panel's exact action bounds. These are geometry/unit tests; no Android runtime or actual vehicle was available.

## 0.6.2 connectivity regression
The updated HaDiscoverySmoke tests each climate, number and button entity with the true transport online, readiness offline, and bridge busy. The entity must remain available, and must become unavailable only when transport availability changes to offline. MqttSmoke uses the local broker.py protocol fixture and checks the expanded in-flight publish capacity, authentication, subscription and QoS 1 acknowledgement. These tests are not a live Home Assistant integration test.

## 0.6.3 battery/range regression

Compile `VwBatteryReading.java` and `tests/BatterySmoke.java` with the previous test sources. The fixture uses the actual Compose accessibility labels and bounds reported by the phone, checks the expected 24% / 100 km, separate numeric and unit nodes, merged/spelled-out values, charging popup read-only extraction, and refusal of ambiguous values or charging-limit/settings pages. No actual vehicle interaction is simulated.

## 0.6.4 charge-limit Save

Compile `VwChargeLimitFlow.java` and `tests/ChargeSaveSmoke.java` with the prior sources. The fixture verifies the editing header shown in the supplied screenshot, exact/unique top-right Save target, correct draft before submission, single submission, reopening Settings, rejection of dirty/mismatched values and positive clean readback. This is a state-machine/geometry test, not a physical VW app or vehicle test.

## 0.6.5 climate thermostat and wheel
Compile `VwTemperatureWheel.java`, `VwTemperatureFlow.java`, and `tests/TemperatureWheelSmoke.java` with previous sources. Tests include the actual climate ComposeView bounds and central 19 °C from the user's diagnostic; half-degree neighbors, exterior temperature exclusion, ambiguity, incremental swipes, readback, overshoot, and no movement. HaDiscoverySmoke tests explicit power commands and Heat/Cool plus a single target topic. These are JVM fixtures, not a live VW or HA runtime test.

## 0.6.6 charging popup
Compile `VwChargingReading.java` and `tests/ChargingSmoke.java` with the previous test sources. The screenshot fixture verifies 25%, 102 km, 8 kW, 44 km/h and 365 minutes; split fields, ambiguity, inactive and paused states, exact lower Start/Stop action bounds, separation from climate and charge-limit Settings, and typed HA sensor/button discovery. Physical taps and vehicle response require phone testing.

### 0.6.7 diagnostic regression
ChargingSmoke includes the exact real charging sheet labels, descriptions, IDs and bounds. It verifies merged accessibility descriptions, contradictory state rejection, the reported Stop charging button, and exclusion of the charging-method row.

### 0.6.9 climate CTA regression
Compile VwClimatePanel.java and ClimatePanelSmoke.java with the existing JVM fixtures. The actual user-provided climate Compose labels and bounds verify Start, Stop, disabled CTA, conflicting controls, and ignored stale charging/dashboard labels.

### 0.6.10 regression
ClimatePanelSmoke includes the new shorter sheet without Window heating; it reproduces the 0.6.9 failure and verifies the corrected target and rejection without a dedicated wheel. MqttSmoke tests typed transient/permanent failures, nested transport causes, capped backoff and the loopback protocol fixture.

### 0.6.11 schedule
Compile ChargingRefreshSchedule.java and ChargingRefreshSmoke.java with the JVM fixtures. Verify the default off state, 1/60 minute bounds, changed/retained interval, blocked-screen deferral, cancellation and no catch-up backlog. The Android service only creates scheduled local charging_read jobs and prioritizes user operations.

### 0.6.12 whole-number state payloads
TelemetrySmoke checks rounded whole MQTT state payloads for all vehicle and charging numeric keys, exact original metadata, unchanged text and unknown states, and half-degree climate targets. HaDiscoverySmoke retains the zero-decimal suggestion and stable entity IDs.

### 0.6.13 dual refresh controls
Compile RefreshKind.java with the other fixtures. ChargingRefreshSmoke verifies independent timers, setting commands and rejection of invalid, retained and stale payloads. HaDiscoverySmoke verifies stable device identifiers, model/manufacturer, odometer deletion, confirmed setting entities and transport availability. These are JVM fixtures, not a live Home Assistant/Android test.

### 0.6.14 duration regression
ChargingSmoke checks a bare HH:mm value in the known charging stats row with partial spoken minutes, resource ID bounds, split hours and minutes, varied spoken punctuation, zero-hour and multi-digit times, invalid and conflicting durations, unrelated departure clocks and the unchanged numeric MQTT minute payload.

### 0.6.23
The smoke runner includes new charging-state, retained MQTT queue and GPS label/geometry regressions. Confirm actual taps, display behavior and MQTT updates on your physical phone and broker.
