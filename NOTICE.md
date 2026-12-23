# Notices & Open-Source Attribution

SkyDive Phone is an independent, clean-room Android application inspired by:

- **OpenAI Skydive Official Documentation** (`https://openai.com/index/meet-skydive/`, `https://learn.chatgpt.com/docs/features/skydive`, `https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows`) — UX design principles (floating capsule pill, voice waveform + mid-session text steering, screen annotations & customizable notes, Action speed, double-stop emergency kill, password protection, confirmation pauses).
- **Google Gemini Live API Official Documentation** (`https://aistudio.google.com/docs/live-api/get-started-websocket`) — official `BidiGenerateContent` WebSocket protocol (16 kHz PCM input, 24 kHz PCM output, JPEG screen frames, function calling).
- **LarryWg/freedive** (MIT License) — Android Skydive companion UX patterns (pearl cursor, stroke-by-stroke screen overlay, guide/act modes).
- **joungminsung/OpenPhoneUse** (MIT License) — Android AccessibilityService patterns (normalized coordinates, `InkLayer` overlay separation, Quick Settings tile, password field refusal, safety confirmation design).
- **walidboulanouar/freefall** (MIT License) — Safety-gate and change-gated streaming frame loop design.

SkyDive Phone uses **only official documented APIs** and does **not** use unofficial or undocumented ChatGPT desktop endpoints.
