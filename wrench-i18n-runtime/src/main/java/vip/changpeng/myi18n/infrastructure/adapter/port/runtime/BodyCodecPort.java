package vip.changpeng.myi18n.infrastructure.adapter.port.runtime;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IBodyCodecPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 请求体编解码：JSON token 级遍历，只替换命中的字符串值，数字字面量/null/字段顺序原样保留。
 */
@Component
public class BodyCodecPort implements IBodyCodecPort {

    private final JsonFactory jsonFactory;

    public BodyCodecPort(ObjectMapper objectMapper) {
        this.jsonFactory = objectMapper.getFactory();
    }

    @Override
    public BodyRewriteResultVO rewrite(byte[] body, boolean plainText, IValueRewriteHandler handler) {
        if (body == null || body.length == 0) {
            return BodyRewriteResultVO.builder().body(body == null ? new byte[0] : body).changed(false).build();
        }
        if (plainText) {
            String value = new String(body, StandardCharsets.UTF_8);
            RewriteValueVO result = handler.rewrite("", value);
            if (result == null || !result.isChanged()) {
                return BodyRewriteResultVO.builder().body(body).changed(false).build();
            }
            byte[] bytes = result.getValue() == null ? new byte[0] : result.getValue().getBytes(StandardCharsets.UTF_8);
            return BodyRewriteResultVO.builder().body(bytes).changed(true).build();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 64);
        boolean[] changed = {false};
        try (JsonParser parser = jsonFactory.createParser(body);
             JsonGenerator generator = jsonFactory.createGenerator(out)) {
            JsonToken first = parser.nextToken();
            if (first == null) {
                return BodyRewriteResultVO.builder().body(body).changed(false).build();
            }
            copyValue(parser, generator, "", handler, changed);
            generator.flush();
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid json body: " + e.getMessage(), e);
        }
        if (!changed[0]) {
            return BodyRewriteResultVO.builder().body(body).changed(false).build();
        }
        return BodyRewriteResultVO.builder().body(out.toByteArray()).changed(true).build();
    }

    private void copyValue(JsonParser parser, JsonGenerator generator, String path,
                           IValueRewriteHandler handler, boolean[] changed) throws Exception {
        JsonToken token = parser.currentToken();
        if (token == null) {
            return;
        }
        switch (token) {
            case START_OBJECT -> {
                generator.writeStartObject();
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    String field = parser.currentName();
                    generator.writeFieldName(field);
                    parser.nextToken();
                    String childPath = path.isEmpty() ? field : path + "." + field;
                    copyValue(parser, generator, childPath, handler, changed);
                }
                generator.writeEndObject();
            }
            case START_ARRAY -> {
                generator.writeStartArray();
                int index = 0;
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    String childPath = path.isEmpty() ? String.valueOf(index) : path + "." + index;
                    copyValue(parser, generator, childPath, handler, changed);
                    index++;
                }
                generator.writeEndArray();
            }
            case VALUE_STRING -> {
                String value = parser.getText();
                RewriteValueVO result = handler.rewrite(path, value);
                if (result != null && result.isChanged()) {
                    generator.writeString(result.getValue() == null ? "" : result.getValue());
                    changed[0] = true;
                } else {
                    generator.writeString(value);
                }
            }
            case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> {
                // 按原始字面量写回，保留精度（如 1.0 不会变成 1）
                generator.writeNumber(parser.getText());
            }
            case VALUE_TRUE -> generator.writeBoolean(true);
            case VALUE_FALSE -> generator.writeBoolean(false);
            case VALUE_NULL -> generator.writeNull();
            default -> throw new IllegalArgumentException("unexpected json token: " + token);
        }
    }
}
