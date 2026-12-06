# Disclaimer
The Innioasis Y1 runs an outdated version of Android. Going online with it has inherent risks. The connections this plugin makes *should* be save, as they use up-to-date certificates and only make secure connections to official Last.fm API servers. With such old software you never know though. Please make your own judgement calls if you are fine with this risk.

# Scrobbling: Last.fm, ListenBrainz, Maloja,...
### Last.fm
1. Login to Last.fm
2. Create an application [here](https://www.last.fm/api/account/create) (you only need to enter an application name, e.g. `rockbox`)
3. Save the API key and the Shared secret that is displayed after creating the application
4. Download the wifi config [here](https://github.com/rockbox-y1/y1-base-image/blob/main/tools/wifi.cfg)
5. Follow the instructions in `wifi.cfg` and fill all the values necessary
6. Also make sure to fill your wifi credentials
7. Keep this file safe, don't share it online
8. Copy `wifi.cfg` to the root of the SD card

### ListenBrainz
1. Login to ListenBrainz
2. Copy the user token from your settings page
3. Download the wifi config [here](https://github.com/rockbox-y1/y1-base-image/blob/main/tools/wifi.cfg)
4. Follow the instructions in `wifi.cfg` and fill all the values necessary
5. Also make sure to fill your wifi credentials
6. Keep this file safe, don't share it online
7. Copy `wifi.cfg` to the root of the SD card

**Hint:** This works for ListenBrainz compatible servers too, just change the apiUrl.

### Scrobble Songs

1. Make sure your time, date and timezone is set up correctly
2. Listen to some music in Rockbox
3. Go to Plugins > Rockbox Scrobbler > Upload scrobbles

