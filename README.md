# Phone

Phone makes and takes the calls of an Android phone. It is a fork of
[Fossify Phone](https://github.com/FossifyOrg/Phone), made to look and work as one with
[Escale](https://github.com/CommanderSouza/escale), a launcher,
[Contacts](https://github.com/CommanderSouza/contacts-android) and
[Messages](https://github.com/CommanderSouza/messages-android). It does not use the network.

<img src="docs/screenshot.png" alt="Phone: the main screen, and the settings in the dark theme" width="480">

## Features

- **Calls**: answer with a slide or a tap, mute, speaker, hold, a second call, conferences and two SIM cards.
- **Call history**, contacts and favorites, a dialpad that finds people by letters, and speed dial.
- **Missed calls** in a notification of its own, with "Call back" and "Message".
- **Blocked numbers**, by number or pattern, unknown and hidden callers too.
- **Call recording**, both sides, with a button during the call or on its own by rules, with the help of
  [Shizuku](https://shizuku.rikka.app/): [how it works](docs/call-recording.md).
- **Private contacts** from Contacts, by name, if you allow it there.
- **Colours and corners** from Escale when it is the launcher, else the phone's dynamic colours. The call
  notification has them too.
- **In Escale**: a widget with your favorites and the latest calls.

What differs from Fossify Phone: the look above, the missed-call notification, Material Symbols icons, a new icon and
name, and no colour settings, donation pages or rating prompts. Another app can only start a call here if it has
Android's permission to call. The rest follows its releases.

## Set up

Open it once and make it the default phone app when it asks. Install Contacts too for private contacts.

## Build

```sh
git clone --recurse-submodules https://github.com/CommanderSouza/phone-android.git
cd phone-android
mise exec -- gradle assembleDebug
```

`commons/` is [escale-commons](https://github.com/CommanderSouza/escale-commons), a fork of Fossify's shared
library, built together with the app. `fish tools/release.fish` publishes the version in `gradle.properties`,
signed with the key in `~/.secrets/`.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE). The files taken from ShizuCallRecorder have
[additional terms](licenses/ShizuCallRecorder.txt), as section 7 allows.

## Credits

- [Fossify Phone and Commons](https://github.com/FossifyOrg) (GPL-3.0) by Naveen Singh and everyone who
  helps: nearly all of this app.
- [Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) (GPL-3.0) by Tibor Kaputa: where
  Fossify's began.
- [ShizuCallRecorder](https://github.com/kitsumed/ShizuCallRecorder) (GPL-3.0 with additional terms) by kitsumed:
  call recording is a modified copy of its recording engine and rules.
- [scrcpy](https://github.com/Genymobile/scrcpy) (Apache-2.0) by Genymobile: how a shell process records sound,
  through ShizuCallRecorder.
- [Shizuku](https://github.com/RikkaApps/Shizuku-API) (MIT) by RikkaW: the way to such a process.
- [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0): the icons.
- The libraries both use are listed in the app, under About, Third-party licences.
