package vip.changpeng.myi18n.domain.shared.model.valobj;

import java.util.Locale;

/**
 * 轻量 CLDR 复数类别选择（无第三方依赖）。覆盖常见语言，其余语言回退到 one/other。
 * 小数在多数语言下落入 other，符合 ICU MessageFormat 的常见预期。
 */
final class PluralRules {

    private PluralRules() {
    }

    /** 基数词类别：zero / one / two / few / many / other */
    static String category(Number number, String language) {
        if (number == null) {
            return "other";
        }
        double d = number.doubleValue();
        boolean integer = isInteger(d);
        long i = (long) d;
        String lang = language == null ? "" : language.toLowerCase(Locale.ROOT);

        switch (lang) {
            case "zh", "ja", "ko", "vi", "th", "id", "ms", "my", "km", "lo", "yue", "jv", "su":
                return "other";
            case "fr", "pt":
                return integer && (i == 0 || i == 1) ? "one" : "other";
            case "hi", "bn", "gu", "kn", "mr", "ta", "te", "ur":
                return integer && i <= 1 ? "one" : "other";
            case "he":
                if (!integer) {
                    return "other";
                }
                if (i == 1) {
                    return "one";
                }
                if (i == 2) {
                    return "two";
                }
                return i != 0 && i % 10 == 0 ? "many" : "other";
            case "ar":
                if (!integer) {
                    return "other";
                }
                if (i == 0) {
                    return "zero";
                }
                if (i == 1) {
                    return "one";
                }
                if (i == 2) {
                    return "two";
                }
                long m100 = i % 100;
                if (m100 >= 3 && m100 <= 10) {
                    return "few";
                }
                return m100 >= 11 && m100 <= 99 ? "many" : "other";
            case "ru", "uk", "be":
                if (!integer) {
                    return "other";
                }
                return slavicCategory(i);
            case "pl":
                if (!integer) {
                    return "other";
                }
                if (i == 1) {
                    return "one";
                }
                long p10 = i % 10;
                long p100 = i % 100;
                if (p10 >= 2 && p10 <= 4 && !(p100 >= 12 && p100 <= 14)) {
                    return "few";
                }
                return "many";
            case "cs", "sk":
                if (!integer) {
                    return "many";
                }
                if (i == 1) {
                    return "one";
                }
                return i >= 2 && i <= 4 ? "few" : "other";
            default:
                return integer && Math.abs(i) == 1 ? "one" : "other";
        }
    }

    private static String slavicCategory(long i) {
        long m10 = i % 10;
        long m100 = i % 100;
        if (m10 == 1 && m100 != 11) {
            return "one";
        }
        if (m10 >= 2 && m10 <= 4 && !(m100 >= 12 && m100 <= 14)) {
            return "few";
        }
        if (m10 == 0 || (m10 >= 5 && m10 <= 9) || (m100 >= 11 && m100 <= 14)) {
            return "many";
        }
        return "other";
    }

    /** 序数词类别：主要覆盖英语（1st/2nd/3rd/4th），其他语言回退 other。 */
    static String ordinal(Number number, String language) {
        if (number == null) {
            return "other";
        }
        double d = number.doubleValue();
        if (!isInteger(d)) {
            return "other";
        }
        long i = (long) Math.abs(d);
        String lang = language == null ? "" : language.toLowerCase(Locale.ROOT);
        switch (lang) {
            case "en":
                long m10 = i % 10;
                long m100 = i % 100;
                if (m10 == 1 && m100 != 11) {
                    return "one";
                }
                if (m10 == 2 && m100 != 12) {
                    return "two";
                }
                if (m10 == 3 && m100 != 13) {
                    return "few";
                }
                return "other";
            case "fr":
                return i == 1 ? "one" : "other";
            default:
                return "other";
        }
    }

    private static boolean isInteger(double d) {
        return !Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d);
    }
}
