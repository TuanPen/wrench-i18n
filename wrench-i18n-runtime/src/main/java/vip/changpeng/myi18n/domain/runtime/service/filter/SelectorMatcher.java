package vip.changpeng.myi18n.domain.runtime.service.filter;

import java.util.ArrayList;
import java.util.List;

/**
 * 字段选择器匹配：点分路径；* 匹配单段，** 匹配剩余段；支持 items[*].x / items[].x / items[0].x。
 */
final class SelectorMatcher {

    private SelectorMatcher() {
    }

    static boolean matches(String selector, String path) {
        if (selector == null || selector.isBlank() || path == null) {
            return false;
        }
        List<String> sel = tokenize(selector);
        List<String> p = tokenize(path);
        return match(sel, 0, p, 0);
    }

    private static boolean match(List<String> sel, int si, List<String> path, int pi) {
        while (si < sel.size() && pi < path.size()) {
            String s = sel.get(si);
            if ("**".equals(s)) {
                if (si == sel.size() - 1) {
                    return true;
                }
                for (int skip = pi; skip <= path.size(); skip++) {
                    if (match(sel, si + 1, path, skip)) {
                        return true;
                    }
                }
                return false;
            }
            if (!"*".equals(s) && !s.equals(path.get(pi))) {
                return false;
            }
            si++;
            pi++;
        }
        return si == sel.size() && pi == path.size();
    }

    private static List<String> tokenize(String raw) {
        String normalized = raw.trim()
                .replace("[]", ".*")
                .replace("[*]", ".*")
                .replaceAll("\\[(\\d+)]", ".$1")
                .replaceAll("^\\.+", "");
        List<String> tokens = new ArrayList<>();
        for (String part : normalized.split("\\.")) {
            if (!part.isEmpty()) {
                tokens.add(part.trim());
            }
        }
        return tokens;
    }
}
