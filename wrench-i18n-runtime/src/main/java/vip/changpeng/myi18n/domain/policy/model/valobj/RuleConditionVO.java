package vip.changpeng.myi18n.domain.policy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 规则匹配条件。各字段为空表示不限制；同一字段多值之间为"或"。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleConditionVO {

    @Builder.Default
    private List<String> routePatterns = new ArrayList<>();
    private List<Integer> statusCodes;
    private List<String> contentTypes;
    private Integer minBodyBytes;
    private Integer maxBodyBytes;
    private List<String> tenants;
    private List<String> channels;
    /** 0-100，按 rule 种子 + userKey 稳定哈希 */
    private Integer grayPercent;
    private Boolean markerRequired;

    public void validate() {
        routePatterns = cleanStrings(routePatterns);
        contentTypes = cleanStrings(contentTypes).stream().map(s -> s.toLowerCase(Locale.ROOT)).toList();
        tenants = cleanStrings(tenants);
        channels = cleanStrings(channels);
        if (statusCodes != null) {
            for (Integer code : statusCodes) {
                if (code == null || code < 100 || code > 599) {
                    throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "invalid status code: " + code);
                }
            }
        }
        if (minBodyBytes != null && minBodyBytes < 0) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "minBodyBytes must be >= 0");
        }
        if (maxBodyBytes != null && maxBodyBytes <= 0) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "maxBodyBytes must be > 0");
        }
        if (minBodyBytes != null && maxBodyBytes != null && minBodyBytes > maxBodyBytes) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "minBodyBytes > maxBodyBytes");
        }
        if (grayPercent != null && (grayPercent < 0 || grayPercent > 100)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "grayPercent must be within 0-100");
        }
    }

    /** 无任何限制条件（策略上完全覆盖后续规则） */
    public boolean matchAll() {
        return isEmpty(routePatterns) && isEmpty(statusCodes) && isEmpty(contentTypes)
                && minBodyBytes == null && maxBodyBytes == null
                && isEmpty(tenants) && isEmpty(channels)
                && (grayPercent == null || grayPercent == 100)
                && !Boolean.TRUE.equals(markerRequired);
    }

    public boolean matches(RuleMatchContextVO ctx, String seed) {
        if (ctx == null) {
            return false;
        }
        if (!isEmpty(routePatterns)) {
            String route = Objects.requireNonNullElse(ctx.getRoute(), "");
            boolean any = false;
            for (String p : routePatterns) {
                if (antMatch(p, route)) {
                    any = true;
                    break;
                }
            }
            if (!any) {
                return false;
            }
        }
        if (!isEmpty(statusCodes) && !statusCodes.contains(ctx.getResponseStatus())) {
            return false;
        }
        if (!isEmpty(contentTypes)) {
            String ct = Objects.requireNonNullElse(ctx.getContentType(), "").toLowerCase(Locale.ROOT);
            boolean any = false;
            for (String c : contentTypes) {
                if (ct.startsWith(c)) {
                    any = true;
                    break;
                }
            }
            if (!any) {
                return false;
            }
        }
        long size = ctx.getBodyBytes() == null ? 0 : ctx.getBodyBytes();
        if (minBodyBytes != null && size < minBodyBytes) {
            return false;
        }
        if (maxBodyBytes != null && size > maxBodyBytes) {
            return false;
        }
        if (!isEmpty(tenants) && !tenants.contains(ctx.getTenant())) {
            return false;
        }
        if (!isEmpty(channels) && !channels.contains(ctx.getChannel())) {
            return false;
        }
        if (Boolean.TRUE.equals(markerRequired) && !Boolean.TRUE.equals(ctx.getMarkerPresent())) {
            return false;
        }
        if (grayPercent != null && grayPercent < 100) {
            if (grayPercent <= 0) {
                return false;
            }
            String userKey = ctx.getUserKey() == null ? "anonymous" : ctx.getUserKey();
            int bucket = Math.floorMod(Objects.hash(seed, userKey), 100);
            return bucket < grayPercent;
        }
        return true;
    }

    /** Ant 风格：** 跨路径段，* 单段内任意字符 */
    static boolean antMatch(String pattern, String route) {
        if (pattern == null) {
            return false;
        }
        if ("**".equals(pattern) || "*".equals(pattern)) {
            return true;
        }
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
        return Pattern.matches(regex.toString(), route);
    }

    static List<String> cleanStrings(List<String> values) {
        List<String> out = new ArrayList<>();
        if (values == null) {
            return out;
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                out.add(v.trim());
            }
        }
        return out;
    }

    private static boolean isEmpty(List<?> list) {
        return list == null || list.isEmpty();
    }
}
