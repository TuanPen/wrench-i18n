package vip.changpeng.myi18n.hook.core;

import lombok.RequiredArgsConstructor;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.hook.config.HookProperties;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 钩子准入判断：路由/请求级 + 响应级；不解析业务内容。
 */
@RequiredArgsConstructor
public class HookSkipDecider {

    private static final byte[] MARKER_BYTES = I18nProtocolConstants.MARKER_PREFIX_I18N
            .getBytes(StandardCharsets.US_ASCII);

    private final HookProperties properties;

    public boolean requestAllowed(String path, String optOutHeader) {
        if (path == null || path.isEmpty() || isOptOut(optOutHeader)) {
            return false;
        }
        if (properties.getRoutePatterns() == null || properties.getRoutePatterns().isEmpty()) {
            return true;
        }
        for (String pattern : properties.getRoutePatterns()) {
            if (pattern != null && !pattern.isBlank() && antMatch(pattern.trim(), path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 响应级准入：类型、编码、已翻标记、Content-Length 与上限。
     * 已知长度超过上限直接透传；未知长度（-1）允许进入有界缓冲，超限后切流式透传。
     */
    public boolean responseEligible(String contentType, String contentEncoding, String appliedVersion,
                                    long contentLength) {
        if (appliedVersion != null && !appliedVersion.isBlank()) {
            return false;
        }
        if (contentEncoding != null && !contentEncoding.isBlank()
                && !"identity".equalsIgnoreCase(contentEncoding.trim())) {
            return false;
        }
        String baseType = baseContentType(contentType);
        if (!isJson(baseType) && !"text/plain".equals(baseType)) {
            return false;
        }
        int max = properties.getMaxBodyBytes();
        return contentLength < 0 || contentLength <= max;
    }

    /** 可选的标记预扫；只在 markerRequired=true 时调用 */
    public boolean markerPresent(byte[] body) {
        if (body == null || body.length < MARKER_BYTES.length) {
            return false;
        }
        for (int i = 0; i <= body.length - MARKER_BYTES.length; i++) {
            int j = 0;
            while (j < MARKER_BYTES.length && body[i + j] == MARKER_BYTES[j]) {
                j++;
            }
            if (j == MARKER_BYTES.length) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOptOut(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        return "off".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v) || "0".equals(v);
    }

    public static String baseContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int idx = contentType.indexOf(';');
        return (idx >= 0 ? contentType.substring(0, idx) : contentType).trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isJson(String baseContentType) {
        return "application/json".equals(baseContentType) || baseContentType.endsWith("+json");
    }

    static boolean antMatch(String pattern, String path) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i++;
                } else {
                    regex.append("[^/]*");
                }
            } else if ("\\.[]{}()+-^$|".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
        }
        return Pattern.matches(regex.toString(), path);
    }
}
