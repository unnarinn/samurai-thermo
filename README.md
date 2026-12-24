# Samurai Thermo

A simple reader for the Ninja ProChef WP100 meat thermometer. It shows the meat and ambient temperature, says when the food will be ready, and rings when it is.

The thermometer broadcasts its readings over Bluetooth, unencrypted, about four times a second. Samurai Thermo only listens. It never connects to the thermometer or writes to it, and it needs no account and no internet.

## Android app

`android/` is a native Kotlin app for Android 13 and newer. Build and install it with a phone connected by USB:

    cd android
    ./gradlew :app:installRelease

Building needs JDK 21 and the Android SDK. Run the tests with `./gradlew :app:testDebugUnitTest`.

- Set a target by tapping the ring, dragging the marker, using − and +, or typing it. A target is all the alarm needs.
- The alarm rings when the meat reaches the target, and when the signal is lost for a minute during a cook. It says whether the base lost the probe or your phone lost the base.
- Any volume button stops the alarm, in any app and with the screen off. The power button doesn't.
- With a target set, the app keeps listening while it is closed and the screen is off.
- Close the official Ninja app first (force stop it). While that app is connected to the thermometer, the thermometer doesn't broadcast, so nothing else can hear it.
- Stopping the alarm at the target ends the cook. Once the meat reading falls 2° below the target, or the signal goes, the target clears itself. If you only moved the probe, set the target again.
- To stop before the target is reached, tap End cook in the notification or in the signal lost message. It clears the target, and with the app closed it stops listening. The readings stay saved.
- On a Samsung phone, add Samurai Thermo to Settings > Battery > Background usage limits > Never sleeping apps.

Debug builds accept made-up readings, for trying things without a thermometer:

    adb shell am broadcast -n dev.samurai.thermo/.FakeReading --es meat 44.0 --es ambient 118.4

## On a computer

`app.py` saves a reading every 5 seconds to `data/readings.csv` and shows a live page at http://localhost:8765. The alarm on that page only sounds while its tab is open.

    python -m venv .venv
    .venv/Scripts/pip install -r requirements.txt
    .venv/Scripts/python app.py

## The broadcast

Manufacturer data for company `0x0C4F`, 14 bytes:

| Bytes | Meaning |
|---|---|
| 0–3 | `06 64 01 01`. Byte 2 is 0 when the base has no link to the probe. The rest never changes. Byte 1 looks like a battery level, but [it is 100 on a nearly empty thermometer too](https://github.com/nanogennari/fun/blob/HEAD/PROTOCOL.md) |
| 4–9 | The probe's Bluetooth address, reversed. Zeros for a few seconds after the probe leaves its case |
| 10–11 | Meat, tenths of °F, little-endian |
| 12–13 | Ambient, tenths of °F, little-endian |

`FF FF` instead of a temperature means there is no value.

With the probe in its case, the base stops broadcasting. Neither the base nor the probe reports a battery level, in the broadcast or as a standard Bluetooth service.

## The forecast

It tries many sizes of meat and ways of heating it (air to surface to core, with some loss to evaporation), keeps those that fit the last two and a half hours best, and runs them forward. The range shows how much they disagree.

It starts after 4 minutes. Quick cooks usually get a time within 10 minutes. In a slow roast the middle hardly warms at first, so expect a rough range or "Too early to say" for the first 20 to 40 minutes. Big cuts cooked past 75 °C often stall for hours, so those times stay rough.

It was tuned on simulated cooks and checked against one real one.
