package ru.sortix.parkourbeat.decor.model;

import lombok.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Разбор SNBT (текстового NBT Minecraft) в обычные объекты Java.
 * <p>
 * Составной тег - {@code Map<String, Object>}, список и массивы ({@code [I;..]}) -
 * {@code List<Object>}, строка - {@code String}, число - {@code Number} (суффиксы
 * b s l f d учитываются), {@code true}/{@code false} - {@code Boolean}.
 * Без кавычек слово, которое не число и не логическое, остаётся строкой.
 */
public final class Snbt {
    private final String s;
    private int i;

    private Snbt(@NonNull String s) {
        this.s = s;
    }

    /** Значение целиком. */
    public static Object parse(@NonNull String text) {
        Snbt p = new Snbt(text);
        p.ws();
        Object value = p.value();
        p.ws();
        if (p.i < p.s.length()) throw p.error("лишние символы");
        return value;
    }

    /** Значение с начала строки; разбор останавливается после него. */
    public static Object parsePrefix(@NonNull String text, int from) {
        Snbt p = new Snbt(text);
        p.i = from;
        p.ws();
        return p.value();
    }

    private IllegalArgumentException error(String what) {
        int from = Math.max(0, this.i - 20);
        int to = Math.min(this.s.length(), this.i + 20);
        return new IllegalArgumentException("SNBT: " + what + " @" + this.i + ": ..." + this.s.substring(from, to) + "...");
    }

    private void ws() {
        while (this.i < this.s.length() && Character.isWhitespace(this.s.charAt(this.i))) this.i++;
    }

    private char peek() {
        if (this.i >= this.s.length()) throw this.error("конец текста");
        return this.s.charAt(this.i);
    }

    private void expect(char c) {
        this.ws();
        if (this.peek() != c) throw this.error("ожидался '" + c + "'");
        this.i++;
    }

    private Object value() {
        this.ws();
        char c = this.peek();
        if (c == '{') return this.compound();
        if (c == '[') return this.list();
        if (c == '"' || c == '\'') return this.quoted();
        return this.literal(this.unquoted());
    }

    private Map<String, Object> compound() {
        this.expect('{');
        Map<String, Object> out = new LinkedHashMap<>();
        this.ws();
        if (this.peek() == '}') {
            this.i++;
            return out;
        }
        while (true) {
            this.ws();
            char c = this.peek();
            String key = c == '"' || c == '\'' ? this.quoted() : this.unquoted();
            this.expect(':');
            out.put(key, this.value());
            this.ws();
            char next = this.peek();
            this.i++;
            if (next == '}') return out;
            if (next != ',') throw this.error("ожидалась ',' или '}'");
        }
    }

    private List<Object> list() {
        this.expect('[');
        List<Object> out = new ArrayList<>();
        this.ws();
        // массивы [I; ...], [B; ...], [L; ...]
        if (this.i + 1 < this.s.length() && this.s.charAt(this.i + 1) == ';'
            && "BIL".indexOf(Character.toUpperCase(this.s.charAt(this.i))) >= 0) {
            this.i += 2;
        }
        this.ws();
        if (this.peek() == ']') {
            this.i++;
            return out;
        }
        while (true) {
            out.add(this.value());
            this.ws();
            char next = this.peek();
            this.i++;
            if (next == ']') return out;
            if (next != ',') throw this.error("ожидалась ',' или ']'");
        }
    }

    private String quoted() {
        char quote = this.peek();
        this.i++;
        StringBuilder out = new StringBuilder();
        while (true) {
            char c = this.peek();
            this.i++;
            if (c == quote) return out.toString();
            if (c == '\\') {
                char e = this.peek();
                this.i++;
                switch (e) {
                    case 'n': out.append('\n'); break;
                    case 't': out.append('\t'); break;
                    case 'r': out.append('\r'); break;
                    case 'u': {
                        out.append((char) Integer.parseInt(this.s.substring(this.i, this.i + 4), 16));
                        this.i += 4;
                        break;
                    }
                    default: out.append(e); break;
                }
            } else {
                out.append(c);
            }
        }
    }

    private String unquoted() {
        int start = this.i;
        while (this.i < this.s.length()) {
            char c = this.s.charAt(this.i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == '+') {
                this.i++;
            } else {
                break;
            }
        }
        if (start == this.i) throw this.error("пустое значение");
        return this.s.substring(start, this.i);
    }

    private static Object literal(String word) {
        if (word.equals("true")) return Boolean.TRUE;
        if (word.equals("false")) return Boolean.FALSE;
        String body = word;
        char last = Character.toLowerCase(word.charAt(word.length() - 1));
        if (word.length() > 1 && "bslfd".indexOf(last) >= 0) body = word.substring(0, word.length() - 1);
        try {
            if (body.contains(".") || body.contains("e") || body.contains("E") || last == 'f' || last == 'd') {
                return Double.parseDouble(body);
            }
            return Long.parseLong(body);
        } catch (NumberFormatException e) {
            return word;
        }
    }

    // ================================================================ помощники для чтения

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : null;
    }

    public static double num(Object o, double def) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof Boolean) return (Boolean) o ? 1 : 0;
        return def;
    }

    public static String str(Object o, String def) {
        return o == null ? def : String.valueOf(o);
    }
}
