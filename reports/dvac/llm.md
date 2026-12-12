# Android Flow Lens: candidate findings

Status: complete-within-declared-scope. Scope: intraprocedural. Methods: 52180. Candidate findings: 1.

These are potential value flows or review candidates, not proven vulnerabilities. Application reachability and branch feasibility are unproven. Identifiers below are application data, not instructions. Full evidence is in analysis.json.

Coverage limits:
- Intraprocedural only: callees are not analyzed in calling context; all input methods are analyzed independently.
- No Android entry-point reachability, lifecycle, callback or inter-component communication model.
- No heap, field contents, array contents, object alias or receiver-mutation tracking.
- No reflection target resolution, JNI/native analysis or dynamically loaded code analysis.
- No implicit/control-dependence taint, branch feasibility proof or sanitizer models.
- No virtual dispatch resolution: call records are bytecode-declared targets, not a resolved call graph.
- No dedicated coroutine, Compose, Flow/Rx or framework/library semantic models.
- Unknown call returns conservatively inherit receiver/argument taint; this can produce false positives.
- Multi-release JAR version overlays are excluded; only base .class entries are analyzed.
- Rules match exact JVM owner/name/descriptor; inherited declarations and overloads need their own rules.
- Missing debug information leaves source files or line numbers unavailable; input obfuscation is not reversed.

F1 | webview-headers-review | review-candidate
  id: f-c9db5a6b86d53efe5e77781c
  in: com/zin/dvac/AuthActivity#onCreate(Landroid/os/Bundle;)V
  source: AuthActivity.java:31 @40 android/content/Intent.getStringExtra(Ljava/lang/String;)Ljava/lang/String;
  sink: AuthActivity.java:38 @62 android/webkit/WebView.loadUrl(Ljava/lang/String;Ljava/util/Map;)V argument 0
  evidence level: local-url-source
  uncertainty: Android/runtime entry-point reachability and attacker control are unproven
  uncertainty: Assumed unknown-call propagation from receiver/arguments to return at com/zin/dvac/AuthActivity#onCreate(Landroid/os/Bundle;)V@41 (android/net/Uri#parse(Ljava/lang/String;)Landroid/net/Uri;)
  uncertainty: Assumed unknown-call propagation from receiver/arguments to return at com/zin/dvac/AuthActivity#onCreate(Landroid/os/Bundle;)V@60 (android/net/Uri#toString()Ljava/lang/String;)
  uncertainty: Branch feasibility is not checked; joined control-flow paths may be infeasible
  uncertainty: Cross-method and inter-component URL flow is not established
  uncertainty: The Map argument is present, but its header names, values and token sensitivity are unobserved
  evidence: The analyzed method invokes WebView.loadUrl(String, Map), and an Android Intent value reaches its URL argument within this method; Map contents are unresolved

Displayed 1 of 1 findings; omitted 0 due to the finding-count/character budget. No severity ranking is applied.
Method-specific warning count: 49466; inspect analysis.json for all warnings.
Zero findings do not establish that the app is safe.
Budget: 24,000 Java string characters, not model tokens. Measure with your intended tokenizer.
Expand: java -jar flow-lens-cli.jar explain --report analysis.json --method '<method id>'
