# Y1 Base Image

This image contains:
- [Better-Y](https://github.com/Leska1337/better-Y) - A modification of the Stock Launcher (and further modified for this image)
- [Fixes for Airpods](https://github.com/Semy0nBu/y1-airpods-rtpfix/)
- Y1 Helm - A general purpose launcher that gives access to settings, app installation and button remapping for such apps
- A recent build of [Rockbox](https://github.com/rockbox-y1/rockbox)

## Y1 Helm

This is the launcher of this image.

### Features

- Device settings (Bluetooth, wifi, date/time,...)
- App launcher and installer
- Button remapper to make them work with other apps 
- Scrobble Plugin that uploads scrobbles directly from the Rockbox playback history
- Update function to modify the firmware via a script and files in an update.zip file (the update function simply looks for /sdcard/update.zip, extracts it and executes a contained `update.sh` script)

### Button Combinations

- Press and hold the Center button for a context menu (for example in the app launcher to kill/uninstall an app)
- Press and hold the Center button for a long time to shutdown the device
- Press and hold PREVIOUS and NEXT for ~10-15s to bring Y1 Helm back into focus if an app gets stuck

### Button Remapping 

Y1 Helm can read an optional key map file at `/sdcard/.appkeymap`. Copy the example file `y1-helm/docs/appkeymap.example` to that location. Y1 Helm reads the file again after every change. You do not need to restart the launcher.

The file has this format:

```
# Lines that start with # are comments.

[default]
media_next       = dpad_right
media_previous   = dpad_left
media_play_pause = dpad_center

[com.example.app]
media_play       = volume_down
media_pause      = volume_up
```

- Put one mapping on each line. Use `source_key = target_key`.
- Use lower case key names, for example `media_next`, `dpad_right`, `volume_up`. See `y1-helm/docs/KEYMAP.md` and `KeyNames.java` in the source code for all key names.
- The `[default]` section applies to every app that has no own section.
- Add a section with the package name of an app to set keys for that app only. A section replaces the `[default]` section. It does not extend it.
- Use `none` as the target to block a key. Use `same` as the target to send the original key to the app.
- Rockbox, the stock Y1 app, and the launcher itself are never remapped.


### Wi-Fi and Scrobbling 

For information how to set up Wi-Fi and Last.fm / ListenBrainz scrobbling, see [INTERNET.md](INTERNET.md)

## Installation

### MTKClient

1. Install MTKClient: https://github.com/bkerler/mtkclient
2. Download the latest firmware (rom.zip) here: https://github.com/rockbox-y1/y1-base-image/releases/latest 
3. Unpack the archive:
```
mkdir rom && cd rom
unzip ../rom.zip
```
4. Turn of the device, disconnect from the PC
5. Start the flashing process:
```
cd rom
python ../mtk.py w logo,uboot,bootimg,recovery,android,usrdata logo.bin,lk.bin,boot.img,recovery.img,system.img,userdata.img
```
6. Connect the device via USB
7. Unplug the device when the process has finished
8. Power on the device

### SPFlash Tool

1. Download the latest firmware (rom.zip) here: https://github.com/rockbox-y1/y1-base-image/releases/latest
2. Unpack the archive
3. Install SP Flash Tool v5.1904: https://spflashtool.com/download/
4. Start SP Flash Tool
5. Follow the [official firmware flashing instructions](https://support.innioasis.com/download/flashing_tutorial/Flashing_tutorial-Y1_EN%20v2.0.7-20241021.pdf) but use the MT6572_Android_scatter.txt from the rom.zip file

## Thanks and Credits

I want to thank Mitxela for allowing me to use the intro from his beautiful ["Ode to Rockbox" Video](https://www.youtube.com/watch?v=Qw-VvGsYpSU) as the boot animation of this ROM. You can support him on [Patreon](https://www.patreon.com/mitxela) or via [Paypal](https://paypal.me/mitxela).
