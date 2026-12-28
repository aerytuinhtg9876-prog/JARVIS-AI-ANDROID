# ALTAF AI HEADQUARTERS

A mobile-friendly CEO command center for Altaf's AI specialist team.

## Phase 2 features
- Responsive corporate dashboard with CEO profile and five specialist agents.
- Agent selection and automatic routing for common task types.
- Gemini API-powered command desk: submit Hindi or English instructions and receive an agent response.
- Local activity log, result panel and copy action.
- API key and model settings stored in this browser's local storage.

## Run it
Open `index.html` in a modern browser, or publish this folder as a static website (for example with GitHub Pages).

1. Open **AI Settings**.
2. Create or obtain a Gemini API key from Google AI Studio.
3. Paste the key, select a supported model and save.
4. Select an agent or leave automatic routing on.
5. Type a command in Hindi or English and press **RUN COMMAND**.

## Security and limits
- The API key is stored in local storage on the current browser/device and is sent directly from that browser to Google's Gemini API. Do not save it on a shared/public device. Clear it from AI Settings when no longer needed.
- Google controls API access, model availability, quotas and any billing. The dashboard does not promise free or unlimited API usage.
- This is an AI drafting/planning assistant, not yet an autonomous social-media operator. It does not log in to Instagram/YouTube, publish posts, send DMs, read inboxes, or modify channel settings. Those actions require separately configured official integrations, OAuth permissions and server-side safeguards.
- The activity log and request counter are browser-session UI state and are not a central multi-user database.
- Do not paste passwords, private customer data or other sensitive information into prompts.

## Project safety
Built on the `altaf-ai-headquarters` branch. Existing `main` branch and Jarvis call/server code were not changed for this project.
