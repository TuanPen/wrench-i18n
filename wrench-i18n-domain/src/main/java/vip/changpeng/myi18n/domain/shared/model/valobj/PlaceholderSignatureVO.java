package vip.changpeng.myi18n.domain.shared.model.valobj;

import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 模板占位符签名：参数名 -> 参数种类。用于同一 key 跨语言译文的一致性校验。
 */
@Getter
@EqualsAndHashCode
public final class PlaceholderSignatureVO {

    private static final PlaceholderSignatureVO EMPTY = new PlaceholderSignatureVO(Collections.emptyMap());

    /** 按参数名排序的不可变 Map */
    private final Map<String, PlaceholderKindEnumVO> args;

    private PlaceholderSignatureVO(Map<String, PlaceholderKindEnumVO> args) {
        this.args = Collections.unmodifiableMap(new TreeMap<>(args));
    }

    public static PlaceholderSignatureVO of(Map<String, PlaceholderKindEnumVO> args) {
        if (args == null || args.isEmpty()) {
            return EMPTY;
        }
        return new PlaceholderSignatureVO(new LinkedHashMap<>(args));
    }

    public static PlaceholderSignatureVO empty() {
        return EMPTY;
    }

    public boolean isEmpty() {
        return args.isEmpty();
    }

    public boolean contains(String argName) {
        return args.containsKey(argName);
    }

    public Set<String> argNames() {
        return args.keySet();
    }

    public int size() {
        return args.size();
    }

    /** 编码为 n:NUMBER,g:SELECT 形式，用于持久化 */
    public String encode() {
        if (args.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, PlaceholderKindEnumVO> e : args.entrySet()) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(e.getKey()).append(':').append(e.getValue().name());
        }
        return sb.toString();
    }

    public static PlaceholderSignatureVO decode(String code) {
        if (code == null || code.isBlank()) {
            return EMPTY;
        }
        Map<String, PlaceholderKindEnumVO> map = new LinkedHashMap<>();
        for (String part : code.split(",")) {
            String item = part.trim();
            if (item.isEmpty()) {
                continue;
            }
            int idx = item.indexOf(':');
            if (idx <= 0) {
                throw new IllegalArgumentException("invalid placeholder signature: " + code);
            }
            map.put(item.substring(0, idx).trim(), PlaceholderKindEnumVO.valueOf(item.substring(idx + 1).trim()));
        }
        return of(map);
    }
}
