package code.filipesz.docshelper.services;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zamienia zapis LaTeX zwracany czasem przez model (np. "$6 \cdot 8$") na czytelny tekst Unicode ("6 · 8").
 */
final class MathTextNormalizer {

    private static final Map<String, String> SYMBOLS = new LinkedHashMap<>();
    static {
        SYMBOLS.put("\\cdot", "·");
        SYMBOLS.put("\\times", "×");
        SYMBOLS.put("\\div", "÷");
        SYMBOLS.put("\\pm", "±");
        SYMBOLS.put("\\mp", "∓");
        SYMBOLS.put("\\leq", "≤");
        SYMBOLS.put("\\geq", "≥");
        SYMBOLS.put("\\le", "≤");
        SYMBOLS.put("\\ge", "≥");
        SYMBOLS.put("\\neq", "≠");
        SYMBOLS.put("\\ne", "≠");
        SYMBOLS.put("\\approx", "≈");
        SYMBOLS.put("\\infty", "∞");
        SYMBOLS.put("\\pi", "π");
        SYMBOLS.put("\\alpha", "α");
        SYMBOLS.put("\\beta", "β");
        SYMBOLS.put("\\gamma", "γ");
        SYMBOLS.put("\\delta", "δ");
        SYMBOLS.put("\\Delta", "Δ");
        SYMBOLS.put("\\lambda", "λ");
        SYMBOLS.put("\\mu", "μ");
        SYMBOLS.put("\\sigma", "σ");
        SYMBOLS.put("\\theta", "θ");
        SYMBOLS.put("\\rightarrow", "→");
        SYMBOLS.put("\\to", "→");
        SYMBOLS.put("\\Rightarrow", "⇒");
        SYMBOLS.put("\\degree", "°");
        SYMBOLS.put("\\circ", "°");
        SYMBOLS.put("\\%", "%");
        SYMBOLS.put("\\,", " ");
        SYMBOLS.put("\\;", " ");
        SYMBOLS.put("\\quad", " ");
        SYMBOLS.put("\\left", "");
        SYMBOLS.put("\\right", "");
    }

    private static final Pattern FRAC = Pattern.compile("\\\\[dt]?frac\\{([^{}]*)\\}\\{([^{}]*)\\}");
    private static final Pattern SQRT = Pattern.compile("\\\\sqrt\\{([^{}]*)\\}");
    private static final Pattern TEXT = Pattern.compile("\\\\(?:text|mathrm|mathbf)\\{([^{}]*)\\}");
    private static final Pattern POWER = Pattern.compile("\\^\\{?([0-9n+\\-]{1,4})\\}?");
    private static final Pattern INDEX = Pattern.compile("_\\{?([0-9]{1,3})\\}?");
    private static final Pattern DELIMITERS = Pattern.compile("\\$\\$|\\$|\\\\\\(|\\\\\\)|\\\\\\[|\\\\\\]");
    private static final String SUP_FROM = "0123456789+-n";
    private static final String SUP_TO = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻ⁿ";
    private static final String SUB_TO = "₀₁₂₃₄₅₆₇₈₉";

    private MathTextNormalizer() {}

    static String normalize(String text) {
        if (text == null || (text.indexOf('\\') < 0 && text.indexOf('$') < 0)) {
            return text;
        }
        String result = text;
        result = replaceAll(FRAC, result, m -> "(" + m.group(1) + ")/(" + m.group(2) + ")");
        result = replaceAll(SQRT, result, m -> "√(" + m.group(1) + ")");
        result = replaceAll(TEXT, result, m -> m.group(1));
        for (Map.Entry<String, String> e : SYMBOLS.entrySet()) {
            result = result.replace(e.getKey(), e.getValue());
        }
        result = replaceAll(POWER, result, m -> map(m.group(1), SUP_TO));
        result = replaceAll(INDEX, result, m -> map(m.group(1), SUB_TO));
        result = DELIMITERS.matcher(result).replaceAll("");
        result = result.replaceAll("\\(([0-9a-zA-Z.]+)\\)/\\(([0-9a-zA-Z.]+)\\)", "$1/$2");
        result = result.replaceAll("√\\(([0-9a-zA-Z.]+)\\)", "√$1");
        return result.replaceAll("[ \\t]{2,}", " ");
    }

    private static String map(String value, String target) {
        StringBuilder out = new StringBuilder();
        for (char c : value.toCharArray()) {
            int idx = SUP_FROM.indexOf(c);
            out.append(idx >= 0 && idx < target.length() ? target.charAt(idx) : c);
        }
        return out.toString();
    }

    private static String replaceAll(Pattern pattern, String input, java.util.function.Function<Matcher, String> fn) {
        Matcher m = pattern.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(fn.apply(m)));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
