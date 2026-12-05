# HondaPlay

One app that does on the head unit what the rest of this repo does from a laptop: check that the unit
can do wired CarPlay, turn it on, show the phone's screen, and turn it all off again. Meant for people
who will not open a terminal.

> **Status: built and self-tested on a desktop, not yet run on a head unit.** Treat it as a draft until
> the checklist at the bottom has been done on the car.

## What the user does

1. Copy `HondaPlay.apk` to the unit (USB stick or download) and install it.
2. Open **HondaPlay** and tap **Check my unit**. This only reads.
3. If the unit is supported, tap **Turn on**, then **Restart unit**.
4. After the restart, plug the iPhone in by cable.

To undo: **Turn off**, then **Uninstall**. Turn off puts both settings back to the values the app found.

## How it works without a laptop

Many aftermarket head units leave their debug port open on TCP 5555 with no key check. The app connects
to that port on `127.0.0.1` with a small built-in ADB client (`LocalAdb.java`) and runs the same few
shell commands a laptop would:

| When | Commands |
|---|---|
| Check | `id`, `i2cdetect -y -r 6 0x10 0x11`, `logcat -d` filtered for the chip's boot line, `settings get global/system carplay_on` |
| Turn on | `settings put global carplay_on 1`, `settings put system carplay_on 1`, `cmd notification allow_listener <this app>` |
| Turn off | restores both settings, `cmd notification disallow_listener <this app>` |
| Restart, on units without the BWIC car service | `reboot` |

If the port asks for authorisation, the app stops and says so. It does not try to get past it. The
`INTERNET` permission exists only for that loopback connection; the app talks to nothing else.

## What "supported" means

All of these must hold, or the app reports "not supported" and changes nothing:

- the firmware has the `com.autochips.carplay` service and `ro.atc.carplay.support=1`
- the vendor projection manager class is present
- the debug port is reachable
- the Apple authentication chip does not answer at the *wrong* address. If it answers at the address
  the firmware is not set to, fixing that needs root, so the app refuses

The chip sleeps and ignores most probes, so the app asks five times and also checks whether the unit
found it at boot. If neither shows it, that is reported as a warning, not a refusal: plugging the phone
in is what settles it.

## What runs afterwards

- `ScreenActivity` draws the phone's picture and sends touches back, through the unit's own manager.
  It opens by itself when a phone connects.
- A watchdog notices a phone that is plugged in but was never handed the USB port. By default it shows
  a message. With **Restart by itself** ticked it restarts the unit once, at most every ten minutes.
- On BWIC units, optional steering-wheel voice button: press for the phone screen, three presses to
  fix, four to restart, hold for Home. For the fuller set, including cameras, use `apps/voicekey`.
- A notification listener that reads no notifications. It is there because some units force-stop
  third-party apps at shutdown, and this is what the system starts again at boot.

Restarts use the BWIC car service's full-unit restart where it exists. That is `ICarSetting.reboot(0)`,
transaction 22. Transaction 21 on the same interface is factory reset, so the number is fixed in
`CarService.java` and must not be edited casually.

It does **not** install alongside `app.carplayscreen` cleanly: both would open a screen on connect. Use
one or the other.

## Build and test

```bash
apps/enabler/build.sh /tmp/enabler      # needs Android build-tools 34, platform 34, a JDK
apps/enabler/test/run.sh                # desktop self-test, no unit needed
```

The self-test runs the ADB client against a fake debug port (normal session, two commands on one
connection, empty output, authorisation demanded, closed port) and the chip verdicts, including that
an empty probe never marks a unit as unsupported.

## Not yet verified on a unit

- [ ] Loopback connection to the unit's own debug port from an app
- [ ] Check screen on the BWIC Yato1 B100: all green
- [ ] Turn on from a clean state (`carplay_on` unset), restart, plug in: phone screen opens
- [ ] The app starts by itself after a cold start
- [ ] Watchdog message, and the automatic restart with the box ticked
- [ ] Turn off restores the original values; uninstall leaves nothing behind
- [ ] Play Protect does not block the install (target SDK 28)
- [ ] A unit that should be refused is refused
