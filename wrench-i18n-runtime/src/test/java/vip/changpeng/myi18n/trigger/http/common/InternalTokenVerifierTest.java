package vip.changpeng.myi18n.trigger.http.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalTokenVerifierTest {

    @Test
    void requiresTokenOnlyForRuntimeInnerPaths() {
        assertTrue(InternalTokenVerifier.requiresToken("/inner/v1/transform"));
        assertTrue(InternalTokenVerifier.requiresToken("/inner/v1/simulate"));
        assertTrue(InternalTokenVerifier.requiresToken("/inner/v1/status"));
        assertTrue(InternalTokenVerifier.requiresToken("/inner/v1/locale/resolve"));
        assertTrue(InternalTokenVerifier.requiresToken("/inner/v1/status/"));
        assertFalse(InternalTokenVerifier.requiresToken("/inner/v1/distribution/pointer"));
        assertFalse(InternalTokenVerifier.requiresToken("/api/order/detail"));
        assertFalse(InternalTokenVerifier.requiresToken(null));
    }

    @Test
    void allowsWhenTokenNotConfigured() {
        assertTrue(InternalTokenVerifier.isAllowed("", null));
        assertTrue(InternalTokenVerifier.isAllowed("   ", "anything"));
        assertTrue(InternalTokenVerifier.isAllowed(null, null));
    }

    @Test
    void enforcesExactTokenWhenConfigured() {
        assertTrue(InternalTokenVerifier.isAllowed("secret-token", "secret-token"));
        assertTrue(InternalTokenVerifier.isAllowed(" secret-token ", "secret-token"));
        assertFalse(InternalTokenVerifier.isAllowed("secret-token", null));
        assertFalse(InternalTokenVerifier.isAllowed("secret-token", ""));
        assertFalse(InternalTokenVerifier.isAllowed("secret-token", "wrong"));
    }
}
