package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectorMatcherTest {

    @Test
    void exactPathMatches() {
        assertTrue(SelectorMatcher.matches("data.status", "data.status"));
        assertFalse(SelectorMatcher.matches("data.status", "data.detail.status"));
    }

    @Test
    void arrayWildcardMatchesIndexedPath() {
        assertTrue(SelectorMatcher.matches("data.items[*].status", "data.items.0.status"));
        assertTrue(SelectorMatcher.matches("data.items[].status", "data.items.12.status"));
        assertTrue(SelectorMatcher.matches("data.items[0].status", "data.items.0.status"));
        assertFalse(SelectorMatcher.matches("data.items[0].status", "data.items.1.status"));
    }

    @Test
    void segmentWildcardAndDeepWildcard() {
        assertTrue(SelectorMatcher.matches("data.*.status", "data.order.status"));
        assertTrue(SelectorMatcher.matches("data.**", "data.items.0.status"));
        assertFalse(SelectorMatcher.matches("data.*", "data.items.0.status"));
    }
}
