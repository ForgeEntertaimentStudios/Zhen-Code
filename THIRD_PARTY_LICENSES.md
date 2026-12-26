# Third-party software and reference audit

## Reference projects

| Project | License | Audit result |
| --- | --- | --- |
| [AndroidHarness](https://github.com/Sanuu7/AndroidHarness) | MIT | Kotlin/Jetpack Compose Android app with an integrated coding agent, workspaces, tools, terminal integrations, and provider support. Its repository is a large existing product; no source files or assets were copied into this initial implementation. |
| [OpenCode](https://github.com/anomalyco/opencode) | MIT | TypeScript/Bun coding agent with session, provider, tool, and execution subsystems. Its runtime is not a native Android engine, and no source files or assets were copied. |

The projects' own copyright notices and licenses remain with their respective
repositories. Re-evaluate specific file-level notices before incorporating any
upstream implementation.

## Android application dependencies

These artifacts are fetched from their upstream Maven repositories at build
time. Their licenses apply to the artifacts; they are not relicensed by
Zhen Code.

| Component | Version | License |
| --- | --- | --- |
| AndroidX Core KTX | 1.15.0 | Apache License 2.0 |
| AndroidX Activity Compose | 1.10.0 | Apache License 2.0 |
| AndroidX Lifecycle ViewModel Compose | 2.8.7 | Apache License 2.0 |
| AndroidX Lifecycle ViewModel KTX | 2.8.7 | Apache License 2.0 |
| AndroidX DocumentFile | 1.0.1 | Apache License 2.0 |
| Jetpack Compose BOM / UI / Material 3 | 2025.01.00 | Apache License 2.0 |
| kotlinx.coroutines Android | 1.9.0 | Apache License 2.0 |
| kotlinx.serialization JSON | 1.7.3 | Apache License 2.0 |
| OkHttp | 4.12.0 | Apache License 2.0 |
| JUnit | 4.13.2 (tests only) | Eclipse Public License 1.0 |

Build tooling (not shipped in the APK):

| Tool | Version | License |
| --- | --- | --- |
| Android Gradle Plugin | 8.7.3 | Apache License 2.0 |
| Kotlin Android and Compose Gradle plugins | 2.0.21 | Apache License 2.0 |
| Gradle (CI) | 8.9 | Apache License 2.0 |

Upstream license texts:

- [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)
- [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html)

## Repository license

Original Zhen Code contributions are licensed under GNU AGPLv3, as stated in
[`LICENSE`](LICENSE). No third-party source files have been vendored.
