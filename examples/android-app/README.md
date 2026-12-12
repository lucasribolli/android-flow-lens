# Android compiler-pipeline fixture

This is a tiny, intentionally unsafe Android application used to verify Flow Lens's build integration and WebView review rules. It is an analysis fixture, not a production application. It requires Java 17 or newer, Gradle 8.10.2, Android SDK platform 35, and build tools 35.0.0. Configure the SDK through `ANDROID_HOME` or a local `local.properties` file.

From the Flow Lens repository root, use the root wrapper:

```sh
./gradlew -p examples/android-app :app:analyzeDebugFlow :app:analyzeReleaseFlow
```

Or run the same command with an installed Gradle 8.10.2 executable. This standalone example includes the Flow Lens build through `pluginManagement.includeBuild("../..")`; it does not duplicate the Gradle wrapper.

Expected evidence:

- `MainActivity.onCreate` reads an Intent string extra and passes the value to `WebView.loadUrl`, producing one candidate taint finding.
- `MainActivity.overwrittenInput` overwrites the source value with `about:blank` before the sink, producing no taint finding.
- `DeepLinkActivity` is exported for `flowlens-fixture://open?url=...`. It reads the `url` query parameter and forwards it in an Intent extra to `AuthenticatedWebViewActivity`. That Activity reads the extra, obtains a synthetic `Authorization` header from `AuthHeaders`, and calls `WebView.loadUrl(String, Map)`. The analyzer should produce a `webview-headers-review` candidate with `local-url-source` evidence for this sink.
- `flowlens-fixture://open?url=...&mode=public` forwards the same untrusted URL to `PublicWebViewActivity`, which calls the one-argument `WebView.loadUrl(String)`. This path should produce no `webview-headers-review` candidate; the existing URL taint rule may still report its untrusted URL.
- `TrustedWebViewActivity` calls `WebView.loadUrl(String, Map)` with a fixed `https://trusted.example.test/account` URL. It should produce an `overload-only` `webview-headers-review` candidate. This deliberate false positive shows that the rule does not yet prove that the URL is externally controlled.
- Reports are written to `app/build/reports/flowlens/debug/` and `app/build/reports/flowlens/release/` as `analysis.json`, `findings.json`, and `llm.md`.
- The release variant enables minification, but its analysis task consumes the original compiled class artifacts before R8. Running these analysis tasks does not execute, install, or launch the application.

The review candidate is a signal for a human security check, not proof that credentials leave the app. Flow Lens currently sees the local `Intent.getStringExtra` source at the WebView sink; it does not establish the full cross-Activity route from `Uri.getQueryParameter`, inspect the helper's header values, or validate host trust. The token string is fake, the host names use the reserved `.test` domain, and analysis tasks make no network requests from the application.

This fixture exercises Java compilation and AGP task wiring. It does not validate Kotlin, lifecycle modeling, interprocedural taint, or production vulnerability detection. Partial analyses preserve their reports and fail the Gradle analysis task.
