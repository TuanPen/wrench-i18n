package vip.changpeng.myi18n.domain.runtime.service.marker;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.valobj.MarkerTokenVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 旧标记兼容方言：${module.label}。只替换能够通过 legacyAliases 映射到新词条的标记，
 * 未知的 ${...}（例如用户内容里的 ${快递柜}）原样保留。
 */
@Component
public class LegacyMarkerDialectStrategy {

    private static final String PREFIX = "${";

    public ParsedValueVO parse(String value, Map<String, String> legacyAliases) {
        if (value == null || value.indexOf(PREFIX) < 0 || legacyAliases == null || legacyAliases.isEmpty()) {
            return plain(value);
        }
        List<ValueSegmentVO> segments = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int len = value.length();
        int i = 0;
        boolean hasMarker = false;
        while (i < len) {
            if (value.charAt(i) == '$' && i + 1 < len && value.charAt(i + 1) == '{') {
                int close = value.indexOf('}', i + 2);
                if (close > i + 2) {
                    String alias = value.substring(i + 2, close);
                    String fullKey = legacyAliases.get(alias);
                    if (fullKey == null) {
                        fullKey = legacyAliases.get(alias.trim());
                    }
                    if (fullKey != null) {
                        if (!text.isEmpty()) {
                            segments.add(ValueSegmentVO.text(text.toString()));
                            text.setLength(0);
                        }
                        String raw = value.substring(i, close + 1);
                        boolean whole = i == 0 && close == len - 1;
                        MarkerTokenVO token = MarkerTokenVO.builder()
                                .key(fullKey)
                                .args(Map.of())
                                .raw(raw)
                                .build();
                        segments.add(ValueSegmentVO.marker(token, raw, whole));
                        hasMarker = true;
                        i = close + 1;
                        continue;
                    }
                }
            }
            text.append(value.charAt(i));
            i++;
        }
        if (!hasMarker) {
            return plain(value);
        }
        if (!text.isEmpty()) {
            segments.add(ValueSegmentVO.text(text.toString()));
        }
        return ParsedValueVO.builder()
                .hasMarker(true)
                .wholeMarker(segments.size() == 1 && segments.get(0).isMarker())
                .segments(List.copyOf(segments))
                .build();
    }

    private ParsedValueVO plain(String value) {
        return ParsedValueVO.builder()
                .hasMarker(false)
                .wholeMarker(false)
                .segments(value == null ? List.of() : List.of(ValueSegmentVO.text(value)))
                .build();
    }
}
