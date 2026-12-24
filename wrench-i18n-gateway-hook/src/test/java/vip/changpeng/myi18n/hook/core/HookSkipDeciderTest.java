package vip.changpeng.myi18n.hook.core;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.hook.config.HookProperties;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HookSkipDeciderTest {

    private HookSkipDecider decider(List<String> patterns) {
        HookProperties properties = new HookProperties();
        properties.setRoutePatterns(patterns);
        properties.setMaxBodyBytes(1024);
        return new HookSkipDecider(properties);
    }

    @Test
    void routeAllowlistAndOptOut() {
        HookSkipDecider decider = decider(List.of("/api/order/**"));
        assertTrue(decider.requestAllowed("/api/order/detail", null));
        assertFalse(decider.requestAllowed("/api/other/detail", null));
        assertFalse(decider.requestAllowed("/api/order/detail", "off"));
        HookSkipDecider all = decider(List.of());
        assertTrue(all.requestAllowed("/anything", null));
    }

    @Test
    void responseEligibilityByTypeEncodingAppliedAndLength() {
        HookSkipDecider decider = decider(List.of("/api/**"));
        assertTrue(decider.responseEligible("application/json; charset=UTF-8", null, null, 100));
        assertTrue(decider.responseEligible("text/plain", "identity", "", 1024));
        assertFalse(decider.responseEligible("text/html", null, null, 100));
        assertTrue(decider.responseEligible("application/json", "gzip", null, 100));
        assertTrue(decider.responseEligible("application/json", "deflate", null, 100));
        assertFalse(decider.responseEligible("application/json", "br", null, 100));
        assertFalse(decider.responseEligible("application/json", null, "v1", 100));
        assertTrue(decider.responseEligible("application/json", null, null, -1));
        assertFalse(decider.responseEligible("application/json", null, null, 1025));
    }

    @Test
    void markerDetection() {
        HookSkipDecider decider = decider(List.of());
        assertTrue(decider.markerPresent("{\"a\":\"$i18n{order.a.b}\"}".getBytes()));
        assertFalse(decider.markerPresent("{\"a\":\"hi\"}".getBytes()));
    }
}
