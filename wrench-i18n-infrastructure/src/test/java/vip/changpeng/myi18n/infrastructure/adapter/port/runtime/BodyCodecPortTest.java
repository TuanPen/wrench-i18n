package vip.changpeng.myi18n.infrastructure.adapter.port.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyCodecPortTest {

    private final BodyCodecPort codec = new BodyCodecPort(new ObjectMapper());

    @Test
    void replacesStringLeavesNumbersAndNullUntouched() {
        String json = "{\"code\":0,\"data\":{\"price\":1.0,\"big\":12345678901234567890,"
                + "\"remark\":null,\"status\":\"PAID\",\"buttons\":[\"$i18n{order.action.cancel}\",\"其他\"]}}";
        BodyRewriteResultVO result = codec.rewrite(json.getBytes(StandardCharsets.UTF_8), false, (path, value) -> {
            if ("data.status".equals(path) && "PAID".equals(value)) {
                return RewriteValueVO.changed("Paid");
            }
            if ("data.buttons.0".equals(path)) {
                return RewriteValueVO.changed("Cancel order");
            }
            return RewriteValueVO.unchanged(value);
        });
        assertTrue(result.isChanged());
        String out = new String(result.getBody(), StandardCharsets.UTF_8);
        assertTrue(out.contains("\"price\":1.0"), out);
        assertTrue(out.contains("\"big\":12345678901234567890"), out);
        assertTrue(out.contains("\"remark\":null"), out);
        assertTrue(out.contains("\"status\":\"Paid\""), out);
        assertTrue(out.contains("\"buttons\":[\"Cancel order\",\"其他\"]"), out);
    }

    @Test
    void unchangedReturnsOriginalBytes() {
        byte[] original = "{\"a\":1.0,\"b\":\"x\"}".getBytes(StandardCharsets.UTF_8);
        BodyRewriteResultVO result = codec.rewrite(original, false, (path, value) -> RewriteValueVO.unchanged(value));
        assertFalse(result.isChanged());
        assertEquals(new String(original, StandardCharsets.UTF_8), new String(result.getBody(), StandardCharsets.UTF_8));
    }

    @Test
    void plainTextRewritesWholeBody() {
        BodyRewriteResultVO result = codec.rewrite("hello $i18n{a.b.c}".getBytes(StandardCharsets.UTF_8), true,
                (path, value) -> RewriteValueVO.changed("你好"));
        assertTrue(result.isChanged());
        assertEquals("你好", new String(result.getBody(), StandardCharsets.UTF_8));
    }
}
