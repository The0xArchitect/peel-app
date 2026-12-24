# Peel app

Android app that adds sticker packs made by the [Peel bot](https://github.com/The0xArchitect/peel-bot) to WhatsApp.

## Install on your phone

1. On the phone, turn on USB debugging (Settings > Developer options) and plug it in.
2. Build and install, using your bot's username without the @:

```sh
flutter build apk --release --target-platform android-arm64 --dart-define=BOT_USERNAME=your_bot
adb install -r build/app/outputs/flutter-apk/app-release.apk
```

Without `BOT_USERNAME` everything works, but the *Open bot* button is hidden.

Release builds are signed with this machine's debug key. That's fine for your own phone, not for a store.

## Use

Tap a `.wastickers` file in Telegram and open it with Peel, or use *Import a file*. Then tap *Add to WhatsApp*.

WhatsApp reads the pack from Peel, so keep Peel installed.

## How it's built

WhatsApp reads packs while Flutter isn't running, so the Android side owns them and Flutter only draws the screens.

| | |
|---|---|
| `android/.../PackStore.kt` | Imports, checks and stores packs. Files are treated as untrusted. |
| `android/.../StickerContentProvider.kt` | What WhatsApp reads. The paths and column names are [WhatsApp's](https://github.com/WhatsApp/stickers/tree/main/Android). |
| `android/.../WhatsApp.kt` | The "add pack" request and the "already added" check, for WhatsApp and WhatsApp Business |
| `android/.../MainActivity.kt` | Incoming files and the bridge to Flutter |
| `lib/` | Screens |

## Test

```sh
flutter analyze
flutter test
cd android && ./gradlew :app:connectedDebugAndroidTest   # needs a phone or emulator
```

The device tests use packs made by the bot's own code. To remake them, run this in `peel-bot`:

```sh
uv run python tests/make_samples.py ../peel-app/android/app/src/androidTest/assets
```
