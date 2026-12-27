# Samurai Thermo

A simple Android app for the Ninja ProChef WP100 meat thermometer.

Compared with the Ninja app, it adds:

- Muting the alarm with the volume buttons.
- Limits for the ambient temperature, with an alarm.
- Temperature history.
- Temperatures with a decimal, like 47.2°.
- How fast the meat is heating, in degrees per hour.
- No account needed.
- Way simpler UI and functionality, easier to use (in my opinion).

## What it does

<p>
  <img src="docs/cooking.png" width="30%" alt="A cook in progress: meat at 47.2°, target 60°, ready around 21:02">
  <img src="docs/alarm.png" width="30%" alt="Target reached at 60.0°, with a big Stop alarm button">
  <img src="docs/dark.png" width="30%" alt="The same cook in dark mode">
</p>

- Shows the meat and ambient temperature.
- Lets you pick the meat and how done you want it, instead of a temperature. The list can be changed. Its temperatures are what cooks aim for, not official food safety advice.
- Rings when the meat reaches your target, or when the signal is lost.
- Rings when the ambient temperature drops or climbs too far, if you set limits for it.
- Any volume button mutes the alarm, also when the phone is locked.
- Shows the temperature history of the whole cook as a graph, and keeps past cooks. The computer version also has a table.
- Estimates when the food will be ready, also in slow cooks where the meat stops warming for hours.
- Tells you when a large cut has stopped warming, which is when wrapping it helps, and when the meat has rested.
- Shows °C or °F.
- Works with the app closed, and without internet.

## Install

You need an Android 13 or newer phone connected by USB, JDK 21 and the Android SDK.

    cd android
    ./gradlew :app:installRelease

On a Samsung phone, also add Samurai Thermo to Settings > Battery > Background usage limits > Never sleeping apps.

## Use

1. Force stop the Ninja app. While it is connected, the thermometer doesn't send anything to other apps.
2. Take the probe out of the base and open Samurai Thermo.
3. Set a target: tap the ring, use − and +, type it, or hold it and drag down to pick the meat and how done you want it.
4. If you want to be warned about the oven, tap Ambient and set limits.
5. When it rings, press a volume button or tap Stop alarm. The power button doesn't mute it.

With two of these thermometers in range, set the target while the app shows the right one. Until you clear the target, it ignores the other.

After the target, the app follows the meat while it rests, until the probe comes out. To stop earlier, tap × next to Target, or End cook in the notification or in the signal lost message. That also clears the graph. Past cooks shows when no target is set.

In the settings (top right) you can change between °C and °F, and change what comes up under the target: the temperatures with their names and colors, and the categories and their order.

<p>
  <img src="docs/pick.png" width="30%" alt="The target held: beef is picked, with its temperatures below from rare 50° to brisket 93°">
  <img src="docs/settings.png" width="30%" alt="The settings: °C or °F, and the list of meats">
  <img src="docs/edit.png" width="30%" alt="Changing the beef category: its name, icon and temperatures">
</p>

## On a computer

`app.py` saves the readings to `data/readings.csv` and shows them live at http://localhost:8765, as a graph and a table. The alarm on that page only sounds while its tab is open, and it has no ambient limits or past cooks.

    python -m venv .venv
    .venv/Scripts/pip install -r requirements.txt
    .venv/Scripts/python app.py

On macOS and Linux it is `.venv/bin/` instead of `.venv/Scripts/`. With two thermometers in range, it follows the one it hears first.

## More

The app only listens to what the thermometer already broadcasts over Bluetooth. It never connects to it or changes anything on it. The format, and how the forecast works, are in [docs/how-it-works.md](docs/how-it-works.md).

Run the tests with `./gradlew :app:testDebugUnitTest` in `android/`.

## Licence

[GPLv3](LICENSE), © 2026 unnarinn. The font and some of the icons keep their own licences: [Albert Sans](android/AlbertSans-license.txt), [Lucide](android/app/src/main/resources/licenses/Lucide.txt) and [Material Design Icons](android/app/src/main/resources/licenses/MaterialDesignIcons.txt).

---

Co-authored by Claude. Not made by or connected to Ninja.
