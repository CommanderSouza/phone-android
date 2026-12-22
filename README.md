# Phone

Phone makes and takes the calls of an Android phone. It is a fork of
[Fossify Phone](https://github.com/FossifyOrg/Phone), made to look and work as one with
[Escale](https://git.disroot.org/souzaricardo/escale), a launcher,
[Contacts](https://git.disroot.org/souzaricardo/contacts-android) and
[Messages](https://git.disroot.org/souzaricardo/messages-android). It does not use the network.

<img src="docs/screenshot.png" alt="Phone: the call history, a call and the dialpad" width="620">

## Features

- **Calls**: answer with a slide or a tap, mute, speaker, hold, a second call, conferences and two SIM cards.
- **Call history**, contacts and favorites, a dialpad that finds people by letters, and speed dial.
- **Missed calls** in a notification of its own, with "Call back" and "Message".
- **Blocked numbers**, by number or pattern, unknown and hidden callers too.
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
git clone --recurse-submodules https://git.disroot.org/souzaricardo/phone-android.git
cd phone-android
mise exec -- gradle assembleDebug
```

`commons/` is [escale-commons](https://git.disroot.org/souzaricardo/escale-commons), a fork of Fossify's shared
library, built together with the app. `fish tools/release.fish` publishes the version in `gradle.properties`,
signed with the key in `~/.secrets/`.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).

## Credits

- [Fossify Phone and Commons](https://github.com/FossifyOrg) (GPL-3.0) by Naveen Singh and everyone who
  helps: nearly all of this app.
- [Simple Dialer](https://github.com/SimpleMobileTools/Simple-Dialer) (GPL-3.0) by Tibor Kaputa: where
  Fossify's began.
- [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0): the icons.
- The libraries both use are listed in the app, under About, Third-party licences.
