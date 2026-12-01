package com.flutemc.link.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code minecraft.item.give}: all or nothing, so a re-delivered command never doubles a half-given stack. Room
 * is counted on the 36 storage slots before anything moves; what does not fit is deferred or, with
 * {@code on_full: drop}, dropped at the player's feet. The platform builds the item and moves it.
 */
public final class ItemGiveRules {

    public static final String ACTION = "minecraft.item.give";
    public static final int MAX_STACKS = 100;
    static final int NAME_MAX = 64;
    public static final int DEAD_RETRY = 30;
    public static final int FULL_RETRY = 60;

    private static final Pattern ITEM_ID = Pattern.compile("(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+");

    public record Spec(String item, int amount, String components, String name, boolean drop) {}

    private ItemGiveRules() {}

    public static ActionExecutor.Result dead() {
        return ActionExecutor.Result.defer("player_dead", DEAD_RETRY);
    }

    public static ActionExecutor.Result full() {
        return ActionExecutor.Result.defer("inventory_full", FULL_RETRY);
    }

    public static int room(int maxStack, List<Integer> sameItemAmounts, int emptySlots) {
        int room = emptySlots * maxStack;
        for (int a : sameItemAmounts) room += Math.max(0, maxStack - a);
        return room;
    }

    public static Spec parse(Map<String, Object> args) {
        String item = String.valueOf(args.getOrDefault("item", "")).trim().toLowerCase(Locale.ROOT);
        if (!ITEM_ID.matcher(item).matches()) throw new IllegalArgumentException("item");
        int amount = amount(args.get("amount"));
        Object rawComponents = args.get("components");
        String components = rawComponents == null ? "" : rawComponents.toString().trim();
        // the components are appended to the id: anything but a component list or NBT could rename the item
        if (!components.isEmpty() && !(components.startsWith("[") || components.startsWith("{"))) {
            throw new IllegalArgumentException("components");
        }
        Object rawName = args.get("name");
        String name = rawName == null ? "" : rawName.toString().replaceAll("[\\r\\n]+", " ").trim();
        if (name.length() > NAME_MAX) name = name.substring(0, NAME_MAX);
        Object onFull = args.get("on_full");
        String mode = onFull == null ? "defer" : onFull.toString();
        if (!mode.equals("defer") && !mode.equals("drop")) throw new IllegalArgumentException("on_full");
        return new Spec(item, amount, components, name, mode.equals("drop"));
    }

    private static int amount(Object v) {
        if (v == null) return 1;
        double d = ActionExecutor.amount(v);
        if (d < 1 || d != Math.floor(d) || d > Integer.MAX_VALUE) throw new IllegalArgumentException("amount");
        return (int) d;
    }

    /** Stack sizes for {@code amount}; more than {@link #MAX_STACKS} stacks is invalid_args. */
    public static List<Integer> stacks(int amount, int maxStack) {
        int size = Math.max(1, maxStack);
        if (amount <= 0 || amount > (long) MAX_STACKS * size) throw new IllegalArgumentException("amount");
        List<Integer> out = new ArrayList<>();
        for (int left = amount; left > 0; left -= size) out.add(Math.min(size, left));
        return out;
    }
}
