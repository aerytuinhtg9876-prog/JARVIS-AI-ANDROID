# Hisaab — Android starter project

Package: `com.hisaab.app`
Stack: Kotlin, Jetpack Compose, Room.

This is a starter APK build, not the complete requested voice-ledger app.
Implemented in this starter: dark Compose shell, Room ledger entities/DAO,
manual credit entry, people balances and navigation shell.

Not implemented or device-tested: Gemini Live PCM WebSocket/audio and tool
calling, encrypted API-key settings, automated WhatsApp send queue, reminder
scheduler/reboot handling, CSV/JSON export, complete payment/deletion flows.

The WhatsApp AccessibilityService is a no-op scaffold. Enabling it will not
send messages. Do not treat this build as production-ready.

Build: `gradle assembleDebug` with JDK 17, Android SDK 35 and Gradle 8.9.
