# Pipecat Playground for Android

The Android version of the [Pipecat prebuilt](https://github.com/pipecat-ai/pipecat-prebuilt): an app that talks to any Pipecat bot, without building a client. It calls the bot's `/start` endpoint with the same request as the web prebuilt at `/client`, so a bot that works there works here.

- **Connect:** type the bot's URL or scan a QR code, pick SmallWebRTC or Daily, and connect. Recent bots are kept for one-tap reconnects.
- **Session:** the bot fills the screen, with its video when it sends some and the conversation otherwise. The controls float over it: Mic, Camera, Audio (output), Panels and Leave. Tap the screen to hide or show them.
- **Panels:** the web console's panes in a sheet: Conversation (karaoke, captions or instant text), Metrics (latencies and usage), Events (every RTVI event, filterable) and Info.
- **Background:** the session keeps running, microphone included, when the app leaves the screen.

## Running a bot

Run a bot with Pipecat's development runner, as for the web prebuilt:

```bash
python bot.py
```

The phone reaches the bot at the computer's address on the local network, such as `192.168.1.20:7860`, so start the runner with `--host 0.0.0.0` to have it listen there:

```bash
python bot.py --host 0.0.0.0
```

The runner then prints a QR code of the bot's link. Scan it with the app, or with the phone's camera, which opens the app. From the Android emulator, the computer is `10.0.2.2:7860`.

A link or QR code holding `pipecat://connect?url=<bot URL>&transport=<smallwebrtc|daily>` opens the app and connects; without `transport`, the app uses the one picked on the Connect screen. A QR code holding a plain URL connects the same way.

The scanner is a Google Play services module. A Play install downloads it along with the app; otherwise the first scan downloads it.

## Building

Requires Java 17 and the Android SDK.

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

The app uses `ai.pipecat:client` and the transports from Maven. To build it against a local checkout of [pipecat-client-android](https://github.com/pipecat-ai/pipecat-client-android) instead, for SDK changes not yet released, set its path in `gradle.properties`:

```properties
pipecatClientPath=../pipecat-client-android
```

The transports are then built against that checkout too. A composite build allows one Android Gradle plugin version, so the app uses the same AGP version as the SDK.

To also use a local checkout of [pipecat-client-android-transports](https://github.com/pipecat-ai/pipecat-client-android-transports), for the Daily and SmallWebRTC transports, set its path as well:

```properties
pipecatTransportsPath=../pipecat-client-android-transports
```
