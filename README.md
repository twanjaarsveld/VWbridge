# VW Bridge 0.6.22 — personal Android prototype

> **Unofficial community project by Twan Jaarsveld.** VW Bridge is not affiliated with or endorsed by Volkswagen. Volkswagen and its marks belong to their respective owners. It automates the installed Volkswagen app on a user-authorized Android device; no official Volkswagen API or proprietary app is distributed here.

## Public source distribution

This export retains the complete Android project and regression tests. Personal test labels have been replaced with neutral examples and GPS parser tests use fictional coordinates. No user account data, live GPS history, screenshots, recordings, credentials, signing keystore or private build caches are bundled.

Open the extracted project root in Android Studio with JDK 17 and Android SDK 35. Build with Gradle 8.9 / AGP 8.7.3. See [running tests](tests/README.md) for pure-JVM tests using public Maven dependencies. A locally built APK will use your own signing key and cannot necessarily update the previously signed prototype without reinstalling.

Keep MQTT on a trusted network, with broker authentication and per-device topic ACLs. Use TLS on untrusted networks. Only enable Accessibility on a device you control. Commands can affect a real vehicle; UI automation may break when Volkswagen or Android updates. The dedicated phone mode requires explicit opt-in and does not bypass secure locks.

Project source is provided under the [MIT License](LICENSE), with attribution to Twan Jaarsveld. Third-party dependencies and materials retain their own licences and rights; this licence does not grant rights in Volkswagen's trademarks or software.

Third-party dependency: [Eclipse Paho Java MQTT Client 1.2.5](https://github.com/eclipse-paho/paho.mqtt.java), licensed separately (EPL 2.0 / EDL 1.0). External screenshots are intentionally not included.


An independently developed Android utility for the official EU Volkswagen app (`com.volkswagen.weconnect`). It is not affiliated with Volkswagen, does not call the VW backend itself, and does not request or store VW login details. Android 8 (API 26) or newer. No root, emulator, or computer is required after installation.

## 0.6.22 dedicated phone mode and phone voltage

- Opt in under **Dedicated bridge phone → Wake and lock screen automatically**. On Android 9+ with no secure lock, MQTT commands and enabled automatic sync can launch VW even from a dark screen. A visible, private activity asks Android to wake and dismiss the non-secure keyguard. A valid job, explicit consent, and checked interactive/unlocked state are required before any VW action. No PIN, password, pattern, or security prompt is bypassed.
- Restore the lock only after a batch that Bridge itself woke, including completion, failure or expiry. Do not lock an initially awake screen. Keep the display awake for the bounded batch; release the display wakelock at cleanup. A partial CPU wakelock is held while dedicated mode is enabled and MQTT or automatic polling requires it; power the dedicated phone. Android/OxygenOS battery optimizations can still delay network and polling. Test wake and lock on the actual OnePlus.
- Phone battery voltage is sampled independently of VW from Android's battery broadcast every 30 seconds, converted from mV to V, shown in the app, and published to Home Assistant as a separate diagnostic voltage sensor (up to 3 decimal places). Missing voltage is unknown; expired readings become unavailable. 
- Tests cover wake ownership, confirmation, timeout, failure, stale callbacks and the voltage conversion and discovery. Actual screen wake, dismissal, lock and OEM battery behavior need physical-device validation.

## 0.6.21 Dutch Volkswagen compatibility

- Recognize English and Dutch labels using the actual dashboard, climate and charging accessibility trees reported from a OnePlus 6 running OxygenOS 11.1.2.2 (Android 11). The same resource IDs and live geometry identify the controls, rather than assuming Samsung screen dimensions.
- Tests verify the reported 65% / 260 km dashboard, 18°C climate wheel and Starten CTA, and charging popup with 65%, 263 km, 8 kW, 44 km/h, 205 minutes remaining and Direct laden. Dutch start/stop charging and climate labels are normalized separately, including "Stoppen met laden".
- Recognize Dutch Settings, charge-limit heading and Opslaan; when a Settings row has no accessible click, use a guarded touch at its actual visible bounds. Preserve the existing save-and-verify behavior. The Dutch settings editor itself was not supplied, so its label variants are supported but not verified on the live car.
- Publish known dashboard telemetry before opening charging details, so a failed popup read does not discard the battery/range values already shown.
- Automatic vehicle GPS location remains experimental; the English visual map-panel checks are unchanged. Manual sharing remains available.
- Tests exercise recorded UI evidence, not physical touches or a real vehicle on the OnePlus.

## 0.6.20 measured location clicks and expanded Android hierarchy

- Reflecting on the repeated failed map tests: screenshot recognition and Android's gesture-completed callback are not proof that the app received the actual touch. The old inspector also omitted unnamed views. A local location refresh now runs a four-point test on Bridge's own normal activity. It compares colored screenshot markers to Android coordinates and observes the actual delivered DOWN/UP events, fits only consistent modest coordinate corrections, and logs whether coordinates and delivery were confirmed. No new Android permissions or external apps are required. No test screenshots are stored.
- Enable Android's include-not-important-views flag only during the location job. Prefer a unique compact Android click action corroborated by the visually confirmed vehicle icon or Share button, including previously omitted unnamed views. Do not select a generic map container or charging station. Restore the original hierarchy mode when the job ends.
- If the local touch test fails, use only a verified Android accessible view, not unverified gestures. With verified delivery, use measured corrections for the same display only and alternate actual small finger movements with stationary fallback taps. Retain the verified vehicle panel and bounded Share checks. A successful self-test confirms delivery inside Bridge, not inside Volkswagen; live VW validation is still required.
- The APK retains existing settings and signing certificate. No new MQTT change is included.

## 0.6.19 map touch delivery and Share response

- The recent screen recording and activity log confirm the car marker recognition, but verified Android touch completion did not open the vehicle panel without a manual tap. Use a stationary centre touch matching the working charging-button gesture, with additional bounded interior touch points.
- Temporarily remove the bridge's own floating Stop overlay before the actual map touch, revalidate the foreground window, and restore it between marker attempts. The overlay stays out of the system share chooser. This addresses a possible overlay-related input interference; device testing is needed to verify the cause.
- Only consider Share completed after a real chooser or fresh GPS import. If VW remains foreground, recheck the actual vehicle panel and retry at most twice within the verified Share button. Never tap another map location or retry after a recognized share chooser.
- Regression checks include the supplied satellite-map video frames, car pin detection, valid vehicle panel, and bounded Share retry plan. Android live input is not yet verified.

## 0.6.18 vehicle marker and share validation

- Confirm the actual vehicle panel with the fixed **Parked since** label, battery pictogram and paired Route/Share controls before sharing any coordinates. Never import a generic map location or a charging station panel, even if it has Share.
- The user identified the central vehicle marker as the desired control. Retry within its visually matched icon at distinct safe interior points with short touch strokes; only then use the floating car button to recenter and retry. Stop on ambiguous or unverified screens; close a recognized other map panel without sharing. 
- Read only the fully formed six-decimal VW Maps URL if Android exposes it in the verified share preview. Otherwise select the exact VW Bridge app target in the recognized share sheet, including OEM share windows. Added diagnostic messages for share foreground package, recognized chooser, target label count and preview availability. Manual sharing remains available.
- Existing location timestamp only changes on a fresh GPS import, rather than a broker reconnect; the reconnect merely republishes the retained reading.
- Re-enable Accessibility after update to refresh Android share-window event delivery. Actual Android touch and chooser handling require device validation.

## 0.6.17 vehicle icon capture and touch reliability

- Use the actual display geometry for full-screen VW maps, including Android display scaling and screen insets; fall back to a window capture on Android 14+ if needed. No screenshots are saved. Split-screen uses window capture only on supported Android versions.
- Improve visual search tolerance for one-pixel resampling shifts and detect the filled Route button before matching Share. Verify the pair, confirm the vehicle control on two frames, map the tap into real display coordinates, and observe completion/cancellation callbacks. The location log now reports capture sizes, recognition, tap attempts and Android blocking details.
- Regression tests include the three real supplied map states as well as resized versions of their images, and screenshot-to-gesture geometry. Actual live Android gestures and share sheet still require phone validation.

## 0.6.16 automatic vehicle GPS refresh

- Install over 0.6.15, then **turn VW Bridge Accessibility off and on** to grant the new Android screenshot capability.
- Vehicle location: **Refresh vehicle location now**, separate automatic refresh toggle, interval 1–60 minutes, and local permission to open Volkswagen over other apps. Home Assistant discovers the matching button, switch, and number slider. The toggle is off by default. Manual Share and pasted link remain available.
- On Android 11+, the read-only serialized job opens the verified Map tab, recognizes the car pin or floating car button at its current position with on-device light/dark masks, and verifies both Route and Share on the same row before tapping Share. It selects only the named VW Bridge target in the recognized Android share sheet and uses a one-shot in-memory gate to import the actual location link. No root, external geocoding, saved screenshots, phone GPS, or VPN.
- The system checks two consecutive screen captures before dispatching a visual tap. On Android 14+ only the VW window is captured. On Android 11–13 a guarded full-display screenshot is used only while VW is the active full-width window. It stops while locked, if the map or chooser is not recognized, or if automatic sync is disabled. Returning to the dashboard is best effort. If Share does not show VW Bridge, pin it once in the share sheet. Actual end-to-end execution still needs a device test.
- GPS accuracy is not fabricated. Address is optional (only retained if the same GPS coordinate is shared again); the GPS tracker remains the last vehicle position from Volkswagen, not the phone's position.

## 0.6.15 location and remaining charging time

- Handles spoken numbers such as "One hour and. 45 minutes of charging time left" as 105 minutes, including the exact observed VW accessibility format.
- In the official Volkswagen app, open Map, tap the vehicle, then **Share → VW Bridge → Save & sync**. Or paste the shared Maps link in the bridge's Vehicle location card. No location permission, screen capture, network geocoding or extra API is needed.
- Accepts explicit, validated GPS pin coordinates; does not mistake a map viewport for a vehicle's position. Optionally enter the address displayed in VW. Coordinates are imported only on user confirmation and published exclusively to the user's configured broker, on connection or after a new import. Home Assistant discovers **Vehicle location** (GPS device tracker) and **Vehicle location last shared** (timestamp). The retained JSON includes coordinates, Maps URL and optional address. The tracker displays the last shared position, not continuous live tracking.
- VW's map content is not present in the accessibility tree. Automatic location refresh is not enabled; battery/climate automation is unchanged.

## 0.6.14 remaining charging time
- 1:45 is interpreted as 1 hour and 45 minutes (105 min), including visible value without a unit in the known charging stats field/row. A full duration can supersede a separately exposed hour or minute component, but conflicting full readings remain unknown.
- Handles merged accessibility descriptions with punctuation and split hour/minute nodes inside the remaining-time field. Unrelated departure clocks are excluded. Existing MQTT duration sensor, minute unit and unique ID are unchanged.
- JVM regression reproduces the reported unitless-clock plus partial-minutes case and verifies the 105-minute MQTT payload. A new live diagnostic is needed if the actual VW app does not expose the full time through accessibility.

## 0.6.13 Home Assistant refresh controls
- MQTT device name/model is VW Bridge, manufacturer Twan Jaarsveld; stable device and entity IDs unchanged. Retained odometer config is removed, no new odometer readings or display; existing history is not deleted.
- Independent Battery automatic refresh and Climate automatic refresh controls, each with a 1–60 minute slider (default 5), plus matching MQTT switch and number configuration entities. Existing charging interval/toggle settings are reused for Battery, including charging data, range and SOC. Climate defaults to off.
- Changes made in HA are accepted only from the current connection's non-retained command session and saved in app preferences; state updates are published with retention. HA setting updates do not need an unlocked phone or idle UI. The Android controls reflect the stored settings. Only a local Android toggle authorizes foreground launch for each schedule.
- Replaces the old 15-second passive read loop; disabling a schedule stops its periodic readings without disabling manual commands. When both schedules are due, jobs alternate and run sequentially. They can close a recognized opposite climate/charging popup once to return to the dashboard, never navigate out of an editor or unknown screen, and never apply a vehicle setting. Locked phones defer execution. VW may display cached data.
- Upgrade in place; live HA/phone test still required.

## 0.6.12 whole-number MQTT states
- Numeric vehicle and charging state topics now publish rounded whole numbers directly (e.g. `10` instead of `10.00`), not just a Home Assistant display suggestion. This includes republishing stored values after reconnect. Existing entity IDs and topics remain unchanged.
- Exact original readings remain in the corresponding `/meta` JSON attributes. Climate target remains adjustable in 0.5 °C steps. Unknown charging metrics remain unknown, and status text is unchanged.
- Home Assistant discovery still suggests zero display decimals. If a previously saved display precision overrides the suggestion, open the affected entity's settings in HA and select 0 decimals. No live HA device was available for testing.

## 0.6.11 scheduled charging sync
- Charging card: **Automatic charging sync** (off by default), an interval slider from 1 to 60 minutes (default 5), countdown/status and independent **Open Volkswagen automatically for sync** permission (off by default).
- When enabled, the accessibility service schedules read-only `charging_read` jobs. It reads a recognized charging popup or opens the verified battery tile on the dashboard. Without the launch permission, it waits until Volkswagen is visible; with permission, it can bring VW to the foreground on an unlocked phone. It leaves the popup visible and never clicks Start/Stop during a sync. It does not navigate away from other VW settings/menus. Manual/remote commands and teaching take priority and can cancel an automatic check.
- Disabling automatic sync cancels pending automatic charging jobs and stops scheduling new ones, while retaining the interval. Charging detail telemetry is refreshed automatically only by this schedule; passive vehicle telemetry (battery/range) remains separately controlled. Manual Start/Stop/Refresh still read charging details.
- Interval starts when enabled or the interval is changed. Missed intervals coalesce into one check when available, with no catch-up burst. No wake lock, lock-screen bypass, or VW backend/API calls. Volkswagen may display cached data; updates are read from its UI, not guaranteed server synchronization.
- The timer runs in the enabled Android accessibility service and can be delayed by Android power management. Tests cover interval limits, enabling/disabling, deferral and no backlog; actual device scheduling remains to be tested.

## 0.6.10 climate sheet without optional Window heating; MQTT recovery
- User's latest diagnostic showed a shorter climate sheet without the Window heating menu entry. The old recognition failed on exactly this diagnostic. The new recognition requires the VW sheet, Air Conditioning title, dedicated climate wheel, climate menu and bottom CTA, but does not require the optional Window heating text.
- The reported Start node (bounds 439,2183–529,2234) now resolves within the verified CTA. The tests reproduce the former error and pass on the corrected code. Other charging and climate guards remain.
- MQTT setup, subscription and publication failures are retryable unless the underlying typed failure explicitly indicates an authentication, configuration or certificate problem. A brief reconnect no longer resets the retry backoff immediately; it resets after a minute of stable connectivity. Discovery publications remain ACK-serialized with a brief interval. The connection-loss log includes a safe nested transport-cause classification when available.
- Live VW and the user's MQTT broker are not available for end-to-end testing. MQTT disconnect root cause is not confirmed; the changes correct the observed retry-policy bug and improve diagnostics.

## 0.6.9 climate Start/Stop in the real Compose sheet
- Identifies the actual Volkswagen climate sheet, title, menu and lower `cta_button_compose_view` from the supplied accessibility diagnostic. Only the matching enabled climate action in the verified area is eligible, even if the underlying dashboard exposes charging labels.
- Waits for stable bounds and an enabled action, dispatches a real touch on the live button label, and retries only a rejected dispatch. An accepted touch/click is never repeated; waits up to 60 seconds for the opposite enabled button or verified dashboard state (within command expiry).
- Logs the detected CTA, rejected dispatch, accepted touch/click and state verification. Disabled/conflicting buttons do not count as a verified climate state. Charging actions and MQTT entity IDs are unchanged.
- JVM regression fixtures include the real climate tree and disabled, conflicting, stale background, and charging-only cases. Live Android interaction still needs testing.

## 0.6.8 whole-number display
- Vehicle and charging numeric sensors suggest zero displayed decimals in Home Assistant and the Android app displays rounded whole values. For example, 10.00 kW appears as 10 kW.
- The underlying MQTT payloads and stored raw readings retain their precision. The climate target retains half-degree steps. Existing Home Assistant entity-specific display precision overrides may need to be reset to the integration default or set to 0 manually.
- No changes to VW command execution, MQTT topics or existing entity IDs.

## 0.6.7 real charging accessibility diagnostic
- Recognizes the actual VW Compose charging sheet, including accessibility-only battery percentage, range, the grouped charging details and charging method descriptions.
- Uses the reported Stop charging bounds and restricts the action to the lower button area, excluding the charging-method row. Conflicting state still prevents actuation.
- Regression fixture from the supplied diagnostic verifies 31%, 124 km, charging, 8 kW, 43 km/h, 335 minutes and immediate charging. All existing JVM regression tests pass. Live phone operation still requires user testing.

## 0.6.6 charging popup
- Dedicated built-in Start charging, Stop charging and Refresh charging data commands open the verified battery tile and read the actual charging sheet. Start/Stop checks the current status and exact enabled lower action, clicks once, then verifies the updated status. No cable or unrelated settings are modified. Existing recordings are preserved; disable the charging preset to use recorded actions.
- Home Assistant discovers charging power (kW), charging speed (km/h), remaining charging time (minutes), charging status, charging mode, charging-active binary sensor, and charging last-read timestamp. Existing Battery and Range sensors are also updated from the popup. Charging mode is read-only.
- Missing metrics are published as unknown rather than inventing zero or retaining an old power reading after a new successful popup read. When the popup is not visible, values are the last displayed snapshot, with a timestamp. As of 0.6.11, automatic charging detail reads are separately gated by the optional schedule; use the read-only manual refresh button or HA automation to open the popup. This is not a direct API.
- Charging data parser and geometry tests use screenshot examples; confirm actual Start/Stop operation on the phone.

## 0.6.5 thermostat and temperature wheel
- Home Assistant climate discovery uses Off and Heat/Cool (vehicle preconditioning), explicit power on/off actions and a single half-degree target temperature. The existing entity unique ID is unchanged. Legacy incoming Auto commands are still accepted.
- The reported Volkswagen accessibility tree identifies `clima_compose_view` and the selected number between adjacent half-degree labels. The bridge reads this exact verified wheel and makes bounded horizontal swipes, checking the displayed target after every swipe. If a usable native range is exposed, it is preferred. It does not publish an unconfirmed requested setpoint.
- The preset uses a provisional 16–30 °C control range until a native range is observed. If the car's UI cannot reach a value, the command fails instead of claiming success. No independent confirmation from the car API is available.
- Set climate temperature is available as a local test. New HA target changes may queue behind a climate-start command; only the latest waiting remote temperature is kept.
- Upgrade from 0.6.4 without uninstalling; reconnect MQTT so Home Assistant receives updated discovery.

## 0.6.4 charge limit Save
- The charging limit slider changes a draft. The bridge now waits for the requested value and the enabled **Save** action in the top-right of the verified VW Settings editor. It presses Save once, then verifies the saved value on the clean Settings screen (reopening Settings if returned to the dashboard).
- It does not publish an unsaved draft as confirmed telemetry or save edits that were already pending before the command began. Start on the dashboard or clean Settings screen. If Save or readback cannot be confirmed, the command fails without submitting a second Save.
- No direct vehicle API is used: verification is of the value displayed by Volkswagen after Save, not independent confirmation from the vehicle.

## 0.6.3 battery and range
- Recognizes the actual VW Compose accessibility tree (navigation labels with "Open details", "Climate control", explicit range in kilometres, and the battery percentage text).
- Reads verified battery/range values from the dashboard, even when presented as separate accessible number/unit elements. If necessary, a battery-only refresh can open the battery details by the visible tile; it never presses Start/Stop.
- A dedicated **Refresh battery / range** local test and HA button work without a recorded routine. Passive reading works when Volkswagen is visible/unlocked. Old recordings are preserved.
- Values are the last displayed app readings, not a direct API or guaranteed live car readings. Ambiguous values are not published.

## 0.6.2 MQTT availability fix

Home Assistant previously used both the real broker availability and an internal readiness topic as entity availability, so any running command intentionally made climate, charge limit and buttons appear unavailable. These entities now depend only on `<prefix>/availability` (the real MQTT online/offline state and last will). Running, queued, or recording operations publish a separate **Bridge busy** diagnostic binary sensor. **Ready for commands** separately reports whether the phone is unlocked, VW is available for the chosen foreground policy, and no operation is active. New HA commands during busy/locked/not-ready states are still refused with a reason rather than starting an overlapping operation. This does not bypass Android's lock screen.

After installing over the old version, wait for **Home Assistant discovery published** in VW Bridge. If retained old configs remain, tap **Publish Home Assistant device** while MQTT is connected. Existing entity unique IDs, broker settings, state topics, command protocol, routines and VW vehicle actions are unchanged. The two diagnostic entities are additional.

Discovery configs are now sent one QoS 1 acknowledgement at a time instead of a large simultaneous publish burst. Paho's in-flight capacity is increased to accommodate startup telemetry and command result state messages; failed discovery attempts show the actual topic/error and back off before retrying. Actual transient connection failures reconnect sooner with capped exponential backoff; wrong credentials, invalid settings or authorization failures still require correction. These changes do not guarantee Wi-Fi, VPN or broker availability.

JVM tests verify all climate, number and button entities stay available when readiness is false and busy is true, and that actual broker-offline state makes them unavailable. Existing telemetry, VW screen-recognition and command-safety tests passed. A local MQTT protocol fixture verified login, subscription and QoS 1 publication. APK signing and archive verification passed. No live Home Assistant deployment, broker or phone was available for end-to-end testing.

## 0.6.1 climate navigation fix

The old release relied on Android's accessibility-click action, which can return success without delivering a real touch to the VW card. The new climate-only path recognizes both separate and merged Air Conditioning labels, verifies their current widget bounds against the dashboard layout and neighboring battery/navigation labels, and tries a normal accessibility click. If the recognized dashboard is still visible 2.5 seconds later, it dispatches a real tap to the identified on-screen widget. If accessibility-click is unavailable, the tap is tried immediately. An actual touch is preferred for the identified Start/Stop control in the confirmed climate panel. The bridge never stores or replays fixed coordinates in this path. It checks the current VW window, avoids competing windows covering the tap, does not tap a generic Start from the charging sheet, waits up to 45 seconds for the actual UI mode after a Start/Stop action, and does not repeat an accepted climate actuation.

After updating, turn VW Bridge Accessibility off and on once if the gesture capability is not available. Start with **Refresh climate status** on the VW dashboard to test just opening the panel. Then test Start/Stop. Failure logs now include detected climate-label bounds; **Inspect Volkswagen controls → Copy UI details** includes widget bounds and descriptions. The working charge limit slider code and MQTT command/discovery protocol are unchanged from 0.6.0 (the device version is updated). The user confirmed the charge-limit function in 0.6.0. Geometry, label matching, previous entity-discovery fixtures and APK signature have been tested; no live Android session was available.

## Built-in Volkswagen controls (0.6.0)

This version adds a preset for the English VW app layouts shown in the user's dashboard, Air Conditioning bottom sheet, charging bottom sheet and Settings screenshots. No retraining is required for the preset climate actions or charging limit. The earlier recorder remains available; disable **Use built-in English VW climate layout** to use an existing climate recording instead.

- From the VW vehicle dashboard, open VW Bridge and run **Start climate** or **Stop climate** in Volkswagen controls. The bridge opens the actual **Air Conditioning** tile, requires the climate panel (Air Conditioning, Window heating and a Start/Stop control), and only then presses the appropriate unique button. It distinguishes the charge popup and never blindly presses its generic Start control. If already in the requested state, it does not click.
- **Refresh climate status** reads the actual mode and checks whether Android exposes a compatible temperature picker. Temperature control is only added to Home Assistant once the actual accessible Celsius range has been observed. It does not infer a temperature range or perform blind swipes.
- **Read charging limit** opens the dashboard **Settings** page, matches **Charging up to (50–100%)** and settings page anchors, and reads the current setting. Choose 50, 60, 70, 80, 90 or 100% in the bridge and tap **Set charging limit**. If an accessible unique slider exposes a verified range, the bridge uses Android's set-progress action once and waits for the displayed value. It never sets a nearby switch or unconditionally retries. The setting does not override location-specific charging targets.
- If the expected accessible elements are absent, open **Inspect Volkswagen controls**, navigate manually to the relevant screen and choose **Copy UI details**. Review the copied text for personal information before sending it. The diagnostic includes visible UI labels, widget classes, view IDs, and range metadata; nothing is sent automatically.
- The built-in routines require the correct vehicle dashboard or a recognized screen. Start on the correct car. They fail closed on ambiguity, login, lock or foreground change. A successful result means the VW **app displayed** the requested setting; it does not prove a backend/vehicle acknowledgement.
- Battery and range are now passively read on the recognized dashboard, even without a recording, when the optional passive refresh setting is on. Refresh vehicle data without a recorded routine reads them from the dashboard. For odometer or other inaccessible/missing values, teach a data routine as before.

### Home Assistant entities
With MQTT connected and discovery enabled, **VW Bridge** now publishes a native MQTT `climate` entity named **Air Conditioning**, with HVAC modes **off** and **auto** (VW manages heating/cooling). Mode state comes from the actual VW screen; optimistic mode is disabled. Start/Stop button discovery configs are cleared when the climate entity is active. The target-temperature controls appear after a compatible accessible picker is detected; then HA uses its observed min/max and 0.5°C step. A separate non-optimistic MQTT `number` entity **Charging limit** has a slider from 50% to 100%, step 10%. Use the **Refresh climate** and **Read charging limit** buttons to read initial values. Existing battery/range/odometer sensors remain. Command execution requires the bridge to be awake and ready; optional automatic VW foreground launch is still off by default. Busy/readiness does not affect MQTT entity availability.

Additional retained state topics under the configured prefix:
- `telemetry/climate`: `auto` or `off`, from VW UI; `telemetry/climate/meta` records the read time.
- `telemetry/charge_limit_percent`: current confirmed displayed limit, with `/meta` JSON.
- `telemetry/climate_target_c`: accessible observed target temperature, with `/meta` JSON.

Raw JSON command requests can use `charge_limit` with integer `"limit":80`, `charge_limit_read`, `climate_read`, or `climate_temperature` with `"temperature":19.5` (when a compatible range is known). All earlier timestamps, unique request IDs, non-retained messages and authorization requirements still apply.

## Quick test — no MQTT

1. **Upgrade:** install 0.6.22 over 0.6.21, 0.6.20, 0.6.19, 0.6.18, 0.6.17, 0.6.16, 0.6.15, 0.6.14, 0.6.13, 0.6.12, 0.6.11, 0.6.10, 0.6.9, 0.6.8, 0.6.7, 0.6.6, 0.6.5, 0.6.4, 0.6.3, 0.6.2, 0.6.1, 0.6.0, 0.5.0, 0.4.0, 0.3.0 or 0.2.0; the certificate and application ID are unchanged, so existing recordings and settings are retained. If coming directly from 0.1.0, uninstall that first (the 0.1.0 signing key is unavailable, so its settings will be lost). Download/install `VW-Bridge-0.6.22.apk` on your Android phone. Android may ask you to allow installation from the browser/files app. Install only if you trust and have reviewed the provided code.
2. Open the official Volkswagen app, log in manually, select your ID.4, and return to its main vehicle screen. Do not teach while driving.
3. Open VW Bridge, tap **Open Accessibility settings**, and enable **VW Bridge controls**. On Android 13+, if Android displays "Restricted setting", open Android Settings → Apps → VW Bridge → three-dot menu → Allow restricted settings (if offered), then return to Accessibility. This is Android's user-controlled permission setting; never disable Play Protect, the secure lock screen, or device-management protections.
4. For a real test, start with the car parked and climate off. Return to the usual vehicle screen, switch to VW Bridge, select **Record** under **Start climate** and accept the warning.
5. The official app opens with a small **REC** panel. Tap the actual controls in the VW app normally, including opening the climate screen and starting climate. The count on the REC panel increases when Android provides a recordable click. Wait until the count increases before tapping the next button. **Save** records the sequence and returns to VW Bridge.
6. If a click does not increase the count, return to its starting screen and use **Pick list** to select the relevant visible control; the bridge clicks it and records it. Use **Undo** to remove the last recorded step (it does not reverse a vehicle action), **Move** to relocate the panel, or **Cancel** to discard the new recording. Existing saved routines are only replaced on Save. For read routines, choose **Value** for the last step. Do not record generic toggles or unrelated/vehicle-security actions.
7. For replay, manually stop climate again and return to exactly the same VW starting screen you used for teaching. Return to VW Bridge, choose **Run test** and confirm. Check the VW screen and the vehicle. The bridge reports accepted UI clicks, not backend confirmation.
8. Record stop climate separately from the correct climate-on starting state. You can also record charging start/stop and a selected status read (the read must have a stable, unique resource ID). The status read routine can include navigation and one final read. Tap the saved step count in VW Bridge to review the sequence. If needed, **Inspect Volkswagen controls** → **Controls** or **Values** shows accessible items without clicking them. Up to 40 steps per routine. Use **Tap select** to select a real accessible control directly (the tap chooses a control; coordinates are not replayed). **Steps** shows the sequence and provides explicit 2/5/10/20-second waits, Android Back, and scroll up/down where there is exactly one accessible scroll container. Regular physical Back and swipes are not automatically captured. Replay waits up to 20 seconds for each next control. Total runtime is capped by the command expiry (120 seconds remotely, 240 seconds for local tests).

If labels are absent or the click is missing/ambiguous, do not guess coordinates. The current VW UI might not expose actionable accessibility nodes. Copy the bridge activity log, tell me the phone model/Android version, VW app version, and which screen/control failed; optionally share a screenshot with your vehicle/account information redacted. I can adapt the next version. The bridge does not inspect unrelated apps, tap arbitrary coordinates, or bypass authentication. Location refresh uses temporary VW map screenshots and reads the Android share chooser only during the explicit map workflow; other controls use verified accessibility widget bounds.

## Vehicle readings and MQTT sensors (0.5.0)

1. Open VW to the usual vehicle dashboard and then return to VW Bridge. Under **Refresh vehicle data**, tap **Record**.
2. On the VW screen showing the battery percentage, choose **Data → Battery** and select the correct visible number with %.
3. Record navigation to the battery and range screens if needed, using normal taps, Tap select, Pick list, or the explicit Back/Scroll options in Steps. For each value use **Data → Battery** or **Data → Range** and choose the real number with its unit. Record navigation only, not vehicle-changing actions. End on the original screen if possible so the next refresh can start there.
4. Save. The actual values selected during recording are saved with their read times and sent to MQTT if connected. **Run test** (or the HA **Refresh vehicle data** button, after discovery) replays the navigation and reads updated values. A missing/ambiguous value stops the routine; earlier successful readings remain available.
5. Automatic refresh is controlled by the separate Battery and Climate switches and interval sliders, locally or through HA. Turn both off if you only want manual reads.

Retained MQTT values (numeric; default prefix `vwbridge/id4`):

| Topic suffix | Reading |
|---|---|
| `telemetry/battery_percent` | Battery % |
| `telemetry/range_km` | Range km |
| `telemetry/last_update` | ISO 8601 UTC timestamp of latest screen read |

Each numeric topic also has a `/meta` JSON topic with `value`, `read_at` (UTC ISO string) and `timestamp` (Unix milliseconds). Disconnected readings are cached and republished on reconnect with their original timestamps. Home Assistant automatically discovers the three numeric sensors and timestamp. Values are unknown until a valid reading; retain last known values even when VW/bridge is unavailable. A screen read time is not a car/backend update time. The app does not fetch VW's server independently. If VW displays numbers only in inaccessible graphics or splits numbers and units across unrelated elements, the current selector might not recognize them. The parser refuses ambiguous values and impossible units/ranges.

## MQTT (optional, after successful local tests)

Use a broker you manage with a dedicated username/password and topic-based ACL. No VW credentials are needed. Enter these fields separately:
- **Broker IP address / hostname:** the address of your MQTT server (e.g. `192.168.1.10` for Home Assistant/Mosquitto on your LAN, not a URL and without a port).
- **Port:** 1883 by default for local unencrypted MQTT; 8883 usually for TLS. Enter any custom port configured on your broker.
- **Username / MQTT password:** the MQTT broker credentials. Leave a password blank only to reuse a saved password associated with the same broker host and username.
- **Use TLS encryption (SSL):** off for a trusted private network/VPN on a configured non-TLS listener; on for encrypted MQTT with a system-trusted certificate and matching hostname. The port changes automatically only when it was the other standard port. Non-TLS sockets are restricted to private/local addresses; the app never automatically downgrades TLS.
- **Test login:** independent MQTT login/CONNACK test, does not require Accessibility and does not subscribe or send commands. Incorrect password, unauthorized access, certificate errors, connection refusals and timeouts show specific diagnostics.
- **Save & connect:** explicitly enables remote MQTT commands and subscribes to the command topic once Accessibility is active. Status reports the login, subscription and availability acknowledgement. **Disconnect MQTT** disables the connection and queued remote actions.

### Home Assistant MQTT Discovery

**Test login** only authenticates; it does not create a Home Assistant device. After testing, enable Accessibility, keep **Home Assistant automatic device discovery** enabled, leave its prefix as `homeassistant` (unless you customized HA), and press **Save & connect**. The app publishes retained discovery configuration on the broker after successfully connecting. The status shows whether discovery publications were acknowledged by the broker. The **Publish Home Assistant device** button repeats discovery while connected.
 
In Home Assistant, go to **Settings → Devices & services → MQTT → Devices**, and look for the device **VW Bridge**. It contains a connection diagnostic, last command result, three vehicle value sensors, a last-read timestamp sensor, and one button for each action recorded in VW Bridge. Unrecorded actions do not have buttons; after recording, new buttons are discovered automatically. The MQTT user must be allowed to read/write the appropriate VW Bridge topics and publish the configuration topics under `homeassistant/#` (or your configured discovery prefix). Home Assistant must use the same broker, have discovery enabled, and be permitted to subscribe to those topics.
 
Controls use a short-lived connection-scoped token and QoS 0 non-retained messages (retained, duplicate/old-session and untrained button requests are rejected). Each accepted press receives a fresh 120-second command expiry. The entities remain MQTT-available when the broker connection is online, including while locked/busy. Ready for commands is separately true only when the phone is unlocked, the service is idle and Volkswagen is in the foreground or automatic foreground launch was allowed. Requests when not ready are rejected. The last result describes bridge execution, not vehicle backend confirmation. No Home Assistant login or Volkswagen login credentials are collected by the bridge. The existing JSON command format and topics remain unchanged.
 
If you disable discovery, the bridge clears only its own discovery topics on the current broker when connected. Disconnect leaves entities offline instead of deleting them. If you change brokers, old retained topics on the previous broker may require manual cleanup.
 
Do not expose an unsecured broker to the internet. Broker passwords are encrypted at rest using Android Keystore; app backups are disabled. The bridge does not supply or run a broker. TLS with a self-signed certificate requires configuring a trusted certificate on the broker/device; the app does not bypass certificate validation.

- Topic prefix: `vwbridge/id4` (customizable)
- `<prefix>/command`: incoming JSON commands, QoS 1, **retain false**.
- `<prefix>/result`: command result JSON, QoS 1, non-retained.
- `<prefix>/availability`: online/offline, retained; offline is also the MQTT last will.
- Whitelisted commands: `climate_start`, `climate_stop`, `charging_start`, `charging_stop`, `status_read`, `vehicle_data`, `charge_limit`, `charge_limit_read`, `climate_read`, `climate_temperature`, `battery_range_read`, `charging_read`. The built-in functions do not require a recording; other actions do. Remote commands are rejected while the local recorder/inspector is open. The bridge does not support arbitrary selectors/commands coming from the broker.
- IDs must be unique, 1–80 letters/digits/underscore/dot/hyphen/colon. Timestamps are Unix milliseconds. Expiry must be after issuance and no more than 120 seconds later. The phone must have accurate time. Duplicate IDs and retained requests are rejected/ignored; queued requests are not persisted across process death.

Example message with **fresh timestamps generated when you send it**:
```json
{"id":"ha-1760000000000-123456","command":"climate_start","issued_at":1760000000000,"expires_at":1760000090000}
```
The fixed timestamps above are illustrative and are expired. Use the included Home Assistant script for dynamic timestamps. For Mosquitto on a terminal:
```bash
NOW=$(python3 -c 'import time; print(int(time.time()*1000))')
mosquitto_pub -h BROKER -p 8883 --cafile /path/to/ca.pem -u USER -P PASSWORD -q 1 -t vwbridge/id4/command -m "{\"id\":\"manual-${NOW}\",\"command\":\"climate_start\",\"issued_at\":${NOW},\"expires_at\":$((NOW+90000))}"
```
Avoid pasting real passwords into shell history; use a protected client configuration instead.

Result states include queued, running, rejected, expired, failed, interrupted, cancelled, status_read, vehicle_data_read, and ui_actions_completed_unverified. The last state is NOT proof that the car accepted the command. Availability means only that the bridge has connected to the MQTT broker.

MQTT is disabled until you explicitly tap Save & connect. By default, remote commands wait for Volkswagen to be in the foreground on an unlocked, interactive phone. You can opt into opening Volkswagen automatically over another app, which may interrupt you. Locked/screen-off phones never execute; requests expire, and a lock or app switch interrupts a current run without retrying already clicked steps. Background connectivity, automatic rebind after reboot/unlock, and launches depend on Android/OEM battery management. A permanently locked primary phone is not an unattended vehicle controller; the bridge does not bypass keyguard. If your phone kills the bridge, you may consider Android's per-app battery settings, keeping your normal lock security.

## Build and verification

Open this project in Android Studio with JDK 17+ and Android SDK 35. Sync Gradle (Android Gradle Plugin 8.7.3; Gradle 8.9), then Build → Build APK(s). Alternatively use your local Gradle 8.9: `gradle :app:assembleDebug`. Eclipse Paho Java MQTT Client 1.2.5 is the only external dependency; see its license (EPL 2.0/EDL 1.0) at https://github.com/eclipse-paho/paho.mqtt.java. The provided APK was built using Android SDK 35 build tools, ECJ and D8 and signed with a prototype certificate. A source build will use a different local signing key; uninstall/reinstall if Android reports signature conflict (saved routines will be lost). The prototype signing key is not included. The distributed 0.6.22 APK is signed with the same certificate as 0.2.0 through 0.6.21.

Build validation: Java compilation, Android resource/manifest linking, DEX conversion, ZIP integrity, signature verification, package/SDK inspection. The recorder uses VW-specific click events and recent accessible controls to identify taps; it does not globally capture touch coordinates. A JVM smoke test used the same MQTT settings/transport code and a local test broker, verifying successful authentication, incorrect credentials, unauthorized credentials, custom port, command subscription, QoS 1 publish, and blocking a public plaintext socket. Home Assistant discovery JSON generation, numeric sensor units and topics, grouping, button eligibility, current-session/nonretained command filtering, localized numeric parsing and timestamps were also tested on the JVM against an org.json runtime. No physical phone, VW account, live Home Assistant instance, live user MQTT broker or Android runtime was available, so the actual phone connection and vehicle effects remain to be verified.

Official references:
- Android AccessibilityService: https://developer.android.com/guide/topics/ui/accessibility/views/service
- Android restricted settings: https://support.google.com/android/answer/12623953
- Official EU Volkswagen app: https://play.google.com/store/apps/details?id=com.volkswagen.weconnect


## 0.6.0 verification
Screen classification was tested against text fixtures transcribed from the four supplied screenshots. Tests cover rejecting the charging sheet as climate, distinguishing settings from climate settings, parsing battery/range, refusing ambiguous target limits, corroborating range scales, validating temperature values, MQTT climate and number discovery, session filtering and non-optimistic UI state. Android compilation, resource linking, DEX conversion, archive integrity and signature checks passed. There was no physical phone, live Volkswagen accessibility tree, MQTT broker or running Home Assistant deployment available: actual VW slider and temperature wheel accessibility require phone testing. Official references: https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction and https://www.home-assistant.io/integrations/climate.mqtt/ and https://www.home-assistant.io/integrations/number.mqtt/.
