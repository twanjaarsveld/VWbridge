 # VW Bridge

Control your Volkswagen through Home Assistant.

Since Volkswagen shut down its API access for third-party integrations, VW Bridge provides an alternative by automatically controlling the official Volkswagen Android app.

VW Bridge runs on a spare Android phone and communicates with Home Assistant through MQTT.

No root access or Volkswagen API required.

## Features

- Home Assistant automatic MQTT discovery
- Vehicle battery percentage
- Remaining vehicle range
- Start and stop charging
- Adjustable charging limit
- Charging power (kW)
- Charging speed (km/h)
- Remaining charging time
- Climate control
- Adjustable climate temperature
- Vehicle GPS location (experimental)
- Automatic data refresh
- Adjustable refresh intervals through Home Assistant
- Automatic phone screen wake, unlock and lock
- Bridge phone battery voltage monitoring
- Custom action recording
- Offline testing without MQTT
- English and Dutch Volkswagen app support
- Odometer synchronization
- Automatic GitHub APK update downloads (v0.6.30+)

## Requirements

- A spare Android phone (Android 11 or newer recommended)
- Google Play Store support
- The official Volkswagen app
- A Volkswagen account with a connected vehicle
- An MQTT broker, such as Mosquitto
- Home Assistant with the MQTT integration

## Installation

1. Install the official Volkswagen app from Google Play.
2. Log in to your Volkswagen account and select your vehicle.
3. Download and install the VW Bridge APK.
4. Open VW Bridge and enable its Accessibility service.
5. Test the vehicle controls directly from VW Bridge.

## App updates

Starting with v0.6.30, VW Bridge checks the latest stable GitHub release every six hours and automatically downloads a newer signed APK. Turn automatic downloads off or check manually under **App updates**. Tap **Install update** and confirm the Android installer; existing settings are preserved.

## MQTT setup

Enter your MQTT broker details in VW Bridge:

- Broker IP address
- Port
- Username
- Password

For a trusted local MQTT broker, the default port is 1883.

Enable Home Assistant automatic discovery and press **Save & connect**.

VW Bridge will automatically appear under:

Settings → Devices & services → MQTT → Devices

## Dedicated bridge phone

For fully automated operation, use a spare Android phone without a PIN, password or pattern and keep it in a physically secure location.

Enable **Wake and lock screen automatically** in VW Bridge.

The phone can automatically:

1. Receive a command from Home Assistant.
2. Wake and unlock the screen.
3. Open and control the Volkswagen app.
4. Send updated vehicle data through MQTT.
5. Lock and turn off the screen if the bridge woke it.

Keep the phone connected to power and disable battery optimization for VW Bridge.

## Automatic refresh

Battery, charging, climate and location data can be refreshed automatically.

Refresh intervals can be configured from 1 to 60 minutes in VW Bridge or Home Assistant. Automatic refresh can also be disabled.

## Building from source

1. Download or clone this repository.
2. Open the project in Android Studio.
3. Install Android SDK 35 and use JDK 17 or newer.
4. Sync Gradle.
5. Build the APK.

## Limitations

This project is experimental. Volkswagen app updates and different Android devices may affect functionality.

Automatic GPS location sharing is still under development.

## Disclaimer

VW Bridge is an unofficial project and is not affiliated with or endorsed by Volkswagen.

## License

MIT License

Developed by Twan Jaarsveld.
