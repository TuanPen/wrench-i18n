package vip.changpeng.myi18n.domain.runtime.service.format;

import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

/**
 * 字段格式化：日期/时间/数字按目标语言输出。
 */
@Service
public class FormatServiceImpl implements IFormatService {

    @Override
    public String format(String value, String formatKey, String timezone, LocaleTagVO locale) {
        if (value == null || formatKey == null || formatKey.isBlank()) {
            return value;
        }
        int dot = formatKey.indexOf('.');
        String type = (dot < 0 ? formatKey : formatKey.substring(0, dot)).trim().toLowerCase(Locale.ROOT);
        String style = dot < 0 ? "" : formatKey.substring(dot + 1).trim();
        Locale jdkLocale = locale.toLocale();
        return switch (type) {
            case "date" -> formatDate(value, timezone, jdkLocale, style, false);
            case "time" -> formatDate(value, timezone, jdkLocale, style, true);
            case "number" -> formatNumber(value, jdkLocale, style);
            default -> throw new IllegalArgumentException("unsupported format key: " + formatKey);
        };
    }

    private String formatDate(String value, String timezone, Locale locale, String style, boolean time) {
        Object temporal = parseTemporal(value);
        ZoneId zone = zoneOf(timezone);
        DateTimeFormatter formatter = formatter(style, locale, time);
        if (temporal instanceof Instant instant) {
            return formatter.format(instant.atZone(zone == null ? ZoneId.systemDefault() : zone));
        }
        if (temporal instanceof OffsetDateTime odt) {
            return formatter.format(zone == null ? odt : odt.atZoneSameInstant(zone));
        }
        if (temporal instanceof ZonedDateTime zdt) {
            return formatter.format(zone == null ? zdt : zdt.withZoneSameInstant(zone));
        }
        if (temporal instanceof LocalDateTime ldt) {
            return formatter.format(ldt);
        }
        if (temporal instanceof LocalDate ld) {
            return formatter.format(ld);
        }
        if (temporal instanceof LocalTime lt) {
            return formatter.format(lt);
        }
        throw new IllegalArgumentException("unsupported temporal value: " + value);
    }

    private Object parseTemporal(String value) {
        String v = value.trim();
        try {
            return OffsetDateTime.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        try {
            return ZonedDateTime.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        try {
            return Instant.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        try {
            return LocalDateTime.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        try {
            return LocalDate.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        try {
            return LocalTime.parse(v);
        } catch (RuntimeException ignored) {
            // next
        }
        throw new IllegalArgumentException("unsupported date/time value: " + value);
    }

    private DateTimeFormatter formatter(String style, Locale locale, boolean time) {
        String key = style == null ? "" : style.trim().toLowerCase(Locale.ROOT);
        FormatStyle formatStyle = switch (key) {
            case "short" -> FormatStyle.SHORT;
            case "long" -> FormatStyle.LONG;
            case "full" -> FormatStyle.FULL;
            case "", "medium" -> FormatStyle.MEDIUM;
            default -> null;
        };
        if (formatStyle != null) {
            return (time ? DateTimeFormatter.ofLocalizedTime(formatStyle) : DateTimeFormatter.ofLocalizedDate(formatStyle))
                    .withLocale(locale);
        }
        return DateTimeFormatter.ofPattern(style.trim(), locale);
    }

    private String formatNumber(String value, Locale locale, String style) {
        BigDecimal number;
        try {
            number = new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a number: " + value);
        }
        String key = style == null ? "" : style.trim();
        String lower = key.toLowerCase(Locale.ROOT);
        NumberFormat format;
        if (key.isEmpty() || "default".equals(lower)) {
            format = NumberFormat.getNumberInstance(locale);
        } else if ("integer".equals(lower)) {
            format = NumberFormat.getIntegerInstance(locale);
        } else if ("percent".equals(lower)) {
            format = NumberFormat.getPercentInstance(locale);
        } else if ("currency".equals(lower)) {
            format = NumberFormat.getCurrencyInstance(locale);
        } else {
            format = new DecimalFormat(key, DecimalFormatSymbols.getInstance(locale));
        }
        return format.format(number);
    }

    private ZoneId zoneOf(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return null;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid timezone: " + timezone);
        }
    }
}
