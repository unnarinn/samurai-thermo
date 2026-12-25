# How it works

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

## After the target

Stopping the alarm at the target ends the cook. Once the meat reading falls 2° below the target, or the signal goes, the target clears itself. If you only moved the probe, set the target again.

## Trying it without a thermometer

Debug builds accept made-up readings:

    adb shell am broadcast -n dev.samurai.thermo/.FakeReading --es meat 44.0 --es ambient 118.4
