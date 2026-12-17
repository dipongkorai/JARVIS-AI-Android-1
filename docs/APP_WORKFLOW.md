# JARVIS AI — App Workflow

This document describes the implemented app flow from launch through chat, voice, memory, and phone actions.

## End-to-end flow

```mermaid
flowchart TD
    A[Launch app] --> B{Onboarding complete?}
    B -- No --> C[Onboarding and permissions]
    C --> D[Home dashboard]
    B -- Yes --> D
    D --> E{Choose an entry point}
    E --> F[Chat screen]
    E --> G[Voice console]
    E --> H[Background wake-word service]
    E --> I[Notes, reminders, tools, settings]

    F --> J[Choose specialist mode]
    J --> J1[Research]
    J --> J2[Developer]
    J --> J3[Personal]
    J --> J4[Document]
    F --> K[Type or dictate request]
    G --> K
    H --> L[Wake phrase and speech recognition]
    L --> M[Background command dispatcher]
    M --> N{Allowlisted local command?}
    K --> O{Recognized device command?}
    O -- Yes --> P[Parse command or command chain]
    P --> Q{Sensitive action?}
    Q -- Yes --> R[Show exact action for confirmation]
    R --> S{User confirms?}
    S -- Yes --> T[Execute supported phone action]
    S -- No --> U[Cancel action]
    Q -- No --> T
    T --> V[Report result; speak when voice request]
    N -- Yes --> P
    N -- No --> W[Unsupported command response]
    O -- No --> X{Selected mode is Research?}
    X -- Yes --> Y[DuckDuckGo / Wikipedia lookup]
    Y --> Z[Add bounded search context to AI request]
    X -- No --> AA[Build AI request]
    Z --> AA
    J1 --> AA
    J2 --> AA
    J3 --> AA
    J4 --> AA
    AA --> AB[Add system instructions, recent chat and enabled memory]
    AB --> AC[Send to configured AI provider]
    AC --> AD[Stream answer to chat]
    AD --> AE[Save user and assistant messages in conversation history]
    AE --> AF[Optionally speak answer]
    I --> AG[Save notes, reminders, preferences or memory facts]
    AG --> AH[(Room database)]
    AE --> AH
```

## Offline-first command flow

This shorter flow describes the intended routing rule: handle recognized device commands locally first, and use cloud AI only for requests that are not supported local commands.

```mermaid
flowchart TD
    A{Input type} -->|Voice| B[Speech recognition]
    A -->|Text| C[Use text directly]
    B --> D[Local intent detection]
    C --> D
    D --> E{Known supported command?}
    E -->|Yes| F[Local command engine]
    F --> G[Permission and safety check]
    G --> H{Confirmation required?}
    H -->|Yes| I[Show action for user review]
    I -->|Confirm| J[Execute Android action]
    I -->|Cancel| K[Cancel action]
    H -->|No| J
    J --> L[Respond with available TTS]
    E -->|No| M{Internet available?}
    M -->|Yes| N[Configured cloud AI provider]
    M -->|No| O[Explain that AI request needs internet]
    N --> P[Show or speak response]
    O --> P
```

**Implementation status:** local intent parsing and allowlisted command execution are implemented. The app's voice input uses Android speech recognition; whether recognition works offline depends on the device's installed speech service and language pack. Android TTS is preferred when a suitable installed voice is available, with configured online voice options as fallbacks. Unknown text/voice requests are sent to the selected AI provider, where network/API errors are surfaced; a dedicated preflight internet check and tailored offline-AI message are not currently part of this routing path.

## What happens in each path

### 1. Launch and setup

The app opens to onboarding until it has been completed, then opens the dashboard. Permissions are requested for the feature that needs them. The dashboard provides navigation to chat, voice, automation, tools, notes, memory, and settings. The floating orb and background microphone service run only when enabled and their required Android permissions are available.

### 2. Chat and specialist modes

The user selects **Research**, **Developer**, **Personal**, or **Document** and sends text or dictates it. The selected mode adds task-specific instructions to the normal JARVIS prompt; it uses the configured AI provider and model.

- **Research:** looks up the request using the app's current DuckDuckGo / Wikipedia client. A bounded result is included as untrusted context for the AI answer. If lookup fails, the model is told that live results were unavailable.
- **Developer:** asks the model for practical coding help and prevents it from claiming code was run when it was not.
- **Personal:** answers with enabled user memory and personalization settings where relevant.
- **Document:** analyzes text supplied in the conversation. It does not imply that it has opened an arbitrary file that was not supplied.

The request includes the configured language and custom system instructions, recent conversation messages, and enabled memory facts. Provider keys are read from the encrypted local secret store. The app sends the request directly to the selected provider over its configured network client and streams the response when supported. User and assistant messages are saved in the local conversation database.

### 3. Voice and background listening

The in-app voice console captures speech and sends the recognized text through the same chat command router. The background wake-word service listens only after the user enables it and grants microphone permission. After the wake phrase, it opens a short follow-up window for the user's next instruction, recognizes the speech, and passes it to the background command dispatcher. A foreground notification reports the service state. The service pauses its own listening while the in-app recognizer is using the microphone, avoiding two recognizers capturing at once.

The background dispatcher handles supported local commands, notes, and command chains. It does not send arbitrary speech to the AI provider from the background. For an unsupported background command it gives a voice response. A sensitive request opens JARVIS and presents a review notification/dialog.

### 4. Command routing and phone actions

Before an AI request, the app checks recognized commands against its client-side allowlist. Supported local actions include available device controls and app launches. A command chain is parsed and validated as a whole; a sensitive action cannot appear before the last step. Non-sensitive steps can run in order, with progress reporting in the background.

Calls, SMS, and WhatsApp message/video-call actions require the app to show the target and content and receive explicit user confirmation. Confirm executes the requested supported action; dismiss cancels it. The AI model itself does not execute commands or bypass this confirmation path.

### 5. Memory and productivity data

Conversation messages, notes, reminders, and user-approved memory facts are stored locally in Room. Enabled memory facts can be included in a later AI prompt when memory is turned on. The user manages facts in Memory settings; ordinary chat is not automatically converted into a permanent memory fact. Notes and reminders are stored through their dedicated actions/screens.

### 6. Answer and speech output

The answer streams into chat and is saved to conversation history. When the request came through voice and speech output is enabled, the configured voice engine reads the answer. Local device command outcomes are spoken by the voice path. The dashboard and service diagnostics expose listening, service, and permission states.

## Workflow boundaries

- Cloud AI requests go to the user's configured provider; live research queries go to the app's web lookup services.
- Android permissions and OS restrictions determine which background and device operations are available.
- The specialist modes are prompt modes using one selected model/provider, not separate autonomous AI workers.
- The app responds with warmth, but its instructions do not claim human feelings or consciousness.
