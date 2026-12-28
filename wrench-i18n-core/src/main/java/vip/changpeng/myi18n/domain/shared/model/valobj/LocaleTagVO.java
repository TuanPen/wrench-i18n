package vip.changpeng.myi18n.domain.shared.model.valobj;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 语言标签值对象（BCP 47 子集：language[-Script][-REGION]）。
 * <p>
 * 共享内核：catalog（语言注册校验）与 runtime（语言协商/回退）共用。
 * 规范化示例：{@code zh_CN -> zh-CN}、{@code zh-hant-tw -> zh-Hant-TW}、{@code es-419 -> es-419}。
 */
@Getter
@EqualsAndHashCode(of = "tag")
public final class LocaleTagVO {

    private static final Pattern LANGUAGE = Pattern.compile("[A-Za-z]{2,3}");
    private static final Pattern SCRIPT = Pattern.compile("[A-Za-z]{4}");
    private static final Pattern REGION = Pattern.compile("[A-Za-z]{2}|[0-9]{3}");

    /** 规范化后的标签，如 zh-Hant-TW / en-US */
    private final String tag;
    private final String language;
    /** 可为 null，如 Hant / Hans / Latn */
    private final String script;
    /** 可为 null，如 TW / US / 419 */
    private final String region;

    private LocaleTagVO(String language, String script, String region) {
        this.language = language;
        this.script = script;
        this.region = region;
        StringBuilder sb = new StringBuilder(language);
        if (script != null) {
            sb.append('-').append(script);
        }
        if (region != null) {
            sb.append('-').append(region);
        }
        this.tag = sb.toString();
    }

    /**
     * 解析并规范化语言标签。非法输入抛 {@link AppException}(INVALID_LOCALE_TAG)。
     */
    public static LocaleTagVO parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new AppException(ResponseCode.INVALID_LOCALE_TAG, "locale tag must not be blank");
        }
        String normalized = raw.trim().replace('_', '-');
        String[] parts = normalized.split("-", -1);
        if (parts.length == 0 || parts.length > 3) {
            throw new AppException(ResponseCode.INVALID_LOCALE_TAG, "unsupported locale tag: " + raw);
        }
        String language = parts[0];
        if (!LANGUAGE.matcher(language).matches()) {
            throw new AppException(ResponseCode.INVALID_LOCALE_TAG, "invalid language subtag: " + raw);
        }
        language = language.toLowerCase(Locale.ROOT);

        String script = null;
        String region = null;
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty()) {
                throw new AppException(ResponseCode.INVALID_LOCALE_TAG, "empty subtag: " + raw);
            }
            if (script == null && SCRIPT.matcher(part).matches()) {
                script = Character.toUpperCase(part.charAt(0)) + part.substring(1).toLowerCase(Locale.ROOT);
            } else if (region == null && REGION.matcher(part).matches()) {
                region = part.toUpperCase(Locale.ROOT);
            } else {
                throw new AppException(ResponseCode.INVALID_LOCALE_TAG, "unsupported subtag '" + part + "' in: " + raw);
            }
        }
        return new LocaleTagVO(language, script, region);
    }

    /**
     * 由已规范化的子标签构造；不合法时抛 {@link AppException}。
     */
    public static LocaleTagVO of(String language, String script, String region) {
        StringBuilder sb = new StringBuilder();
        if (language != null) {
            sb.append(language);
        }
        if (script != null && !script.isBlank()) {
            sb.append('-').append(script);
        }
        if (region != null && !region.isBlank()) {
            sb.append('-').append(region);
        }
        return parse(sb.toString());
    }

    /**
     * 通用回退链：精确 → 去地区 → 去文字 → 语言。
     * <p>
     * 例：zh-Hant-TW -> [zh-Hant-TW, zh-Hant, zh]；en-US -> [en-US, en]；es-419 -> [es-419, es]。
     * 注册表级别的变体映射（如 zh-TW -> zh-Hant、zh-CN -> zh-Hans）由 runtime 的语言注册索引处理。
     */
    public List<LocaleTagVO> fallbackChain() {
        List<LocaleTagVO> chain = new ArrayList<>(3);
        LocaleTagVO current = this;
        chain.add(current);
        if (current.region != null) {
            current = new LocaleTagVO(current.language, current.script, null);
            chain.add(current);
        }
        if (current.script != null) {
            current = new LocaleTagVO(current.language, null, null);
            chain.add(current);
        }
        return List.copyOf(chain);
    }

    public boolean isSameLanguage(LocaleTagVO other) {
        return other != null && this.language.equals(other.language);
    }

    /**
     * 转为 JDK Locale 供数字/日期格式化使用（不回写业务状态）。
     */
    public Locale toLocale() {
        return Locale.forLanguageTag(tag);
    }

    @Override
    public String toString() {
        return tag;
    }
}
