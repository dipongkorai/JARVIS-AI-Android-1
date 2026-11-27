# AI Provider & API Setup Guide

JARVIS AI supports 7 independent AI providers, each stored in its own encrypted Android Keystore AES-256-GCM slot.

| Provider | Default Base URL | Default Model | Streaming (SSE) |
| :--- | :--- | :--- | :---: |
| **OpenAI** | `https://api.openai.com/v1` | `gpt-4o-mini` | Yes |
| **Groq** | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` | Yes |
| **OpenRouter** | `https://openrouter.ai/api/v1` | `openai/gpt-4o-mini` | Yes |
| **DeepSeek** | `https://api.deepseek.com/v1` | `deepseek-chat` | Yes |
| **Mistral** | `https://api.mistral.ai/v1` | `mistral-small-latest` | Yes |
| **Together AI** | `https://api.together.xyz/v1` | `meta-llama/Llama-3.3-70B-Instruct-Turbo` | Yes |
| **Cerebras** | `https://api.cerebras.ai/v1` | `llama-3.3-70b` | Yes |

## Configuration Steps
1. Open **API Key Management** from the Home Dashboard.
2. Enter your API key(s) for any provider(s) you wish to use and tap **Save**.
3. Open **AI Provider Settings** to choose your active provider, edit or fetch live models (`GET /models`), or configure a custom proxy endpoint.
4. For public production distribution, route API traffic through a dedicated backend proxy rather than shipping client-entered keys.

## Voice-Specific Endpoints
- **ElevenLabs:** Save the key under **API Key Management**, enable synthesis under **ElevenLabs Voice Settings**, and select the ElevenLabs engine under **Language & Voice Settings**.
- **Online TTS fallback:** Configure an optional endpoint in **Language & Voice Settings** using `{lang}` and `{text}` placeholders. The default is Google Translate TTS. Cloud TTS is used only when the device reports a validated network connection; Android system TTS remains the offline-capable primary route.
