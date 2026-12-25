# Samurai Thermo

A simple Android app for the Ninja ProChef WP100 meat thermometer.

Compared with the Ninja app, it adds:

- Muting the alarm with the volume buttons.
- Temperature history.
- Temperatures with a decimal, like 47.2°.
- How fast the meat is heating, in degrees per hour.
- No account needed.
- Way simpler UI and functionality, easier to use (in my opinion).

## What it does

<p>
  <img src="docs/cooking.png" width="30%" alt="A cook in progress: meat at 47.2°, target 60°, ready around 18:41">
  <img src="docs/alarm.png" width="30%" alt="Target reached at 60.1°, with a big Stop alarm button">
  <img src="docs/dark.png" width="30%" alt="The same cook in dark mode">
</p>

- Shows the meat and ambient temperature.
- Rings when the meat reaches your target, or when the signal is lost for a minute.
- Any volume button mutes the alarm, also when the phone is locked.
- Shows the temperature history of the whole cook as a graph. The computer version also has a table.
- Estimates when the food will be ready.
- Works with the app closed, and without internet.

## Install

You need an Android 13 or newer phone connected by USB, JDK 21 and the Android SDK.

    cd android
    ./gradlew :app:installRelease

On a Samsung phone, also add Samurai Thermo to Settings > Battery > Background usage limits > Never sleeping apps.

## Use

1. Force stop the Ninja app. While it is connected, the thermometer doesn't send anything to other apps.
2. Take the probe out of its case and open Samurai Thermo.
3. Set a target: tap the ring, use − and +, or type it.
4. When it rings, press a volume button or tap Stop alarm. The power button doesn't mute it.

Stopping the alarm at the target ends the cook. To stop earlier, tap End cook in the notification or in the signal lost message. The readings stay saved.

## On a computer

`app.py` saves the readings to `data/readings.csv` and shows them live at http://localhost:8765, as a graph and a table. The alarm on that page only sounds while its tab is open.

    python -m venv .venv
    .venv/Scripts/pip install -r requirements.txt
    .venv/Scripts/python app.py

## To do

Support slow cooks, like brisket and pork shoulder:

- Ring when the ambient temperature drops or climbs too far, for example when the coals die out.
- Give a useful ready time through the stall, when the meat can stop warming for hours.
- Alerts for the steps along the way, like when to wrap the meat and when it has rested.

## More

The app only listens to what the thermometer already broadcasts over Bluetooth. It never connects to it or changes anything on it. The format, and how the forecast works, are in [docs/how-it-works.md](docs/how-it-works.md).

Run the tests with `./gradlew :app:testDebugUnitTest` in `android/`.
