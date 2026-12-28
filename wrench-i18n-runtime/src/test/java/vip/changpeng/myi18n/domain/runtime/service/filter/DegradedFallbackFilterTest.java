package vip.changpeng.myi18n.domain.runtime.service.filter;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IBodyCodecPort;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.TransformResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;
import vip.changpeng.myi18n.domain.runtime.service.marker.I18nMarkerDialectStrategy;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DegradedFallbackFilterTest {

    /** 测试用文本编解码：把整个 body 当成单值交给 handler */
    private final IBodyCodecPort textCodec = (body, plainText, handler) -> {
        String value = new String(body, StandardCharsets.UTF_8);
        RewriteValueVO result = handler.rewrite("", value);
        if (result == null || !result.isChanged()) {
            return BodyRewriteResultVO.builder().body(body).changed(false).build();
        }
        return BodyRewriteResultVO.builder()
                .body(result.getValue() == null ? new byte[0] : result.getValue().getBytes(StandardCharsets.UTF_8))
                .changed(true)
                .build();
    };

    private final DegradedFallbackFilter filter =
            new DegradedFallbackFilter(textCodec, new I18nMarkerDialectStrategy());

    private TransformSessionEntity session(String body, boolean optOut, String contentType) {
        TransformCommandEntity command = TransformCommandEntity.builder()
                .contentType(contentType)
                .optOut(optOut)
                .body(body.getBytes(StandardCharsets.UTF_8))
                .build();
        return TransformSessionEntity.builder().command(command).build();
    }

    @Test
    void replacesMarkersWithReadableKeysWithoutSnapshot() {
        TransformSessionEntity session = session(
                "Hi $i18n{order.action.cancel} and $i18n{order.items.summary; n=3}!", false, "text/plain");
        filter.filter(session);

        assertTrue(session.isTerminated());
        assertEquals(VerdictVO.DEGRADED, session.getVerdict());
        assertTrue(session.isBodyChanged());
        assertEquals("Hi order.action.cancel and order.items.summary!",
                new String(session.getRewrittenBody(), StandardCharsets.UTF_8));
    }

    @Test
    void optOutAndAppliedSkipSanitize() {
        TransformSessionEntity optOut = session("Hi $i18n{order.action.cancel}", true, "text/plain");
        filter.filter(optOut);
        assertFalse(optOut.isBodyChanged());
        assertEquals(VerdictVO.SKIP, optOut.getVerdict());

        TransformSessionEntity applied = TransformSessionEntity.builder()
                .command(TransformCommandEntity.builder()
                        .contentType("text/plain")
                        .appliedVersion("1")
                        .body("Hi $i18n{order.action.cancel}".getBytes(StandardCharsets.UTF_8))
                        .build())
                .build();
        filter.filter(applied);
        assertFalse(applied.isBodyChanged());
        assertEquals(VerdictVO.SKIP, applied.getVerdict());
    }

    @Test
    void escapedMarkerAndPlainTextRemainUnchanged() {
        TransformSessionEntity escaped = session("literal $$i18n{order.action.cancel}", false, "text/plain");
        filter.filter(escaped);
        assertEquals(VerdictVO.DEGRADED, escaped.getVerdict());
        assertFalse(escaped.isBodyChanged());

        TransformSessionEntity plain = session("no marker here", false, "application/json");
        filter.filter(plain);
        assertFalse(plain.isBodyChanged());
    }

    @Test
    void rewriteProducesChangedDegradedResultWithHeaders() {
        TransformSessionEntity session = session("Hi $i18n{order.action.cancel}", false, "text/plain");
        filter.filter(session);
        TransformResultVO result = new RewriteFilter().filter(session, System.nanoTime());

        assertTrue(result.isChanged());
        assertEquals(VerdictVO.DEGRADED, result.getVerdict());
        assertEquals("Hi order.action.cancel", new String(result.getBody(), StandardCharsets.UTF_8));
        assertEquals(VerdictVO.DEGRADED, result.getDelta().getSetHeaders().get("X-I18n-Status"));
        assertFalse(result.getDelta().getSetHeaders().containsKey("X-I18n-Applied"));
        assertTrue(result.getDelta().getRemoveHeaders().contains("ETag"));
    }

    @Test
    void sanitizeCleansMarkersWithoutTouchingVerdict() {
        TransformSessionEntity session = session("Hi $i18n{order.action.cancel}!", false, "text/plain");
        assertTrue(filter.sanitize(session));
        assertTrue(session.isBodyChanged());
        assertEquals("Hi order.action.cancel!", new String(session.getRewrittenBody(), StandardCharsets.UTF_8));
        assertEquals(null, session.getVerdict());
        assertFalse(session.isTerminated());
    }

    @Test
    void sanitizeSkipsOptOutAndOversize() {
        TransformSessionEntity optOut = session("Hi $i18n{order.action.cancel}", true, "text/plain");
        assertFalse(filter.sanitize(optOut));
        assertFalse(optOut.isBodyChanged());
    }
}
