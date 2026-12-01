package com.flutemc.link.mod;

import com.flutemc.link.platform.Text;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;

/**
 * {@link Text} into a vanilla component: {@code &} codes with {@code &#rrggbb} hex, or the MiniMessage tags the
 * bundled messages use (named and hex colours, decorations, {@code reset}, {@code click:open_url},
 * {@code hover:show_text}). An unknown tag is printed as it is.
 */
public final class TextRenderer {

    private static final Map<String, ChatFormatting> NAMED = Map.ofEntries(
            Map.entry("black", ChatFormatting.BLACK), Map.entry("dark_blue", ChatFormatting.DARK_BLUE),
            Map.entry("dark_green", ChatFormatting.DARK_GREEN), Map.entry("dark_aqua", ChatFormatting.DARK_AQUA),
            Map.entry("dark_red", ChatFormatting.DARK_RED), Map.entry("dark_purple", ChatFormatting.DARK_PURPLE),
            Map.entry("gold", ChatFormatting.GOLD), Map.entry("gray", ChatFormatting.GRAY),
            Map.entry("grey", ChatFormatting.GRAY), Map.entry("dark_gray", ChatFormatting.DARK_GRAY),
            Map.entry("dark_grey", ChatFormatting.DARK_GRAY), Map.entry("blue", ChatFormatting.BLUE),
            Map.entry("green", ChatFormatting.GREEN), Map.entry("aqua", ChatFormatting.AQUA),
            Map.entry("red", ChatFormatting.RED), Map.entry("light_purple", ChatFormatting.LIGHT_PURPLE),
            Map.entry("yellow", ChatFormatting.YELLOW), Map.entry("white", ChatFormatting.WHITE));

    private TextRenderer() {}

    public static Component render(Text text) {
        return text.mini() ? mini(text.raw()) : legacy(text.raw());
    }

    static Component legacy(String raw) {
        MutableComponent out = Component.empty();
        Style style = Style.EMPTY;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(i + 1));
                if (code == '#' && i + 8 <= raw.length() && raw.substring(i + 2, i + 8).matches("[0-9a-fA-F]{6}")) {
                    flush(out, run, style);
                    style = Style.EMPTY.withColor(Integer.parseInt(raw.substring(i + 2, i + 8), 16));
                    i += 7;
                    continue;
                }
                ChatFormatting f = ChatFormatting.getByCode(code);
                if (f != null) {
                    flush(out, run, style);
                    style = f == ChatFormatting.RESET ? Style.EMPTY
                            : f.ordinal() <= ChatFormatting.WHITE.ordinal() ? Style.EMPTY.withColor(f) : style.applyFormat(f);
                    i++;
                    continue;
                }
            }
            run.append(c);
        }
        flush(out, run, style);
        return out;
    }

    static Component mini(String raw) {
        MutableComponent out = Component.empty();
        Deque<Style> stack = new ArrayDeque<>();
        Style style = Style.EMPTY;
        StringBuilder run = new StringBuilder();
        int i = 0;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            int end = c == '<' ? tagEnd(raw, i) : -1;
            if (end < 0) {
                run.append(c);
                i++;
                continue;
            }
            String tag = raw.substring(i + 1, end);
            Style next = tag.startsWith("/") ? null : apply(style, tag);
            if (tag.startsWith("/")) {
                flush(out, run, style);
                style = stack.isEmpty() ? Style.EMPTY : stack.pop();
            } else if (tag.equalsIgnoreCase("reset")) {
                flush(out, run, style);
                stack.clear();
                style = Style.EMPTY;
            } else if (next != null) {
                flush(out, run, style);
                stack.push(style);
                style = next;
            } else {
                run.append(raw, i, end + 1);
            }
            i = end + 1;
        }
        flush(out, run, style);
        return out;
    }

    /** The closing {@code >} of a tag at {@code start}, skipping quoted arguments; -1 when it is not a tag. */
    private static int tagEnd(String raw, int start) {
        char quote = 0;
        for (int i = start + 1; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '>') {
                return i > start + 1 ? i : -1;
            } else if (c == '<' || c == '\n') {
                return -1;
            }
        }
        return -1;
    }

    private static Style apply(Style style, String tag) {
        String name = tag.toLowerCase(Locale.ROOT);
        ChatFormatting named = NAMED.get(name);
        if (named != null) return style.withColor(named);
        if (name.matches("#[0-9a-f]{6}")) return style.withColor(Integer.parseInt(name.substring(1), 16));
        switch (name) {
            case "b", "bold": return style.withBold(true);
            case "i", "em", "italic": return style.withItalic(true);
            case "u", "underlined": return style.withUnderlined(true);
            case "st", "strikethrough": return style.withStrikethrough(true);
            case "obf", "obfuscated": return style.withObfuscated(true);
            default: break;
        }
        if (name.startsWith("click:open_url:")) {
            try {
                return style.withClickEvent(new ClickEvent.OpenUrl(URI.create(unquote(tag.substring(15)))));
            } catch (IllegalArgumentException e) {
                return style;
            }
        }
        if (name.startsWith("hover:show_text:")) {
            return style.withHoverEvent(new HoverEvent.ShowText(mini(unquote(tag.substring(16)))));
        }
        return null;
    }

    private static String unquote(String s) {
        return s.length() >= 2 && (s.charAt(0) == '\'' || s.charAt(0) == '"') && s.charAt(s.length() - 1) == s.charAt(0)
                ? s.substring(1, s.length() - 1) : s;
    }

    private static void flush(MutableComponent out, StringBuilder run, Style style) {
        if (run.isEmpty()) return;
        out.append(Component.literal(run.toString()).withStyle(style));
        run.setLength(0);
    }

    /** For item names and lore, which the client shows in italics unless told otherwise. */
    public static Component upright(Text text) {
        return Component.empty().withStyle(s -> s.withItalic(false)).append(render(text));
    }
}
