package game.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wlasny, bezzaleznosciowy parser i zapis JSON (RFC 8259) dla danych gry, zapisow i modow.
 * <p>
 * Zalozenia bezpieczenstwa (pliki zewnetrzne sa traktowane jako niezaufane): limit dlugosci wejscia,
 * limit zaglebienia, limit dlugosci napisu, brak NaN/Infinity, brak danych po koncu dokumentu.
 * Typy wyniku: {@code Map<String,Object>} (LinkedHashMap - zachowuje kolejnosc), {@code List<Object>},
 * {@code String}, {@code Double}, {@code Boolean}, {@code null}.
 */
public final class Json {
    private Json() {}

    public static final int MAX_DEPTH = 48;
    public static final int MAX_CHARS = 16 * 1024 * 1024;
    public static final int MAX_STRING = 1 << 20;

    public static final class JsonException extends RuntimeException {
        public JsonException(String msg) { super(msg); }
    }

    // ------------------------------------------------------------------ parser

    public static Object parse(String text) {
        if (text == null) throw new JsonException("pusty dokument");
        if (text.length() > MAX_CHARS) throw new JsonException("dokument za duzy (" + text.length() + " znakow)");
        Parser p = new Parser(text);
        p.skip();
        Object v = p.value(0);
        p.skip();
        if (p.i < text.length()) throw p.err("nadmiarowe dane po koncu dokumentu");
        return v;
    }

    /** Parsuje dokument, ktory musi byc obiektem. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object o = parse(text);
        if (!(o instanceof Map)) throw new JsonException("oczekiwano obiektu JSON {...}");
        return (Map<String, Object>) o;
    }

    private static final class Parser {
        final String s;
        int i;

        Parser(String s) {
            this.s = s.startsWith("﻿") ? s.substring(1) : s;
        }

        JsonException err(String m) {
            int line = 1, col = 1;
            for (int k = 0; k < Math.min(i, s.length()); k++) {
                if (s.charAt(k) == '\n') { line++; col = 1; } else col++;
            }
            return new JsonException(m + " (linia " + line + ", kolumna " + col + ")");
        }

        void skip() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
                else break;
            }
        }

        Object value(int depth) {
            if (depth > MAX_DEPTH) throw err("zbyt gleboko zagniezdzony JSON");
            if (i >= s.length()) throw err("nieoczekiwany koniec dokumentu");
            char c = s.charAt(i);
            switch (c) {
                case '{': return object(depth);
                case '[': return array(depth);
                case '"': return string();
                case 't': lit("true"); return Boolean.TRUE;
                case 'f': lit("false"); return Boolean.FALSE;
                case 'n': lit("null"); return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) return number();
                    throw err("nieoczekiwany znak '" + c + "'");
            }
        }

        void lit(String w) {
            if (!s.startsWith(w, i)) throw err("oczekiwano '" + w + "'");
            i += w.length();
        }

        Map<String, Object> object(int depth) {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            skip();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                skip();
                if (i >= s.length() || s.charAt(i) != '"') throw err("oczekiwano nazwy pola");
                String k = string();
                skip();
                if (i >= s.length() || s.charAt(i) != ':') throw err("oczekiwano ':'");
                i++;
                skip();
                if (m.containsKey(k)) throw err("zduplikowane pole \"" + k + "\"");
                m.put(k, value(depth + 1));
                skip();
                if (i >= s.length()) throw err("nieoczekiwany koniec obiektu");
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') { i--; throw err("oczekiwano ',' lub '}'"); }
            }
        }

        List<Object> array(int depth) {
            List<Object> l = new ArrayList<>();
            i++;
            skip();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (true) {
                skip();
                l.add(value(depth + 1));
                skip();
                if (i >= s.length()) throw err("nieoczekiwany koniec tablicy");
                char c = s.charAt(i++);
                if (c == ']') return l;
                if (c != ',') { i--; throw err("oczekiwano ',' lub ']'"); }
            }
        }

        String string() {
            i++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw err("niezamkniety napis");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c < 0x20) { i--; throw err("znak sterujacy w napisie"); }
                if (c == '\\') {
                    if (i >= s.length()) throw err("niezamkniety napis");
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u': {
                            if (i + 4 > s.length()) throw err("niepelna sekwencja \\u");
                            try { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                            catch (NumberFormatException ex) { throw err("zla sekwencja \\u"); }
                            i += 4;
                            break;
                        }
                        default: i--; throw err("zla sekwencja ucieczki \\" + e);
                    }
                } else sb.append(c);
                if (sb.length() > MAX_STRING) throw err("napis za dlugi");
            }
        }

        Double number() {
            int st = i;
            if (s.charAt(i) == '-') i++;
            if (i >= s.length()) throw err("zla liczba");
            if (s.charAt(i) == '0') i++;
            else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') { while (i < s.length() && Character.isDigit(s.charAt(i))) i++; }
            else throw err("zla liczba");
            if (i < s.length() && s.charAt(i) == '.') {
                i++;
                int d = i;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                if (d == i) throw err("zla liczba");
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                int d = i;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                if (d == i) throw err("zla liczba");
            }
            double v;
            try { v = Double.parseDouble(s.substring(st, i)); } catch (NumberFormatException e) { throw err("zla liczba"); }
            if (Double.isNaN(v) || Double.isInfinite(v)) throw err("liczba poza zakresem");
            return v;
        }
    }

    // ------------------------------------------------------------------ zapis

    /** Czytelny zapis (wciecie 2 spacje). NaN/Infinity zglaszaja wyjatek - nigdy nie trafiaja do plikow. */
    public static String write(Object v) {
        StringBuilder sb = new StringBuilder(256);
        write(sb, v, 0);
        sb.append('\n');
        return sb.toString();
    }

    private static void indent(StringBuilder sb, int n) {
        for (int k = 0; k < n; k++) sb.append("  ");
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder sb, Object v, int lvl) {
        if (lvl > MAX_DEPTH) throw new JsonException("zbyt gleboko zagniezdzone dane");
        if (v == null) sb.append("null");
        else if (v instanceof String) quote(sb, (String) v);
        else if (v instanceof Boolean) sb.append(v);
        else if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new JsonException("NaN/Infinity nie moze byc zapisane");
            if (v instanceof Double || v instanceof Float) {
                if (d == Math.rint(d) && Math.abs(d) < 1e15) sb.append((long) d);
                else sb.append(v instanceof Float ? Float.toString((Float) v) : Double.toString(d));
            } else sb.append(((Number) v).longValue());
        } else if (v instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) v;
            if (m.isEmpty()) { sb.append("{}"); return; }
            sb.append("{\n");
            int n = 0;
            for (Map.Entry<String, Object> e : m.entrySet()) {
                indent(sb, lvl + 1);
                quote(sb, e.getKey());
                sb.append(": ");
                write(sb, e.getValue(), lvl + 1);
                if (++n < m.size()) sb.append(',');
                sb.append('\n');
            }
            indent(sb, lvl);
            sb.append('}');
        } else if (v instanceof List) {
            List<Object> l = (List<Object>) v;
            if (l.isEmpty()) { sb.append("[]"); return; }
            boolean simple = true;
            for (Object o : l) if (o instanceof Map || o instanceof List) { simple = false; break; }
            if (simple && l.size() <= 8) {
                sb.append('[');
                for (int k = 0; k < l.size(); k++) { if (k > 0) sb.append(", "); write(sb, l.get(k), lvl + 1); }
                sb.append(']');
                return;
            }
            sb.append("[\n");
            for (int k = 0; k < l.size(); k++) {
                indent(sb, lvl + 1);
                write(sb, l.get(k), lvl + 1);
                if (k < l.size() - 1) sb.append(',');
                sb.append('\n');
            }
            indent(sb, lvl);
            sb.append(']');
        } else throw new JsonException("nieobslugiwany typ: " + v.getClass().getName());
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------ dostep do pol (z walidacja typow)

    /** Odczyt pol obiektu JSON z domyslnymi wartosciami; zle typy daja wartosc domyslna. */
    public static final class Obj {
        public final Map<String, Object> m;

        @SuppressWarnings("unchecked")
        public Obj(Object o) { m = o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>(); }

        public boolean has(String k) { return m.containsKey(k) && m.get(k) != null; }
        public Object raw(String k) { return m.get(k); }
        public String str(String k, String def) { Object v = m.get(k); return v instanceof String ? (String) v : def; }
        public double num(String k, double def) {
            Object v = m.get(k);
            if (!(v instanceof Number)) return def;
            double d = ((Number) v).doubleValue();
            return Double.isNaN(d) || Double.isInfinite(d) ? def : d;
        }
        public float flt(String k, float def) { return (float) num(k, def); }
        public int integer(String k, int def) {
            double d = num(k, def);
            return d > Integer.MAX_VALUE ? Integer.MAX_VALUE : d < Integer.MIN_VALUE ? Integer.MIN_VALUE : (int) Math.round(d);
        }
        public long lng(String k, long def) {
            Object v = m.get(k);
            return v instanceof Number ? ((Number) v).longValue() : def;
        }
        public boolean bool(String k, boolean def) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : def; }
        public Obj obj(String k) { return new Obj(m.get(k)); }
        @SuppressWarnings("unchecked")
        public List<Object> list(String k) { Object v = m.get(k); return v instanceof List ? (List<Object>) v : new ArrayList<>(); }
    }

    /** Nazwa typu JSON wartosci (do komunikatow walidacji): obiekt, tablica, tekst, liczba, boolean, null. */
    public static String typeName(Object v) {
        if (v == null) return "null";
        if (v instanceof Map) return "obiekt";
        if (v instanceof List) return "tablica";
        if (v instanceof String) return "tekst";
        if (v instanceof Number) return "liczba";
        if (v instanceof Boolean) return "boolean";
        return v.getClass().getSimpleName();
    }

    /** Wartosc do komunikatu: liczby calkowite bez ".0", teksty w cudzyslowie. */
    public static String text(Object v) {
        if (v instanceof Number && isInt(v)) return Long.toString(((Number) v).longValue());
        if (v instanceof String) return "\"" + v + "\"";
        return String.valueOf(v);
    }

    /** True, gdy wartosc jest liczba calkowita (np. 1 albo 1.0) miesczaca sie w int. */
    public static boolean isInt(Object v) {
        if (!(v instanceof Number)) return false;
        double d = ((Number) v).doubleValue();
        return !Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d) && d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE;
    }

    /** Buduje obiekt z par klucz, wartosc, klucz, wartosc... */
    public static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int k = 0; k + 1 < kv.length; k += 2) m.put((String) kv[k], kv[k + 1]);
        return m;
    }
}
