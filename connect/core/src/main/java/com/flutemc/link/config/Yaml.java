package com.flutemc.link.config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the YAML this project ships ({@code config.yml}, {@code messages*.yml}) where no YAML library is on the
 * classpath (the mods): nested maps by indentation, block and flow lists, plain, single- and double-quoted scalars,
 * comments. Anchors, multi-line scalars and documents are not supported. Keys come out dotted ({@code http.call-timeout}).
 */
public final class Yaml {

    private Yaml() {}

    public static Map<String, Object> flat(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        Deque<int[]> indents = new ArrayDeque<>();
        Deque<String> paths = new ArrayDeque<>();
        String listKey = null;
        int n = 0;
        for (String raw : text.split("\\r?\\n")) {
            n++;
            String line = stripComment(raw);
            if (line.isBlank()) continue;
            int indent = line.length() - line.stripLeading().length();
            String body = line.strip();
            if (body.startsWith("- ") || body.equals("-")) {
                if (listKey == null) throw new IllegalArgumentException("line " + n + ": list item without a key");
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) out.computeIfAbsent(listKey, k -> new ArrayList<>());
                list.add(scalar(body.substring(1).strip(), n));
                continue;
            }
            while (!indents.isEmpty() && indents.peek()[0] >= indent) {
                indents.pop();
                paths.pop();
            }
            int colon = keyEnd(body);
            if (colon < 0) throw new IllegalArgumentException("line " + n + ": expected key: value");
            String key = unquote(body.substring(0, colon).strip());
            String path = paths.isEmpty() ? key : paths.peek() + "." + key;
            String value = body.substring(colon + 1).strip();
            listKey = null;
            if (value.isEmpty()) {
                indents.push(new int[]{indent});
                paths.push(path);
                listKey = path;
            } else {
                out.put(path, scalar(value, n));
            }
        }
        return out;
    }

    private static int keyEnd(String body) {
        char quote = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == ':' && (i + 1 == body.length() || body.charAt(i + 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    private static String stripComment(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"') i++;
                else if (c == quote) quote = 0;
            } else if ((c == '"' || c == '\'') && (i == 0 || " :-[,".indexOf(line.charAt(i - 1)) >= 0)) {
                quote = c;
            } else if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static Object scalar(String v, int line) {
        if (v.startsWith("[") && v.endsWith("]")) {
            List<Object> list = new ArrayList<>();
            String inner = v.substring(1, v.length() - 1).strip();
            if (inner.isEmpty()) return list;
            for (String part : splitFlow(inner)) list.add(scalar(part.strip(), line));
            return list;
        }
        if (v.startsWith("\"") || v.startsWith("'")) return unquote(v);
        if (v.equals("true")) return Boolean.TRUE;
        if (v.equals("false")) return Boolean.FALSE;
        if (v.matches("-?[0-9]{1,9}")) return Integer.parseInt(v);
        if (v.matches("-?[0-9]{10,18}")) return Long.parseLong(v);
        if (v.equals("~") || v.equals("null")) return null;
        return v;
    }

    private static List<String> splitFlow(String inner) {
        List<String> parts = new ArrayList<>();
        char quote = 0;
        int from = 0;
        for (int i = 0; i < inner.length(); i++) {
            char c = inner.charAt(i);
            if (quote != 0) {
                if (c == '\\' && quote == '"') i++;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == ',') {
                parts.add(inner.substring(from, i));
                from = i + 1;
            }
        }
        parts.add(inner.substring(from));
        return parts;
    }

    private static String unquote(String v) {
        if (v.length() >= 2 && v.startsWith("'") && v.endsWith("'")) return v.substring(1, v.length() - 1).replace("''", "'");
        if (v.length() < 2 || !v.startsWith("\"") || !v.endsWith("\"")) return v;
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < v.length() - 1; i++) {
            char c = v.charAt(i);
            if (c != '\\' || i + 1 >= v.length() - 1) {
                out.append(c);
                continue;
            }
            char e = v.charAt(++i);
            switch (e) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'u' -> {
                    out.append((char) Integer.parseInt(v.substring(i + 1, i + 5), 16));
                    i += 4;
                }
                default -> out.append(e);
            }
        }
        return out.toString();
    }
}
