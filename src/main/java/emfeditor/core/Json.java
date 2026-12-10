package emfeditor.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Minimal JSON support: a writer for the API's results and a parser for string arrays
 * passed in from the page. Avoids library dependencies, which would need to compile with TeaVM.
 */
public final class Json {

    private final StringBuilder out = new StringBuilder();
    /** Whether a comma is needed before the next value, per nesting level. */
    private final List<Boolean> needsComma = new ArrayList<>();

    public Json beginObject() {
        separator();
        out.append('{');
        needsComma.add(false);
        return this;
    }

    public Json endObject() {
        needsComma.remove(needsComma.size() - 1);
        out.append('}');
        return this;
    }

    public Json beginArray() {
        separator();
        out.append('[');
        needsComma.add(false);
        return this;
    }

    public Json endArray() {
        needsComma.remove(needsComma.size() - 1);
        out.append(']');
        return this;
    }

    /** Writes a key; the next call writes its value. */
    public Json key(String key) {
        separator();
        quote(key);
        out.append(':');
        needsComma.set(needsComma.size() - 1, false);
        return this;
    }

    public Json value(String value) {
        separator();
        if (value == null) {
            out.append("null");
        } else {
            quote(value);
        }
        return this;
    }

    public Json value(boolean value) {
        separator();
        out.append(value);
        return this;
    }

    public Json value(int value) {
        separator();
        out.append(value);
        return this;
    }

    public Json prop(String key, String value) {
        return key(key).value(value);
    }

    public Json prop(String key, boolean value) {
        return key(key).value(value);
    }

    public Json prop(String key, int value) {
        return key(key).value(value);
    }

    public Json prop(String key, Collection<String> values) {
        key(key).beginArray();
        for (String v : values) {
            value(v);
        }
        return endArray();
    }

    private void separator() {
        if (needsComma.isEmpty()) {
            return;
        }
        int last = needsComma.size() - 1;
        if (needsComma.get(last)) {
            out.append(',');
        }
        needsComma.set(last, true);
    }

    private void quote(String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        out.append("\\u");
                        for (int j = hex.length(); j < 4; j++) {
                            out.append('0');
                        }
                        out.append(hex);
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    @Override
    public String toString() {
        return out.toString();
    }

    /** Parses a JSON array of strings (or nulls), such as ["a","b"]. */
    public static List<String> parseStringArray(String json) {
        List<String> result = new ArrayList<>();
        int i = skipSpace(json, 0);
        if (i >= json.length() || json.charAt(i) != '[') {
            throw new IllegalArgumentException("Expected a JSON array: " + json);
        }
        i = skipSpace(json, i + 1);
        if (i < json.length() && json.charAt(i) == ']') {
            return result;
        }
        while (i < json.length()) {
            if (json.startsWith("null", i)) {
                result.add(null);
                i += 4;
            } else if (json.charAt(i) == '"') {
                StringBuilder s = new StringBuilder();
                i++;
                while (json.charAt(i) != '"') {
                    char c = json.charAt(i++);
                    if (c == '\\') {
                        char e = json.charAt(i++);
                        switch (e) {
                            case 'n': s.append('\n'); break;
                            case 'r': s.append('\r'); break;
                            case 't': s.append('\t'); break;
                            case 'b': s.append('\b'); break;
                            case 'f': s.append('\f'); break;
                            case 'u':
                                s.append((char) Integer.parseInt(json.substring(i, i + 4), 16));
                                i += 4;
                                break;
                            default: s.append(e);
                        }
                    } else {
                        s.append(c);
                    }
                }
                result.add(s.toString());
                i++;
            } else {
                throw new IllegalArgumentException("Expected a string at " + i + ": " + json);
            }
            i = skipSpace(json, i);
            if (json.charAt(i) == ']') {
                return result;
            }
            if (json.charAt(i) != ',') {
                throw new IllegalArgumentException("Expected , at " + i + ": " + json);
            }
            i = skipSpace(json, i + 1);
        }
        throw new IllegalArgumentException("Unterminated JSON array: " + json);
    }

    private static int skipSpace(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }
}
