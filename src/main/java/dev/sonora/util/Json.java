package dev.sonora.util;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

/** Tiny dependency-free JSON reader/writer plus a reflection mapper for public-field config beans. */
public final class Json {
    private Json() {}

    // ---------------------------------------------------------------- parse
    public static Object parse(String s) {
        Parser p = new Parser(s);
        p.ws();
        Object v = p.value(0);
        p.ws();
        if (p.i != s.length()) throw new IllegalArgumentException("Trailing data at " + p.i);
        return v;
    }

    private static final class Parser {
        final String s; int i;
        Parser(String s) { this.s = s; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        char peek() { if (i >= s.length()) throw new IllegalArgumentException("Unexpected end"); return s.charAt(i); }
        Object value(int depth) {
            if (depth > 64) throw new IllegalArgumentException("Too deep");
            char c = peek();
            switch (c) {
                case '{': return object(depth);
                case '[': return array(depth);
                case '"': return string();
                case 't': expect("true"); return Boolean.TRUE;
                case 'f': expect("false"); return Boolean.FALSE;
                case 'n': expect("null"); return null;
                default: return number();
            }
        }
        void expect(String w) {
            if (!s.startsWith(w, i)) throw new IllegalArgumentException("Bad token at " + i);
            i += w.length();
        }
        Map<String, Object> object(int depth) {
            Map<String, Object> m = new LinkedHashMap<>();
            i++; ws();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws();
                String k = string();
                ws();
                if (peek() != ':') throw new IllegalArgumentException("Expected ':' at " + i);
                i++; ws();
                m.put(k, value(depth + 1));
                ws();
                char c = peek(); i++;
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException("Expected ',' at " + i);
            }
        }
        List<Object> array(int depth) {
            List<Object> l = new ArrayList<>();
            i++; ws();
            if (peek() == ']') { i++; return l; }
            while (true) {
                ws();
                l.add(value(depth + 1));
                ws();
                char c = peek(); i++;
                if (c == ']') return l;
                if (c != ',') throw new IllegalArgumentException("Expected ',' at " + i);
            }
        }
        String string() {
            if (peek() != '"') throw new IllegalArgumentException("Expected string at " + i);
            i++;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = peek(); i++;
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                char e = peek(); i++;
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: b.append(e);
                }
            }
        }
        Double number() {
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new IllegalArgumentException("Unexpected char at " + i);
            return Double.valueOf(s.substring(st, i));
        }
    }

    // ---------------------------------------------------------------- write
    public static String write(Object o, boolean pretty) {
        StringBuilder b = new StringBuilder();
        write(b, o, pretty, 0);
        return b.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder b, Object o, boolean pretty, int ind) {
        if (o == null) { b.append("null"); }
        else if (o instanceof String) { quote(b, (String) o); }
        else if (o instanceof Boolean) { b.append(o); }
        else if (o instanceof Number) {
            double d = ((Number) o).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d); else b.append(d);
        } else if (o instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) o;
            if (m.isEmpty()) { b.append("{}"); return; }
            b.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : m.entrySet()) {
                if (!first) b.append(',');
                first = false;
                nl(b, pretty, ind + 1);
                quote(b, e.getKey());
                b.append(pretty ? ": " : ":");
                write(b, e.getValue(), pretty, ind + 1);
            }
            nl(b, pretty, ind);
            b.append('}');
        } else if (o instanceof List) {
            List<Object> l = (List<Object>) o;
            if (l.isEmpty()) { b.append("[]"); return; }
            b.append('[');
            for (int k = 0; k < l.size(); k++) {
                if (k > 0) b.append(',');
                nl(b, pretty, ind + 1);
                write(b, l.get(k), pretty, ind + 1);
            }
            nl(b, pretty, ind);
            b.append(']');
        } else {
            quote(b, String.valueOf(o));
        }
    }

    private static void nl(StringBuilder b, boolean pretty, int ind) {
        if (!pretty) return;
        b.append('\n');
        for (int k = 0; k < ind; k++) b.append("  ");
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        b.append('"');
    }

    // ---------------------------------------------------------------- accessors
    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) { return o instanceof Map ? (Map<String, Object>) o : null; }
    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) { return o instanceof List ? (List<Object>) o : null; }
    public static String str(Map<String, Object> m, String k) {
        if (m == null) return null;
        Object v = m.get(k);
        return v instanceof String ? (String) v : null;
    }
    public static long num(Map<String, Object> m, String k, long def) {
        if (m == null) return def;
        Object v = m.get(k);
        return v instanceof Number ? ((Number) v).longValue() : def;
    }
    public static boolean bool(Map<String, Object> m, String k, boolean def) {
        if (m == null) return def;
        Object v = m.get(k);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    // ---------------------------------------------------------------- bean mapping
    public static Map<String, Object> toMap(Object bean) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Field f : fields(bean.getClass())) {
            try {
                Object v = f.get(bean);
                if (v == null) continue;
                Class<?> t = f.getType();
                if (t.isEnum()) m.put(f.getName(), ((Enum<?>) v).name());
                else if (t.isPrimitive() || t == String.class) m.put(f.getName(), v);
                else m.put(f.getName(), toMap(v));
            } catch (IllegalAccessException ignored) { }
        }
        return m;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void fromMap(Object bean, Map<String, Object> src) {
        if (src == null) return;
        for (Field f : fields(bean.getClass())) {
            if (!src.containsKey(f.getName())) continue;
            Object v = src.get(f.getName());
            if (v == null) continue;
            Class<?> t = f.getType();
            try {
                if (t == boolean.class && v instanceof Boolean) f.setBoolean(bean, (Boolean) v);
                else if (t == int.class && v instanceof Number) f.setInt(bean, ((Number) v).intValue());
                else if (t == long.class && v instanceof Number) f.setLong(bean, ((Number) v).longValue());
                else if (t == float.class && v instanceof Number) f.setFloat(bean, ((Number) v).floatValue());
                else if (t == double.class && v instanceof Number) f.setDouble(bean, ((Number) v).doubleValue());
                else if (t == String.class && v instanceof String) f.set(bean, v);
                else if (t.isEnum() && v instanceof String) {
                    try { f.set(bean, Enum.valueOf((Class<Enum>) t, (String) v)); } catch (IllegalArgumentException ignored) { }
                } else if (v instanceof Map) {
                    Object child = f.get(bean);
                    if (child != null) fromMap(child, (Map<String, Object>) v);
                }
            } catch (IllegalAccessException ignored) { }
        }
    }

    private static List<Field> fields(Class<?> c) {
        List<Field> l = new ArrayList<>();
        for (Field f : c.getFields()) {
            int m = f.getModifiers();
            if (Modifier.isStatic(m) || Modifier.isFinal(m) || Modifier.isTransient(m)) continue;
            l.add(f);
        }
        return l;
    }
}
