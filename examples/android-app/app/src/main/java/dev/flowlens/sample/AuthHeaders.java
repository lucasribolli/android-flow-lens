package dev.flowlens.sample;

import java.util.Collections;
import java.util.Map;

/** Supplies a clearly fake credential for static analysis; no real secret is stored here. */
public final class AuthHeaders {
    private AuthHeaders() {}

    public static Map<String, String> forCurrentSession() {
        return Collections.singletonMap("Authorization", "Bearer synthetic-fixture-token");
    }
}
