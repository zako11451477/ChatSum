> [!IMPORTANT]
> **This repository's code is AI-generated.**
> Every line — parser, UI, i18n tables, docs, release packages — was written by AI in conversation. No hand-written code.
> Requirements, taste, acceptance testing, and on-device verification are done by a human.

<div align="center">

# JieHua · 接话

**When your AI chat hits the context limit, the platform locks it and makes you start over.**

JieHua turns the exported chat log into one compact summary you can paste into a new conversation — so the conversation keeps going instead of dying.

Not an archive tool. A defibrillator for conversations that got locked.

[Download APK](https://github.com/zako11451477/JieHua/releases/latest) · [中文说明](README.md) · [Issues](https://github.com/zako11451477/JieHua/issues)

</div>

## The problem

You are 40 hours into a roleplay, a novel, a debugging session, or a research thread. Then:

- ChatGPT: `You've reached the maximum length for this conversation.`
- DeepSeek: `对话已达上限` — and the input box stops accepting anything
- Grok: `The conversation is too long.`

The chat is now read-only. You cannot even ask the model to summarize itself. Your only option is a new chat, starting from nothing.

Every existing workaround assumes you are on a desktop browser — Chrome extensions that capture the DOM. But when you get locked out, you are usually holding a phone.

## What it does

```
exported chat (ZIP / TXT / JSON)
        │
        ▼
   [ JieHua on your phone ]
        │  parses locally, splits into segments,
        │  summarizes each, then merges
        ▼
one TXT you paste into the first message of a new chat
```

## Features

- **Reads real exports** — platform ZIPs, plain TXT/Markdown, JSON. Files that are not chat logs get rejected with a clear message.
- **Size-driven segmentation** — conversations over 1 MB are split (5 segments by default, 2–50 configurable); anything smaller is read in one pass, no splitting.
- **Stoppable and resumable** — hit stop mid-run; the current request finishes, finished segments are kept, and restarting picks up from there.
- **Reasoning effort and web search** — optional `reasoning_effort` (low / medium / high) and `web_search_options`. Providers that don't accept them are detected, the field is dropped, and the request retried once.
- **Bring your own search** — if your provider has no built-in search (DeepSeek, for one), point the app at a Tavily or generic Bearer search API with your own URL and key. Results are injected as context; a failed search never aborts the summary.
- **One TXT per conversation** — select five conversations, get five files named after them (long-press a row to rename).
- **Continuity block** — appends a `【接着聊】` section covering characters, current scene, speaking style, and pending threads, so the persona survives the move.
- **Speaking-style extraction** — pulls catchphrases, forms of address, and verbal tics into a separate section.
- **Bring your own key** — DeepSeek, OpenAI, or any compatible endpoint. Multiple named profiles (e.g. "Xiaomi MiMo") with separate base URL / key / model.
- **Local-first** — files are parsed on-device. No account, no telemetry, no ads.

## Quick start

1. **Export** — platform app → Settings → Data management → Export conversations. You get a ZIP.
2. **Install** — grab the APK from [Releases](https://github.com/zako11451477/JieHua/releases/latest). Android 7.0+.
3. **Configure** — paste an API base URL, key, and model name in Settings.
4. **Upload** — pick the ZIP/TXT/JSON. The app lists every conversation it found; tick the ones you want.
5. **Summarize** — pick segment count and length. Export the TXT.
6. **Continue** — paste it as the first message of a new chat.

## FAQ

**DeepSeek says the conversation hit its limit and won't accept messages. Can I keep chatting?**

Not in the old thread — it's read-only. JieHua compresses it into a summary you paste into a *new* chat, so the content survives even though the thread doesn't.

**A conversation I haven't opened in 7 days got locked. Is it recoverable?**

Only if you exported it beforehand. JieHua reads files you already have; it does not scrape the platform. Export early.

**Will the persona survive the move to another model?**

Partly. The continuity and speaking-style switches exist exactly for this. But be realistic: JieHua moves text, not behavior. Different models have different personalities, refusal thresholds, and context handling. The same character *will* feel different in a different body.

**Do I need an API key?**

Yes. JieHua ships no model. It turns files into prompts; the model does the summarizing.

**Does it upload my chats anywhere?**

Files are parsed on-device. Text leaves your phone only when a request is sent to the model endpoint **you** configured. No account, no analytics.

**How is this different from a chat-export tool?**

Export tools are for **archiving** — keep everything, read it later. JieHua is for **continuing** — compress it small enough to fit in a new window.

## Privacy

- No account, no sign-in.
- No analytics, ad SDK, or crash reporting.
- Network access is used only to call the API endpoint you enter.
- Imported wallpapers live in the app's private storage (`/data/data/com.jiehua.app/files/wall/`).

## Build from source

Requirements: JDK 17, Android SDK (platform 36, build-tools 36.0.0).

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Pure Java, native Views, no AndroidX, no Kotlin, no third-party runtime dependencies.

## Disclaimer

JieHua is not affiliated with DeepSeek, OpenAI, or any AI platform. It only processes files you export yourself. Respect each platform's terms of service.

## License

MIT
