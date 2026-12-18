# JARVIS — AI Command Center

A mobile-first JARVIS interface starter for the JARVIS-AI-ANDROID project.

## What's included
- Dark navy, neon-cyan command-center design with a gold core ring.
- Responsive layout designed for phone screens.
- Quick-launch shortcuts for YouTube, Google Search, Maps and Calculator.
- Chat-style command panel with simple local demo commands.
- Browser speech recognition when supported (Hindi India locale).
- Live clock and online/offline status.

## Run
Open `index.html` in a modern browser. For voice recognition, use a browser that supports the Web Speech API (Chrome is recommended) and allow microphone access.

## Important
This is the first UI foundation, not a finished native Android APK. Chat replies and voice commands are currently local demo logic; they do not yet connect to a real AI model or control phone settings/apps in the background. Native Android packaging, secure AI API integration, permissions, and device actions are planned follow-up work.

## Next milestones
1. Connect a secure AI backend (never place private API keys in client-side HTML).
2. Add native Android voice and app-launch capabilities.
3. Add settings, conversation history, and permission-aware device integrations.
4. Build and test a signed Android APK.
