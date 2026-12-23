# Call recording

Phone can record both sides of a call. This is a modified copy of the recording engine of
[ShizuCallRecorder](https://github.com/kitsumed/ShizuCallRecorder) by kitsumed; its terms are in
[licenses/ShizuCallRecorder.txt](../licenses/ShizuCallRecorder.txt).

## Before you record

Check the law where you and the other person are. In many places you must tell them, or ask. Phone plays no tone and
tells nobody.

Recordings are plain, unencrypted audio files. Any app that may read their folder can open them, and a synced folder
sends them along.

## What it needs

Android lets no ordinary app hear a call, not even the phone app. The shell of Android's developer tools may, and
[Shizuku](https://shizuku.rikka.app/) lends that right to apps you choose:

1. Install Shizuku and start it, as it explains (wireless debugging, a computer or root). Without root, it has to be
   started again after each restart of the phone.
2. In Phone, open Settings, Call recording, and tap the Shizuku row to allow Phone.

Without Shizuku everything else in Phone works as before. The record button then says what is missing and offers the way
there. When the rules wanted a recording, a notification says so.

## Use

- **During a call**: tap the record button, on the call screen or in the call's notification. Tap again to stop.
- **On its own**: off at first. In Settings, Call recording, choose incoming or outgoing calls, and for each: everyone,
  only numbers not in the contacts, only chosen contacts, or everyone but them. Hidden numbers are left out unless you say
  otherwise. A recording you stop does not start again in the same call.
- **Hold**: while the recorded call is on hold, the recording pauses. A second call is not recorded into the first
  one's file. When the calls are merged, the conference is recorded.
- **Recordings**: in the ⋮ menu. Play, share or delete them there.

Only calls that go through Phone are recorded: normal calls, over the mobile network or Wi-Fi. WhatsApp, Signal and
similar apps have call screens of their own and are not.

## Files

They go to `Recordings/Calls`, or to a folder you choose. The list shows every audio file in that folder, also those
of another recorder: a file that ShizuCallRecorder named shows its date, number and direction, any other its name. Phone
changes none of them, and deletes only what you tell it to. After Phone is installed anew, Android does not show it the
files in `Recordings/Calls` any more: they are still there, and choosing that folder in the settings brings them back.

- **Opus** (`.ogg`) is small, and a file that was cut off can still be played.
- **AAC** (`.m4a`) plays on more devices, but a file that was cut off cannot be played.

The name follows a pattern of these parts: `{date}`, `{date:year}`, `{date:month}`, `{date:day}`, `{date:hours}`,
`{date:minutes}`, `{date:seconds}`, `{caller_name}`, `{phone_number}` and `{direction}` (`in` or `out`).

## If a recording is silent

Phones differ in what they let the shell hear. A recording that has no sound for its first 25 seconds is stopped and
deleted, and Phone tells you. Try another sound source in the settings: "Microphone and the other side" first, then
"Microphone only" with the speaker on.

## How it works

Shizuku starts `RecorderService` as a process of its own, as the shell user. Phone creates the file and hands it over
together with the plan: which sources to capture, the format and the bit rate. That process reads the sound, mixes it,
encodes it and writes the file. Phone only says start, pause, go on and stop, following the states of the call. If Phone
dies, the process notices and finishes the file. It ends with the call.

No permission is asked for beyond Shizuku's own, and there is no extra service: Android keeps the phone app running
during a call, and the recording runs in Shizuku's process.

`RecorderStates.kt` holds the rules of start, hold and stop, `CallRecorder.kt` applies them to the calls, and the ported
engine is in `shell/`. Shizuku restarts the process when the app's version changes; when testing a change in `shell/`
without raising it, end the call first, so that the old process is gone.
