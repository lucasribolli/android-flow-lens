package dev.flowlens.core;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

class WebViewHeadersReviewTest {
    private static final String WEBVIEW = "android/webkit/WebView";
    private static final String HEADERS_DESC = "(Ljava/lang/String;Ljava/util/Map;)V";
    private static final String REVIEW_RULE = "webview-headers-review";
    @TempDir Path directory;

    @Test void localIntentExtraProvenanceIsReportedWithoutClaimingHeaderContents() throws IOException {
        Map<String, Object> result = analyze("localExtra",
                "(Landroid/content/Intent;Landroid/webkit/WebView;Ljava/util/Map;)V", mv -> {
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitLdcInsn("url");
                    mv.visitMethodInsn(INVOKEVIRTUAL, "android/content/Intent", "getStringExtra",
                            "(Ljava/lang/String;)Ljava/lang/String;", false);
                    mv.visitVarInsn(ASTORE, 3);
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitVarInsn(ALOAD, 3);
                    mv.visitVarInsn(ALOAD, 2);
                    loadWithHeaders(mv);
                    mv.visitInsn(RETURN);
                });
        Map<String, Object> finding = onlyReview(result);
        assertEquals("review-candidate", finding.get("kind"));
        assertEquals("local-url-source", finding.get("evidenceLevel"));
        assertEquals("getStringExtra", source(finding).get("name"));
        assertEquals("unresolved", finding.get("headerContents"));
        assertTrue(finding.get("uncertainty").toString().contains("attacker control are unproven"));
        assertFalse(finding.get("evidence").toString().contains("Authorization"));
    }

    @Test void crossMethodUrlAndHeaderArgumentsStillProduceAnOverloadReview() throws IOException {
        // Both values may have come from other Activities/helpers, outside intraprocedural analysis.
        Map<String, Object> result = analyze("crossMethodShape",
                "(Landroid/webkit/WebView;Ljava/lang/String;Ljava/util/Map;)V", mv -> {
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitVarInsn(ALOAD, 2);
                    loadWithHeaders(mv);
                    mv.visitInsn(RETURN);
                });
        Map<String, Object> finding = onlyReview(result);
        assertEquals("overload-only", finding.get("evidenceLevel"));
        assertNull(finding.get("source"));
        assertEquals(List.of(), finding.get("urlSources"));
        assertTrue(finding.get("uncertainty").toString().contains("inter-component URL flow is not established"));
    }

    @Test void harmlessHeadersAndTrustedUrlRemainReviewOnly() throws IOException {
        Map<String, Object> result = analyze("harmlessHeaders", "(Landroid/webkit/WebView;)V", mv -> {
            mv.visitVarInsn(ALOAD, 0);
            mv.visitLdcInsn("https://trusted.example/");
            mv.visitLdcInsn("X-Debug");
            mv.visitLdcInsn("enabled");
            mv.visitMethodInsn(INVOKESTATIC, "java/util/Collections", "singletonMap",
                    "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/Map;", false);
            loadWithHeaders(mv);
            mv.visitInsn(RETURN);
        });
        Map<String, Object> finding = onlyReview(result);
        assertEquals("overload-only", finding.get("evidenceLevel"));
        assertEquals("review-candidate", finding.get("kind"));
        assertEquals("unresolved", finding.get("headerContents"));
        assertFalse(finding.get("evidence").toString().contains("sensitive"));
    }

    @Test void onlyTheTwoArgumentWebViewOverloadIsReviewed() throws IOException {
        Map<String, Object> result = analyze("singleArgument",
                "(Landroid/content/Intent;Landroid/webkit/WebView;)V", mv -> {
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitLdcInsn("url");
                    mv.visitMethodInsn(INVOKEVIRTUAL, "android/content/Intent", "getStringExtra",
                            "(Ljava/lang/String;)Ljava/lang/String;", false);
                    mv.visitMethodInsn(INVOKEVIRTUAL, WEBVIEW, "loadUrl", "(Ljava/lang/String;)V", false);
                    mv.visitInsn(RETURN);
                });
        assertTrue(reviewFindings(result).isEmpty());
        assertEquals(1, findings(result).size(), "The existing one-argument URL-flow rule still applies");
    }

    @Test void unreachableHeaderOverloadDoesNotProduceAReview() throws IOException {
        Map<String, Object> result = analyze("unreachable",
                "(Landroid/webkit/WebView;Ljava/util/Map;)V", mv -> {
                    mv.visitInsn(RETURN);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitLdcInsn("https://trusted.example/");
                    mv.visitVarInsn(ALOAD, 1);
                    loadWithHeaders(mv);
                    mv.visitInsn(RETURN);
                });
        assertTrue(reviewFindings(result).isEmpty());
    }

    @Test void queryParameterFromIntentDataRetainsLocalOriginAndUnknownCallCaveat() throws IOException {
        Map<String, Object> result = analyze("queryParameter",
                "(Landroid/content/Intent;Landroid/webkit/WebView;Ljava/util/Map;)V", mv -> {
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitMethodInsn(INVOKEVIRTUAL, "android/content/Intent", "getData",
                            "()Landroid/net/Uri;", false);
                    mv.visitLdcInsn("url");
                    mv.visitMethodInsn(INVOKEVIRTUAL, "android/net/Uri", "getQueryParameter",
                            "(Ljava/lang/String;)Ljava/lang/String;", false);
                    mv.visitVarInsn(ALOAD, 2);
                    loadWithHeaders(mv);
                    mv.visitInsn(RETURN);
                });
        Map<String, Object> finding = onlyReview(result);
        assertEquals("local-url-source", finding.get("evidenceLevel"));
        assertEquals("getData", source(finding).get("name"));
        assertTrue(finding.get("uncertainty").toString().contains("unknown-call propagation"));
    }

    @Test void arbitraryUriQueryParameterIsNotMistakenForIntentInput() throws IOException {
        Map<String, Object> result = analyze("arbitraryUri",
                "(Landroid/net/Uri;Landroid/webkit/WebView;Ljava/util/Map;)V", mv -> {
                    mv.visitVarInsn(ALOAD, 1);
                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitLdcInsn("url");
                    mv.visitMethodInsn(INVOKEVIRTUAL, "android/net/Uri", "getQueryParameter",
                            "(Ljava/lang/String;)Ljava/lang/String;", false);
                    mv.visitVarInsn(ALOAD, 2);
                    loadWithHeaders(mv);
                    mv.visitInsn(RETURN);
                });
        assertEquals("overload-only", onlyReview(result).get("evidenceLevel"));
    }

    private Map<String, Object> analyze(String name, String descriptor, Consumer<MethodVisitor> body)
            throws IOException {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(V17, ACC_PUBLIC, "fixtures/WebViewCase", null, "java/lang/Object", null);
        writer.visitSource("WebViewCase.java", null);
        MethodVisitor method = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, name, descriptor, null, null);
        method.visitCode();
        body.accept(method);
        method.visitMaxs(16, 8);
        method.visitEnd();
        writer.visitEnd();
        Path input = directory.resolve("WebViewCase.class");
        Files.write(input, writer.toByteArray());
        return new BytecodeAnalyzer().analyze(List.of(input), Rule.defaults());
    }

    private static void loadWithHeaders(MethodVisitor method) {
        method.visitMethodInsn(INVOKEVIRTUAL, WEBVIEW, "loadUrl", HEADERS_DESC, false);
    }

    private static Map<String, Object> onlyReview(Map<String, Object> result) {
        List<Map<String, Object>> reviews = reviewFindings(result);
        assertEquals(1, reviews.size(), "Expected one WebView headers review finding");
        return reviews.get(0);
    }

    private static List<Map<String, Object>> reviewFindings(Map<String, Object> result) {
        return findings(result).stream().filter(f -> REVIEW_RULE.equals(f.get("rule"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> findings(Map<String, Object> result) {
        return (List<Map<String, Object>>) result.get("findings");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> source(Map<String, Object> finding) {
        return (Map<String, Object>) finding.get("source");
    }
}
