# ElevenLabs Voice Setup Guide

JARVIS AI integrates the ElevenLabs REST Text-to-Speech API (`POST /v1/text-to-speech/{voice_id}`) with automatic fallback to native Android `TextToSpeech`.

## Setup
1. Generate an ElevenLabs API key from your ElevenLabs dashboard.
2. Open **API Key Management** -> scroll to **ElevenLabs Neural TTS** -> save your key.
3. Open **ElevenLabs Voice Settings** and toggle **Enable ElevenLabs Synthesis** ON. This toggle is part of routing: turning it OFF switches back to Android/online TTS even if a key is saved.
4. In **Language & Voice Settings**, select **ElevenLabs premium** as the voice engine. Simply saving a key does not enable premium synthesis.
5. Open **Voice Profile Manager** to select a preset (Rachel, Daniel, Adam, Bella), add any custom Voice ID, or tap **Sync Account Voices** in ElevenLabs Settings.

## Language Compatibility Note
- Uses `eleven_multilingual_v2`, which supports English, Hindi, and multiple global languages.
- For Bengali (`bn-BD`) or offline playback, if ElevenLabs is disabled, unselected, unkeyed, or offline, JARVIS automatically falls back to a measured on-device Android `TextToSpeech` voice, then configured online TTS, then English TTS, and reports `NONE` honestly if none is usable.
- Service Diagnostics shows the selected engine, current measured delivery mode, and whether a Bengali voice is actually installed.
