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
- **Size-driven segmentation** — conversations over 1 MB are split (5 segments by default, 2–100 configurable, exact number can be typed in); anything smaller is read in one pass, no splitting. Length limits can be set to unlimited.
- **Stop means stop** — hitting stop aborts the current request immediately and discards segmented progress; the next run starts over. Losing the network is different: finished segments are kept and you can resume once you're back online.
- **Reasoning effort and web search** — optional `reasoning_effort` (low / medium / high) and `web_search_options`. Providers that don't accept them are detected, the field is dropped, and the request retried once.
- **Bring your own search** — if your provider has no built-in search (DeepSeek, for one), point the app at a Tavily or generic Bearer search API with your own URL and key. Results are injected as context; a failed search never aborts the summary.
- **One TXT per conversation** — select five conversations, get five files named after them (long-press a row to rename).
- **Continuity block** — appends a `【接着聊】` section covering characters, current scene, speaking style, and pending threads, so the persona survives the move.
- **Speaking-style extraction** — pulls catchphrases, forms of address, and verbal tics into a separate section.
- **Only the offender leaves the table** — if a segment is refused or filtered, the app first asks the model to keep what it can neutrally and skip only the unreadable lines. If that still fails, the segment is split by turn and retried turn by turn; a failing turn is split again by sentence. What finally gets dropped is the one or two lines that truly cannot pass — everything else in the same segment is still summarized in full, and the skipped turns are marked in the TXT.
- **Roleplay kept intact** — character settings, forms of address, relationships, scenes and plot progression stay as they are, instead of being flattened into "the two did some roleplay". Real-world talk in the same part is written up separately.
- **Attachments exported as files** — any attachment whose body is actually inside the ZIP is copied out as `attachment-title-turnN-filename`; ones that exist only as a name (most export packs) are listed by turn at the end of the TXT.
- **Thinking blocks optional** — `THINK` / `<think>` reasoning is skipped by default. You can include it, with an explicit instruction to use it only for understanding intent — it is usually self-correction and inner monologue, and tends to leak "considered but never done" into the summary.
- **Bring your own key** — DeepSeek, OpenAI, or any compatible endpoint. Multiple named profiles (e.g. "Xiaomi MiMo") with separate base URL / key / model.
- **Local-first** — files are parsed on-device. No account, no telemetry, no ads.

## v2.17 hotfix (same version number)

Fixes for the 2.17 build, shipped under the same version so it installs straight over it.

| Change | Detail |
| --- | --- |
| Startup crash fixed | v2.17 asked for the insets controller inside `onCreate`, before the `DecorView` exists; `Window.getInsetsController()` hit a null pointer, so the main screen, settings and setup wizard all died on open. It now grabs the `DecorView` first, and the whole system-bar block is wrapped in a guard |
| Checkmark fixed | The check path interpolated with the circle centre added twice, so the tip shot outside the circle and looked like a spike. Now it interpolates relative to the start point; all three points stay inside |
| Grey-on-grey with wallpaper | Card alpha was 0xE2, so the wallpaper tinted every surface into one flat grey-purple and buttons looked disabled. Cards are now near-solid (0xF6), and the scrim is darker |
| Button hierarchy | One filled primary action per screen (Start); AI analysis is tonal; Settings and Back are outlined instead of filled with a container colour |
| Clearer selection | Selected rows use 30% primary instead of 20%, with a primary-tinted border |
| Back gesture in setup | Android 16 no longer calls `onBackPressed`, so back inside the wizard quit the whole app; it now registers an `OnBackInvokedCallback` |
| Launch regression tests | Main, Settings and Setup are each launched under API 24 and API 34 (6 cases), so an "opens and closes" regression fails the build instead of your phone |

## What's new in v2.17

A UI pass to match Android 16's Material 3 Expressive, plus the remaining rough edges from 2.16.

| Change | Detail |
| --- | --- |
| New look | 28 dp cards, a gradient hero card, wavy progress indicators, circular check marks, springy press states, tighter display type |
| Real edge-to-edge | Handles Android 15/16 forced edge-to-edge; status bar, gesture bar and cutout no longer overlap content |
| Progress survives restarts | Finished segments are written to private storage, so a killed app can still resume instead of losing them |
| Leaving stops the run | Pressing back aborts the in-flight request instead of quietly spending your API budget off-screen |
| Follows redirects | 301/302/307/308 are followed up to three hops, and HTTPS is never downgraded to HTTP |
| Full attachment list | Up to 300 entries; the old 60-line cap hid the names entirely |
| No silent duplicate names | Existing files in the target folder get a `(2)` suffix instead of the system quietly renaming |

## What's new in v2.16

| Change | Detail |
| --- | --- |
| Stop actually stops | Aborts the request and drops segmented progress; the next run starts from scratch |
| Attachments as files | Attachment bodies inside the ZIP are copied out; only name-only ones fall back to a list |
| Stop interrupts retries | Backoff is checked in 150 ms slices, so stop no longer waits out the whole delay |
| Smarter retries | Honours `Retry-After`, adds jitter, and retries DNS failures only once |
| Readable error details | Response bodies are read as bytes, so multi-line provider messages stay multi-line |
| Fewer false moderation hits | A 403 mentioning only `safety` is no longer treated as a content block |

## What's new in v2.15

| Change | Detail |
| --- | --- |
| Sentence-level salvage | Refused segments are retried by turn, then by sentence groups; only the lines that truly fail are dropped |
| Up to 100 parts | Slider 2–100 plus a numeric field for an exact value |
| Unlimited length | Per-part and total length can be set to unlimited, or typed exactly — no more 10k / 100k ceilings |
| Roleplay preserved | Plot, setting and relationships are kept instead of abstracted away |
| Thinking optional | `THINK` / `<think>` off by default, can be included with usage constraints |
| Attachment list | Files and images sent to the AI, with turn number and type |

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
