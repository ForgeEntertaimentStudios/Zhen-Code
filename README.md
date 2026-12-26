# Zhen Code

Zhen Code is an Android-first AI assistant and coding agent. The repository is
being built incrementally; the current Android foundation provides a native
Jetpack Compose chat with streaming responses from one configurable
OpenAI-compatible endpoint.

## Current implementation

- Native dark Compose screen with the Zhen symbol mark.
- Configurable HTTPS endpoint and model; no separate local server is required
  for cloud APIs.
- API credentials encrypted with Android Keystore and sent only to the
  configured provider.
- OpenAI-compatible server-sent events, including partial text and optional
  reasoning fields.
- Separate connection, first-response, stream-inactivity, and
  overall-generation timeouts. A value of `0` leaves first-response,
  stream-inactivity, or total duration unlimited.
- Cancellation and readable diagnostics for DNS, connection, authentication,
  rate-limit, quota, model, service, timeout, and malformed-stream failures.
- Transient HTTP 429/500/502/503/504 failures retry once or twice with jitter;
  Retry-After is respected when the provider supplies it.
- Conversations persist locally and can be reopened or deleted.
- Text, Markdown, JSON, XML, and source files can be attached through Android
  Storage Access Framework. Images and PDFs are detected, but this slice does
  not claim unsupported model vision or PDF extraction.
- Projects can be imported through an Android document tree and receive
  persistent read/write access. Zhen can browse directories, open text files
  in a native editor, save changes, and delete entries with confirmation.
- Workspace operations are protected by a policy that rejects paths outside
  the authorized SAF tree, directory traversal, destructive writes without
  approval, and command execution until a real device shell is implemented.
- A GitHub Actions job for Android unit tests and a debug APK build.

This is a first working slice, not the complete product described in the
roadmap. Autonomous coding tools, terminal/Git operations,
provider-specific adapters, fallback chains, and desktop targets are not
implemented yet. The settings UI explicitly identifies the
initial limitations rather than implying those features exist. Automatic
retries/reconnection, provider failover, real-device performance measurements,
and multi-provider protocol adapters also remain future work.

## Build

Requirements: JDK 17, Android SDK platform 35, and Gradle 8.9.

```sh
gradle testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Configure a provider
and model in the app; use a compatible HTTPS endpoint and an API key if that
provider requires one. Credentials are not supplied by this repository.

## Technical direction

The initial app is Kotlin and Jetpack Compose, with provider transport isolated
from UI state. OpenCode and AndroidHarness were audited as technical
references; their source trees are not bundled in this repository. See
[`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).
