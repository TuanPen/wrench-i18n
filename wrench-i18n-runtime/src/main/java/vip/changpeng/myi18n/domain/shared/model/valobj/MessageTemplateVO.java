package vip.changpeng.myi18n.domain.shared.model.valobj;

import vip.changpeng.myi18n.domain.shared.exception.TemplateRenderException;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 消息模板值对象（共享内核）：解析 / 校验 / 线程安全渲染。
 *
 * <p>语法（ICU MessageFormat 子集）：
 * <pre>
 *   {name}                              文本参数
 *   {name, number}                      本地化数字
 *   {name, number, integer|percent|currency|&lt;DecimalFormat pattern&gt;}
 *   {name, date, short|medium|long|full|&lt;pattern&gt;}
 *   {name, time, short|medium|long|full|&lt;pattern&gt;}
 *   {name, plural, =0 {none} one {# item} other {# items}}
 *   {name, selectordinal, one {#st} two {#nd} few {#rd} other {#th}}
 *   {name, select, male {He} female {She} other {They}}
 * </pre>
 * 转义：{@code \{ } 输出字面 {@code \{}，{@code \}} 输出 {@code }}，{@code \\} 输出 {@code \}；不使用单引号转义。
 * 限制：模板长度 ≤ 1000，参数个数 ≤ 16，嵌套深度 ≤ 4；plural/select/selectordinal 必须含 {@code other} 分支。
 * 渲染产物不再参与任何解析/扫描（防止二次翻译）。
 */
public final class MessageTemplateVO {

    public static final int MAX_LENGTH = 1000;
    public static final int MAX_ARGUMENTS = 16;
    public static final int MAX_DEPTH = 4;

    private static final Set<String> PLURAL_CATEGORIES = Set.of("zero", "one", "two", "few", "many", "other");
    private static final Pattern ARG_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,31}");

    private final String raw;
    private final List<Node> nodes;
    private final PlaceholderSignatureVO signature;

    private MessageTemplateVO(String raw, List<Node> nodes, PlaceholderSignatureVO signature) {
        this.raw = raw;
        this.nodes = nodes;
        this.signature = signature;
    }

    /**
     * 解析模板；语法错误、超限抛 {@link IllegalArgumentException}。
     */
    public static MessageTemplateVO parse(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("template must not be null");
        }
        if (raw.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("template length " + raw.length() + " exceeds " + MAX_LENGTH);
        }
        Parser parser = new Parser(raw);
        List<Node> nodes = parser.parseMessage(false, 0);
        return new MessageTemplateVO(raw, List.copyOf(nodes), PlaceholderSignatureVO.of(parser.specs));
    }

    public String getRaw() {
        return raw;
    }

    public PlaceholderSignatureVO getSignature() {
        return signature;
    }

    public boolean isLiteral() {
        return signature.isEmpty();
    }

    /**
     * 渲染模板。缺参 / 类型不符 / 格式错误抛 {@link TemplateRenderException}，由调用方降级处理。
     */
    public String render(Map<String, ?> args, LocaleTagVO locale) {
        Objects.requireNonNull(locale, "locale must not be null");
        Map<String, ?> safeArgs = args == null ? Map.of() : args;
        StringBuilder out = new StringBuilder(raw.length() + 16);
        renderNodes(nodes, new Ctx(safeArgs, locale.toLocale(), null), out);
        return out.toString();
    }

    // ==================== 渲染 ====================

    private static void renderNodes(List<Node> nodes, Ctx ctx, StringBuilder out) {
        for (Node node : nodes) {
            if (node instanceof TextNode textNode) {
                String text = textNode.text();
                if (ctx.pound() != null && text.indexOf('#') >= 0) {
                    out.append(text.replace("#", formatPound(ctx.pound(), ctx.locale())));
                } else {
                    out.append(text);
                }
            } else {
                renderArgument((ArgNode) node, ctx, out);
            }
        }
    }

    private static void renderArgument(ArgNode arg, Ctx ctx, StringBuilder out) {
        boolean present = ctx.args().containsKey(arg.name()) && ctx.args().get(arg.name()) != null;
        Object value = ctx.args().get(arg.name());
        switch (arg.kind()) {
            case TEXT -> {
                requirePresent(arg, present, value);
                out.append(value);
            }
            case NUMBER -> {
                requirePresent(arg, present, value);
                if (!(value instanceof Number number)) {
                    throw typeMismatch(arg, "number", value);
                }
                out.append(formatNumber(number, arg.style(), ctx.locale()));
            }
            case DATE -> {
                requirePresent(arg, present, value);
                out.append(formatTemporal(arg, value, ctx.locale(), false));
            }
            case TIME -> {
                requirePresent(arg, present, value);
                out.append(formatTemporal(arg, value, ctx.locale(), true));
            }
            case PLURAL -> {
                if (!present) {
                    renderOption(arg, "other", ctx, out, null);
                    return;
                }
                if (!(value instanceof Number number)) {
                    throw typeMismatch(arg, "number (plural selector)", value);
                }
                String selector = selectPlural(arg, number, ctx.locale(), false);
                renderOption(arg, selector, ctx, out, number);
            }
            case SELECT_ORDINAL -> {
                if (!present) {
                    renderOption(arg, "other", ctx, out, null);
                    return;
                }
                if (!(value instanceof Number number)) {
                    throw typeMismatch(arg, "number (selectordinal selector)", value);
                }
                String selector = selectPlural(arg, number, ctx.locale(), true);
                renderOption(arg, selector, ctx, out, number);
            }
            case SELECT -> {
                String selector = present ? String.valueOf(value) : "other";
                Option option = findOption(arg, selector);
                if (option == null) {
                    option = findOption(arg, "other");
                }
                renderNodes(option.body(), new Ctx(ctx.args(), ctx.locale(), ctx.pound()), out);
            }
            default -> throw new IllegalStateException("unsupported placeholder kind: " + arg.kind());
        }
    }

    private static void requirePresent(ArgNode arg, boolean present, Object value) {
        if (!present) {
            throw new TemplateRenderException("missing argument: " + arg.name());
        }
    }

    private static TemplateRenderException typeMismatch(ArgNode arg, String expected, Object actual) {
        return new TemplateRenderException("argument '" + arg.name() + "' expects " + expected
                + " but was " + (actual == null ? "null" : actual.getClass().getSimpleName()));
    }

    private static void renderOption(ArgNode arg, String selector, Ctx ctx, StringBuilder out, Number pound) {
        Option option = findOption(arg, selector);
        if (option == null) {
            option = findOption(arg, "other");
        }
        renderNodes(option.body(), new Ctx(ctx.args(), ctx.locale(), pound), out);
    }

    private static Option findOption(ArgNode arg, String selector) {
        for (Option option : arg.options()) {
            if (option.selector().equals(selector)) {
                return option;
            }
        }
        return null;
    }

    private static String selectPlural(ArgNode arg, Number number, Locale locale, boolean ordinal) {
        BigDecimal n;
        try {
            n = new BigDecimal(number.toString());
        } catch (NumberFormatException e) {
            throw new TemplateRenderException("argument '" + arg.name() + "' is not a finite number", e);
        }
        for (Option option : arg.options()) {
            if (option.selector().startsWith("=")) {
                try {
                    if (n.compareTo(new BigDecimal(option.selector().substring(1))) == 0) {
                        return option.selector();
                    }
                } catch (NumberFormatException e) {
                    throw new TemplateRenderException("invalid exact selector: " + option.selector(), e);
                }
            }
        }
        String category = ordinal
                ? PluralRules.ordinal(number, locale.getLanguage())
                : PluralRules.category(number, locale.getLanguage());
        return findOption(arg, category) != null ? category : "other";
    }

    private static String formatPound(Number number, Locale locale) {
        return NumberFormat.getNumberInstance(locale).format(number);
    }

    private static String formatNumber(Number number, String style, Locale locale) {
        try {
            if (style == null || style.isEmpty()) {
                return NumberFormat.getNumberInstance(locale).format(number);
            }
            return switch (style) {
                case "integer" -> NumberFormat.getIntegerInstance(locale).format(number);
                case "percent" -> NumberFormat.getPercentInstance(locale).format(number);
                case "currency" -> NumberFormat.getCurrencyInstance(locale).format(number);
                default -> new DecimalFormat(style, DecimalFormatSymbols.getInstance(locale)).format(number);
            };
        } catch (IllegalArgumentException e) {
            throw new TemplateRenderException("number format failed for style '" + style + "': " + e.getMessage(), e);
        }
    }

    private static String formatTemporal(ArgNode arg, Object value, Locale locale, boolean time) {
        TemporalAccessor temporal = toTemporalAccessor(arg, value);
        String style = arg.style();
        try {
            DateTimeFormatter formatter;
            if (style == null || style.isEmpty()) {
                formatter = localized(time, FormatStyle.MEDIUM, locale);
            } else {
                formatter = switch (style.toLowerCase(Locale.ROOT)) {
                    case "short" -> localized(time, FormatStyle.SHORT, locale);
                    case "medium" -> localized(time, FormatStyle.MEDIUM, locale);
                    case "long" -> localized(time, FormatStyle.LONG, locale);
                    case "full" -> localized(time, FormatStyle.FULL, locale);
                    default -> DateTimeFormatter.ofPattern(style, locale);
                };
            }
            return formatter.format(temporal);
        } catch (RuntimeException e) {
            if (e instanceof TemplateRenderException tre) {
                throw tre;
            }
            throw new TemplateRenderException("argument '" + arg.name() + "' date/time formatting failed: " + e.getMessage(), e);
        }
    }

    private static DateTimeFormatter localized(boolean time, FormatStyle style, Locale locale) {
        return (time ? DateTimeFormatter.ofLocalizedTime(style) : DateTimeFormatter.ofLocalizedDate(style)).withLocale(locale);
    }

    private static TemporalAccessor toTemporalAccessor(ArgNode arg, Object value) {
        if (value instanceof TemporalAccessor temporal) {
            return temporal;
        }
        if (value instanceof Date date) {
            return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault());
        }
        throw typeMismatch(arg, "date/time", value);
    }

    private record Ctx(Map<String, ?> args, Locale locale, Number pound) {
    }

    private sealed interface Node permits TextNode, ArgNode {
    }

    private record TextNode(String text) implements Node {
    }

    private record ArgNode(String name, PlaceholderKindEnumVO kind, String style, List<Option> options) implements Node {
    }

    private record Option(String selector, List<Node> body) {
    }

    // ==================== 解析 ====================

    private static final class Parser {

        private final String src;
        private int pos;
        private final Map<String, PlaceholderKindEnumVO> specs = new LinkedHashMap<>();

        private Parser(String src) {
            this.src = src;
        }

        /**
         * @param insideOption true 表示解析某个 plural/select 选项的 body（遇到 '}' 停止且不消费）
         */
        private List<Node> parseMessage(boolean insideOption, int depth) {
            List<Node> nodes = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == '\\') {
                    pos++;
                    if (pos >= src.length()) {
                        throw error("dangling escape character");
                    }
                    text.append(src.charAt(pos++));
                } else if (c == '{') {
                    if (!text.isEmpty()) {
                        nodes.add(new TextNode(text.toString()));
                        text.setLength(0);
                    }
                    nodes.add(parseArgument(depth));
                } else if (c == '}') {
                    if (!insideOption) {
                        throw error("unexpected '}'");
                    }
                    if (!text.isEmpty()) {
                        nodes.add(new TextNode(text.toString()));
                    }
                    return nodes;
                } else {
                    text.append(c);
                    pos++;
                }
            }
            if (insideOption) {
                throw error("missing '}'");
            }
            if (!text.isEmpty()) {
                nodes.add(new TextNode(text.toString()));
            }
            return nodes;
        }

        private ArgNode parseArgument(int depth) {
            pos++; // consume '{'
            String name = readUntil(",}").trim();
            if (!ARG_NAME.matcher(name).matches()) {
                throw error("invalid argument name '" + name + "'");
            }
            if (pos >= src.length()) {
                throw error("unclosed argument '" + name + "'");
            }
            char c = src.charAt(pos);
            if (c == '}') {
                pos++;
                register(name, PlaceholderKindEnumVO.TEXT);
                return new ArgNode(name, PlaceholderKindEnumVO.TEXT, null, List.of());
            }
            if (c != ',') {
                throw error("unexpected character '" + c + "' in argument '" + name + "'");
            }
            pos++; // consume ','
            String typeToken = readUntil(",}").trim().toLowerCase(Locale.ROOT);
            PlaceholderKindEnumVO kind = switch (typeToken) {
                case "number" -> PlaceholderKindEnumVO.NUMBER;
                case "date" -> PlaceholderKindEnumVO.DATE;
                case "time" -> PlaceholderKindEnumVO.TIME;
                case "plural" -> PlaceholderKindEnumVO.PLURAL;
                case "select" -> PlaceholderKindEnumVO.SELECT;
                case "selectordinal" -> PlaceholderKindEnumVO.SELECT_ORDINAL;
                default -> throw error("unsupported argument type '" + typeToken + "'");
            };
            if (pos >= src.length()) {
                throw error("unclosed argument '" + name + "'");
            }
            c = src.charAt(pos);
            if (kind == PlaceholderKindEnumVO.NUMBER || kind == PlaceholderKindEnumVO.DATE || kind == PlaceholderKindEnumVO.TIME) {
                String style = null;
                if (c == ',') {
                    pos++;
                    int start = pos;
                    while (pos < src.length() && src.charAt(pos) != '}') {
                        if (src.charAt(pos) == '{') {
                            throw error("nested '{' is not allowed in style of argument '" + name + "'");
                        }
                        pos++;
                    }
                    if (pos >= src.length()) {
                        throw error("unclosed argument '" + name + "'");
                    }
                    style = src.substring(start, pos).trim();
                    if (style.isEmpty()) {
                        style = null;
                    }
                } else if (c != '}') {
                    throw error("unexpected character '" + c + "' in argument '" + name + "'");
                }
                pos++; // consume '}'
                register(name, kind);
                return new ArgNode(name, kind, style, List.of());
            }

            // plural / select / selectordinal
            if (c != ',') {
                throw error("missing options for argument '" + name + "'");
            }
            pos++; // consume ','
            if (depth + 1 > MAX_DEPTH) {
                throw error("nesting depth exceeds " + MAX_DEPTH + " at argument '" + name + "'");
            }
            List<Option> options = new ArrayList<>();
            Set<String> selectors = new LinkedHashSet<>();
            boolean hasOther = false;
            while (true) {
                skipWhitespace();
                if (pos >= src.length()) {
                    throw error("unclosed argument '" + name + "'");
                }
                if (src.charAt(pos) == '}') {
                    pos++;
                    break;
                }
                int start = pos;
                while (pos < src.length()) {
                    char ch = src.charAt(pos);
                    if (Character.isWhitespace(ch) || ch == '{' || ch == '}') {
                        break;
                    }
                    pos++;
                }
                String selector = src.substring(start, pos);
                if (selector.isEmpty()) {
                    throw error("missing selector in argument '" + name + "'");
                }
                validateSelector(kind, selector, name);
                skipWhitespace();
                if (pos >= src.length() || src.charAt(pos) != '{') {
                    throw error("expected '{' after selector '" + selector + "'");
                }
                pos++; // consume '{'
                List<Node> body = parseMessage(true, depth + 1);
                if (pos >= src.length() || src.charAt(pos) != '}') {
                    throw error("expected '}' closing option '" + selector + "'");
                }
                pos++; // consume '}'
                if (!selectors.add(selector)) {
                    throw error("duplicate selector '" + selector + "' in argument '" + name + "'");
                }
                if ("other".equals(selector)) {
                    hasOther = true;
                }
                options.add(new Option(selector, List.copyOf(body)));
            }
            if (options.isEmpty()) {
                throw error("argument '" + name + "' has no options");
            }
            if (!hasOther) {
                throw error("argument '" + name + "' requires an 'other' option");
            }
            register(name, kind);
            return new ArgNode(name, kind, null, List.copyOf(options));
        }

        private void validateSelector(PlaceholderKindEnumVO kind, String selector, String argName) {
            if (kind == PlaceholderKindEnumVO.SELECT) {
                return;
            }
            if (selector.startsWith("=")) {
                if (selector.length() < 2) {
                    throw error("invalid exact selector '" + selector + "' in argument '" + argName + "'");
                }
                try {
                    new BigDecimal(selector.substring(1));
                } catch (NumberFormatException e) {
                    throw error("invalid exact selector '" + selector + "' in argument '" + argName + "'");
                }
                return;
            }
            if (!PLURAL_CATEGORIES.contains(selector)) {
                throw error("unsupported plural selector '" + selector + "' in argument '" + argName + "'");
            }
        }

        private void register(String name, PlaceholderKindEnumVO kind) {
            PlaceholderKindEnumVO existing = specs.putIfAbsent(name, kind);
            if (existing != null && existing != kind) {
                throw error("argument '" + name + "' used with conflicting kinds: " + existing + " vs " + kind);
            }
            if (specs.size() > MAX_ARGUMENTS) {
                throw error("too many arguments (max " + MAX_ARGUMENTS + ")");
            }
        }

        private String readUntil(String stopChars) {
            int start = pos;
            while (pos < src.length() && stopChars.indexOf(src.charAt(pos)) < 0) {
                pos++;
            }
            return src.substring(start, pos);
        }

        private void skipWhitespace() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException("template error at index " + pos + ": " + message);
        }
    }
}
