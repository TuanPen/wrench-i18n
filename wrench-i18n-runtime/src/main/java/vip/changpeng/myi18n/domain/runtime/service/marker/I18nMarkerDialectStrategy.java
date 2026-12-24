package vip.changpeng.myi18n.domain.runtime.service.marker;

import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.runtime.model.valobj.MarkerTokenVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ValueSegmentVO;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 默认标记方言：$i18n{key} / $i18n{key; name=value}；$$i18n{ 转义为字面量。
 * key = namespace.module.name（每段小写字母开头，含小写字母/数字/下划线）。
 */
@Service
public class I18nMarkerDialectStrategy implements IMarkerDialectStrategy {

    public static final String PREFIX = "$i18n{";
    private static final String ESCAPED_PREFIX = "$$i18n{";

    private static final Pattern KEY_SEGMENT = Pattern.compile("[a-z][a-z0-9_]{0,47}");
    private static final Pattern ARG_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,31}");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?");
    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}.*");
    private static final int MAX_MARKER_CONTENT = 512;

    @Override
    public ParsedValueVO parse(String value, boolean embeddedEnabled) {
        if (value == null || value.indexOf(PREFIX) < 0) {
            return plain(value);
        }
        if (value.startsWith(PREFIX)) {
            ParsedValueVO whole = parseWhole(value);
            if (whole.isHasMarker()) {
                return whole;
            }
        } else if (value.startsWith(ESCAPED_PREFIX)) {
            return parseWhole(value);
        }
        return embeddedEnabled ? parseEmbedded(value) : plain(value);
    }

    private ParsedValueVO parseWhole(String value) {
        if (value.startsWith(ESCAPED_PREFIX)) {
            return ParsedValueVO.builder()
                    .hasMarker(false)
                    .wholeMarker(false)
                    .segments(List.of(ValueSegmentVO.text(value.substring(1))))
                    .build();
        }
        if (!value.startsWith(PREFIX)) {
            return plain(value);
        }
        int close = findClose(value, PREFIX.length());
        if (close != value.length() - 1) {
            return plain(value);
        }
        MarkerTokenVO token = parseTokenContent(value.substring(PREFIX.length(), close), value);
        if (token == null) {
            return plain(value);
        }
        return ParsedValueVO.builder()
                .hasMarker(true)
                .wholeMarker(true)
                .segments(List.of(ValueSegmentVO.marker(token, value, true)))
                .build();
    }

    private ParsedValueVO parseEmbedded(String value) {
        List<ValueSegmentVO> segments = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int i = 0;
        int len = value.length();
        while (i < len) {
            char c = value.charAt(i);
            if (c == '$') {
                if (value.startsWith(ESCAPED_PREFIX, i)) {
                    text.append(PREFIX);
                    i += ESCAPED_PREFIX.length();
                    continue;
                }
                if (value.startsWith(PREFIX, i)) {
                    int close = findClose(value, i + PREFIX.length());
                    if (close > i) {
                        String raw = value.substring(i, close + 1);
                        MarkerTokenVO token = parseTokenContent(value.substring(i + PREFIX.length(), close), raw);
                        if (token != null) {
                            if (!text.isEmpty()) {
                                segments.add(ValueSegmentVO.text(text.toString()));
                                text.setLength(0);
                            }
                            segments.add(ValueSegmentVO.marker(token, raw, false));
                            i = close + 1;
                            continue;
                        }
                    }
                    text.append(PREFIX);
                    i += PREFIX.length();
                    continue;
                }
            }
            text.append(c);
            i++;
        }
        if (!text.isEmpty()) {
            segments.add(ValueSegmentVO.text(text.toString()));
        }
        boolean hasMarker = segments.stream().anyMatch(ValueSegmentVO::isMarker);
        return ParsedValueVO.builder()
                .hasMarker(hasMarker)
                .wholeMarker(false)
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

    /** 返回与 start 处左花括号配对的右花括号下标；字符串引号内的 } 不算 */
    private int findClose(String value, int start) {
        boolean inQuote = false;
        boolean escape = false;
        int limit = Math.min(value.length(), start + MAX_MARKER_CONTENT + 1);
        for (int i = start; i < limit; i++) {
            char c = value.charAt(i);
            if (escape) {
                escape = false;
                continue;
            }
            if (c == '\\') {
                escape = true;
                continue;
            }
            if (c == '"') {
                inQuote = !inQuote;
                continue;
            }
            if (!inQuote && c == '}') {
                return i;
            }
        }
        return -1;
    }

    private MarkerTokenVO parseTokenContent(String content, String raw) {
        if (content == null || content.isBlank() || content.length() > MAX_MARKER_CONTENT) {
            return null;
        }
        String keyPart;
        String argsPart = null;
        int semicolon = content.indexOf(';');
        if (semicolon >= 0) {
            keyPart = content.substring(0, semicolon).trim();
            argsPart = content.substring(semicolon + 1).trim();
        } else {
            keyPart = content.trim();
        }
        if (!validKey(keyPart)) {
            return null;
        }
        Map<String, Object> args = new LinkedHashMap<>();
        if (argsPart != null && !argsPart.isEmpty()) {
            if (!parseArgs(argsPart, args)) {
                return null;
            }
        }
        return MarkerTokenVO.builder()
                .key(keyPart)
                .args(args)
                .raw(raw)
                .build();
    }

    private boolean validKey(String key) {
        if (key == null || key.isEmpty() || key.length() > 200) {
            return false;
        }
        String[] parts = key.split("\\.", -1);
        if (parts.length != 3) {
            return false;
        }
        for (String part : parts) {
            if (!KEY_SEGMENT.matcher(part).matches()) {
                return false;
            }
        }
        return true;
    }

    private boolean parseArgs(String text, Map<String, Object> args) {
        for (String item : splitArgs(text)) {
            String part = item.trim();
            if (part.isEmpty()) {
                continue;
            }
            int eq = part.indexOf('=');
            if (eq <= 0) {
                return false;
            }
            String name = part.substring(0, eq).trim();
            if (!ARG_NAME.matcher(name).matches()) {
                return false;
            }
            String literal = part.substring(eq + 1).trim();
            Object value = parseLiteral(literal);
            if (value == UNPARSED) {
                return false;
            }
            args.put(name, value);
        }
        return true;
    }

    private static final Object UNPARSED = new Object();

    private List<String> splitArgs(String text) {
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        boolean escape = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escape) {
                current.append(c);
                escape = false;
                continue;
            }
            if (c == '\\' && inQuote) {
                current.append(c);
                escape = true;
                continue;
            }
            if (c == '"') {
                inQuote = !inQuote;
                current.append(c);
                continue;
            }
            if (c == ',' && !inQuote) {
                items.add(current.toString());
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        if (inQuote) {
            return List.of();
        }
        items.add(current.toString());
        return items;
    }

    private Object parseLiteral(String literal) {
        if (literal.isEmpty()) {
            return UNPARSED;
        }
        if (literal.startsWith("\"")) {
            if (literal.length() < 2 || !literal.endsWith("\"")) {
                return UNPARSED;
            }
            StringBuilder sb = new StringBuilder();
            boolean escape = false;
            for (int i = 1; i < literal.length() - 1; i++) {
                char c = literal.charAt(i);
                if (escape) {
                    sb.append(c);
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    return UNPARSED;
                } else {
                    sb.append(c);
                }
            }
            return escape ? UNPARSED : sb.toString();
        }
        if ("true".equals(literal)) {
            return Boolean.TRUE;
        }
        if ("false".equals(literal)) {
            return Boolean.FALSE;
        }
        if (NUMBER.matcher(literal).matches()) {
            if (literal.indexOf('.') < 0 && literal.indexOf('e') < 0 && literal.indexOf('E') < 0) {
                try {
                    return Long.valueOf(literal);
                } catch (NumberFormatException e) {
                    return new BigDecimal(literal);
                }
            }
            try {
                return new BigDecimal(literal);
            } catch (NumberFormatException e) {
                return UNPARSED;
            }
        }
        if (ISO_DATE.matcher(literal).matches()) {
            Object temporal = parseTemporal(literal);
            if (temporal != null) {
                return temporal;
            }
        }
        // 未加引号的裸字符串（如枚举名）；含空白或标点视为语法错误
        if (literal.indexOf(' ') >= 0 || literal.indexOf('\t') >= 0) {
            return UNPARSED;
        }
        return literal;
    }

    private Object parseTemporal(String literal) {
        try {
            return OffsetDateTime.parse(literal);
        } catch (RuntimeException ignored) {
            // 尝试下一种格式
        }
        try {
            return ZonedDateTime.parse(literal);
        } catch (RuntimeException ignored) {
            // 尝试下一种格式
        }
        try {
            return Instant.parse(literal);
        } catch (RuntimeException ignored) {
            // 尝试下一种格式
        }
        try {
            return LocalDateTime.parse(literal);
        } catch (RuntimeException ignored) {
            // 尝试下一种格式
        }
        try {
            if (literal.length() == 10) {
                return LocalDate.parse(literal);
            }
        } catch (RuntimeException ignored) {
            // 非日期
        }
        return null;
    }
}
