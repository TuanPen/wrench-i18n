package vip.changpeng.myi18n.domain.runtime.service.locale;

import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 语言协商：显式参数 > 用户偏好 > cookie > Accept-Language > 旧 language 头 > 路由默认 > 全局默认。
 * 兼容旧代码别名（CN/US/GB 等）并归一到注册语言；未知语言回落到默认语言。
 */
@Service
public class LocaleResolveServiceImpl implements ILocaleResolveService {

    private static final Map<String, String> LEGACY_ALIASES = Map.ofEntries(
            Map.entry("CN", "zh-CN"), Map.entry("US", "en-US"), Map.entry("GB", "en-GB"),
            Map.entry("UK", "en-GB"), Map.entry("JP", "ja-JP"), Map.entry("KR", "ko-KR"),
            Map.entry("TW", "zh-TW"), Map.entry("HK", "zh-HK"), Map.entry("FR", "fr-FR"),
            Map.entry("DE", "de-DE"), Map.entry("ES", "es-ES"), Map.entry("BR", "pt-BR"),
            Map.entry("PT", "pt-PT"), Map.entry("RU", "ru-RU"), Map.entry("IT", "it-IT"),
            Map.entry("SA", "ar-SA"), Map.entry("AE", "ar-AE")
    );

    private static final Set<String> RTL_LANGUAGES = Set.of("ar", "he", "iw", "fa", "ur", "yi", "ps", "sd", "ug");

    @Override
    public LocaleContextVO resolve(TransformCommandEntity command, CompiledSnapshotAggregate snapshot) {
        Set<String> enabled = snapshot == null ? Set.of() : snapshot.getLocales();
        String fallbackDefault = firstNonBlank(
                snapshot == null ? null : snapshot.getDefaultLocale(),
                command == null ? null : command.getGlobalDefaultLocale(),
                "zh-CN");

        List<String> candidates = new ArrayList<>();
        if (command != null) {
            addIfPresent(candidates, command.getExplicitLocale());
            addIfPresent(candidates, command.getUserLocale());
            addIfPresent(candidates, command.getCookieLocale());
            candidates.addAll(parseAcceptLanguage(command.getAcceptLanguage()));
            addIfPresent(candidates, command.getLegacyLanguage());
            addIfPresent(candidates, command.getRouteDefaultLocale());
        }
        addIfPresent(candidates, command == null ? null : command.getGlobalDefaultLocale());
        addIfPresent(candidates, fallbackDefault);

        String requested = candidates.isEmpty() ? "" : candidates.get(0);
        String resolved = fallbackDefault;
        for (String candidate : candidates) {
            String matched = matchAgainst(candidate, enabled);
            if (matched != null) {
                resolved = matched;
                break;
            }
        }
        if (resolved == null || resolved.isBlank()) {
            resolved = normalizeTag(requested);
            if (resolved == null) {
                resolved = "zh-CN";
            }
        }
        List<String> chain = buildLookupChain(resolved, enabled, fallbackDefault);
        return LocaleContextVO.builder()
                .requested(requested)
                .resolved(resolved)
                .chain(chain)
                .direction(directionOf(resolved))
                .build();
    }

    /** 把一个候选标签匹配到注册语言，匹配不到返回 null */
    private String matchAgainst(String raw, Set<String> enabled) {
        String normalized = normalizeTag(raw);
        if (normalized == null) {
            return null;
        }
        if (enabled.isEmpty()) {
            return normalized;
        }
        LocaleTagVO tag;
        try {
            tag = LocaleTagVO.parse(normalized);
        } catch (RuntimeException e) {
            return null;
        }
        for (LocaleTagVO step : tag.fallbackChain()) {
            if (enabled.contains(step.getTag())) {
                return step.getTag();
            }
            // 仅剩语言时选任一注册的该语言变体
            if (step.getTag().equals(step.getLanguage())) {
                for (String candidate : enabled) {
                    try {
                        if (LocaleTagVO.parse(candidate).getLanguage().equals(step.getLanguage())) {
                            return candidate;
                        }
                    } catch (RuntimeException ignored) {
                        // 跳过非法注册项
                    }
                }
            }
        }
        return null;
    }

    private List<String> buildLookupChain(String resolved, Set<String> enabled, String defaultLocale) {
        Set<String> chain = new LinkedHashSet<>();
        if (resolved != null) {
            chain.add(resolved);
        }
        if (!enabled.isEmpty()) {
            try {
                LocaleTagVO tag = LocaleTagVO.parse(resolved);
                for (LocaleTagVO step : tag.fallbackChain()) {
                    if (enabled.contains(step.getTag())) {
                        chain.add(step.getTag());
                    }
                    if (step.getTag().equals(step.getLanguage())) {
                        for (String candidate : enabled) {
                            try {
                                if (LocaleTagVO.parse(candidate).getLanguage().equals(step.getLanguage())) {
                                    chain.add(candidate);
                                }
                            } catch (RuntimeException ignored) {
                                // 跳过非法注册项
                            }
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // resolved 非法时仅保留默认语言
            }
        }
        if (defaultLocale != null && !defaultLocale.isBlank()) {
            chain.add(defaultLocale);
        }
        return List.copyOf(chain);
    }

    private String normalizeTag(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        String upper = value.toUpperCase(Locale.ROOT);
        if (LEGACY_ALIASES.containsKey(upper)) {
            return LEGACY_ALIASES.get(upper);
        }
        try {
            return LocaleTagVO.parse(value).getTag();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private List<String> parseAcceptLanguage(String header) {
        List<String> tags = new ArrayList<>();
        if (header == null || header.isBlank()) {
            return tags;
        }
        List<String[]> weighted = new ArrayList<>();
        for (String part : header.split(",")) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            String[] pieces = token.split(";");
            String tag = pieces[0].trim();
            double q = 1.0;
            for (int i = 1; i < pieces.length; i++) {
                String param = pieces[i].trim();
                if (param.startsWith("q=")) {
                    try {
                        q = Double.parseDouble(param.substring(2).trim());
                    } catch (NumberFormatException e) {
                        q = 0;
                    }
                }
            }
            if (q > 0 && !tag.isEmpty() && !"*".equals(tag)) {
                weighted.add(new String[]{tag, String.valueOf(q)});
            }
        }
        weighted.sort(Comparator.comparingDouble((String[] a) -> Double.parseDouble(a[1])).reversed());
        for (String[] item : weighted) {
            tags.add(item[0]);
        }
        return tags;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private static void addIfPresent(List<String> list, String value) {
        if (value != null && !value.isBlank()) {
            list.add(value.trim());
        }
    }

    private static String directionOf(String localeTag) {
        try {
            String language = LocaleTagVO.parse(localeTag).getLanguage();
            return RTL_LANGUAGES.contains(language) ? "rtl" : "ltr";
        } catch (RuntimeException e) {
            return "ltr";
        }
    }
}
