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

A small neural network looks at how the meat has warmed so far and gives a time and a range. It learned from 9,000 made-up cooks and 187 recorded curves from 156 cooks, from steaks to 20-hour briskets. The numbers it learned are in `forecast.txt`, which the app and the web page share.

How far off it was through the whole cook, on recorded cooks it had not learned from:

| | Typically | Four times out of five within |
|---|---|---|
| Slow cooks | 31% of the time left | 66% |
| Roasts | 19% | 48% |
| Quick cooks | 22% | 40% |

So with four hours left in a slow cook, expect it to be more than an hour off, and sometimes nearly three. In a roast with one hour left it is typically about ten minutes off. The range holds about four times out of five.

If the range is wide, the app says "Very roughly" instead of "Ready around". For targets of 80° and up it always does until the last 10 degrees, because a large cut can stop warming for hours just when it looks nearly done.

It starts after 3 minutes, but says "Too early to say" until the middle of the meat has warmed by a degree. While the meat is cooling down it gives no time. It cannot tell that the oven is too cool to ever get there.

It does not look at the ambient temperature. The sensor sits in the handle, against the meat, and reads far below the oven: 75° in an oven at 100° in one cook. Using it made the forecast worse on that cook and hardly better on others.

[forecast/train](../forecast/train) has the code that trains it. The recorded cooks are not included, because they belong to the people who shared them.

## Ambient limits

Nothing rings unless you set limits.

- On the way up to the lower limit, rising is fine. Falling 3° below the highest point for 15 minutes rings. If it levels off below the limit you get a notification, once.
- After it has reached the lower limit, 15 minutes below it rings.
- Five minutes above the upper limit rings, or more than 15° above it at once.
- It stays quiet while the temperature is on its way back. Stop gives at least half an hour of peace.
- A new piece of meat starts from the beginning.

## Lost signal

It rings after a tenth of the time left, at least 1 minute and at most 10. If you stop it and the signal stays away, it rings again after 15 minutes. Stop it a second time and it stays quiet until the signal has been back.

## After the target

The alarm rings until you stop it. Then the app follows the meat while it rests, and shows how hot it got. It rings once more if the meat is still in the heat 10 minutes later and 3° over the target.

The target clears itself when the meat has cooled, or when the probe comes out of it or is put away. You can still push it into another spot: if that one isn't done, tap Carry on and it rings again at the target. Raising the target also carries on with the same cook.

## Trying it without a thermometer

Debug builds accept made-up readings:

    adb shell am broadcast -n dev.samurai.thermo/.FakeReading --es meat 44.0 --es ambient 118.4
