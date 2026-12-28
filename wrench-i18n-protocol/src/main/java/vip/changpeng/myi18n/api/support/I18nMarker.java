package vip.changpeng.myi18n.api.support;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 使用侧轻量标记构造器：统一生成 $i18n{namespace.module.name; arg=value}，避免手写拼接错误。
 */
public final class I18nMarker {

    private I18nMarker() {
    }

    public static String key(String namespace, String module, String name) {
        return "$i18n{" + fullKey(namespace, module, name) + "}";
    }

    public static String key(String fullKey) {
        return "$i18n{" + requireKey(fullKey) + "}";
    }

    public static Builder of(String namespace, String module, String name) {
        return new Builder(fullKey(namespace, module, name));
    }

    public static Builder of(String fullKey) {
        return new Builder(requireKey(fullKey));
    }

    private static String fullKey(String namespace, String module, String name) {
        return requirePart(namespace, "namespace") + "." + requirePart(module, "module")
                + "." + requirePart(name, "name");
    }

    private static String requireKey(String fullKey) {
        if (fullKey == null || fullKey.isBlank()) {
            throw new IllegalArgumentException("fullKey is required");
        }
        String trimmed = fullKey.trim();
        String[] parts = trimmed.split("\\.", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("fullKey must be namespace.module.name: " + fullKey);
        }
        for (String part : parts) {
            requirePart(part, "key segment");
        }
        return trimmed;
    }

    private static String requirePart(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value.trim();
    }

    public static final class Builder {
        private final String fullKey;
        private final Map<String, String> args = new LinkedHashMap<>();

        private Builder(String fullKey) {
            this.fullKey = fullKey;
        }

        public Builder arg(String name, Object value) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("arg name is required");
            }
            if (value == null) {
                throw new IllegalArgumentException("arg value is required: " + name);
            }
            args.put(name.trim(), literal(value));
            return this;
        }

        public String build() {
            StringBuilder sb = new StringBuilder("$i18n{").append(fullKey);
            if (!args.isEmpty()) {
                sb.append("; ");
                boolean first = true;
                for (Map.Entry<String, String> e : args.entrySet()) {
                    if (!first) {
                        sb.append(", ");
                    }
                    sb.append(e.getKey()).append('=').append(e.getValue());
                    first = false;
                }
            }
            return sb.append('}').toString();
        }

        private static String literal(Object value) {
            if (value instanceof Number || value instanceof Boolean) {
                return String.valueOf(value);
            }
            String text = String.valueOf(value).replace("\\", "\\\\").replace("\"", "\\\"");
            return "\"" + text + "\"";
        }
    }
}
