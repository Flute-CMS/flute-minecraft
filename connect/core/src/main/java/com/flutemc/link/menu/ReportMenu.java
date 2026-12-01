package com.flutemc.link.menu;

import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.service.Reports;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * {@code /report [name]}: a chest of the players online, then a chest of the reasons; picking one sends the report.
 * Same frame and bottom row as the site menu. Runs on the reporter's thread.
 */
public final class ReportMenu {

    private final GameServer server;
    private final Supplier<MessageBundle> messages;
    private final Reports reports;
    private final BiFunction<UUID, IntConsumer, MenuSession.Screen> screens;

    public ReportMenu(GameServer server, Supplier<MessageBundle> messages, Reports reports,
                      BiFunction<UUID, IntConsumer, MenuSession.Screen> screens) {
        this.server = server;
        this.messages = messages;
        this.reports = reports;
        this.screens = screens;
    }

    public void open(UUID reporter, String reporterName, String[] args) {
        Session s = new Session(reporter, reporterName);
        Reports.Result busy = reports.check(reporter);
        if (busy.status() == Reports.Status.TOO_MANY) {
            s.say(busy, null);
            return;
        }
        String query = String.join(" ", args).trim();
        List<Reports.Online> found = query.isEmpty() ? reports.targets(reporter) : reports.find(reporter, query);
        if (found.isEmpty()) {
            server.send(reporter, query.isEmpty() ? s.text("report.nobody", Map.of())
                    : s.text("report.not-found", Map.of("name", query)));
            return;
        }
        s.targets = found;
        if (found.size() == 1 && !query.isEmpty()) s.reasons(found.get(0));
        else s.players();
    }

    private final class Session {
        private final UUID reporter;
        private final String reporterName;
        private final String lang;
        private final MessageBundle msg = messages.get();
        private final MenuSession.Screen screen;
        private List<Reports.Online> targets = List.of();
        private Reports.Online target;
        private int page;

        Session(UUID reporter, String reporterName) {
            this.reporter = reporter;
            this.reporterName = reporterName;
            this.lang = server.language(reporter);
            this.screen = screens.apply(reporter, this::click);
        }

        void players() {
            target = null;
            int pages = Math.max(1, (targets.size() + MenuLayout.PAGE_SIZE - 1) / MenuLayout.PAGE_SIZE);
            page = Math.max(0, Math.min(page, pages - 1));
            Map<Integer, MenuSession.Icon> icons = frame();
            List<Text> about = pages > 1 ? List.of(Text.legacy("&8" + msg.raw(lang, "menu.page")
                    .replace("{page}", String.valueOf(page + 1)).replace("{pages}", String.valueOf(pages)))) : List.of();
            icons.put(MenuLayout.SLOT_HEADER, new MenuSession.Icon("WRITABLE_BOOK", "BOOK",
                    Text.legacy("&6" + msg.raw(lang, "report.who")), about, null, false));
            int from = page * MenuLayout.PAGE_SIZE;
            for (int i = from; i < Math.min(targets.size(), from + MenuLayout.PAGE_SIZE); i++) {
                Reports.Online p = targets.get(i);
                icons.put(MenuLayout.INSIDE[i - from], new MenuSession.Icon("PLAYER_HEAD", "PLAYER_HEAD",
                        Text.legacy("&f" + p.name()), List.of(Text.legacy("&8» " + msg.raw(lang, "menu.select"))), p.id(), false));
            }
            if (page > 0) icons.put(MenuLayout.SLOT_PREV, button("SPECTRAL_ARROW", "menu.prev"));
            if (page + 1 < pages) icons.put(MenuLayout.SLOT_NEXT, button("SPECTRAL_ARROW", "menu.next"));
            screen.show(new MenuSession.Chest(msg.text(lang, "report.who"), MenuLayout.SIZE, icons));
        }

        void reasons(Reports.Online who) {
            target = who;
            Map<Integer, MenuSession.Icon> icons = frame();
            icons.put(MenuLayout.SLOT_HEADER, new MenuSession.Icon("PLAYER_HEAD", "PLAYER_HEAD",
                    Text.legacy("&6" + who.name()), List.of(), who.id(), false));
            // ponytail: one page of reasons (28); an owner listing more sees the first 28
            List<String> codes = reports.reasons();
            for (int i = 0; i < Math.min(codes.size(), MenuLayout.PAGE_SIZE); i++) {
                icons.put(MenuLayout.INSIDE[i], new MenuSession.Icon("PAPER", "PAPER", Text.legacy("&a" + label(codes.get(i))),
                        List.of(Text.legacy("&8» " + msg.raw(lang, "menu.select"))), null, false));
            }
            if (targets.size() > 1) icons.put(MenuLayout.SLOT_BACK, button("ARROW", "menu.back"));
            screen.show(new MenuSession.Chest(msg.text(lang, "report.why", Map.of("player", who.name())), MenuLayout.SIZE, icons));
        }

        void click(int slot) {
            if (slot == MenuLayout.SLOT_CLOSE) {
                screen.close();
                return;
            }
            int index = inside(slot);
            if (target == null) {
                if (slot == MenuLayout.SLOT_PREV && page > 0) { page--; players(); }
                else if (slot == MenuLayout.SLOT_NEXT && (page + 1) * MenuLayout.PAGE_SIZE < targets.size()) { page++; players(); }
                else if (index >= 0 && page * MenuLayout.PAGE_SIZE + index < targets.size()) reasons(targets.get(page * MenuLayout.PAGE_SIZE + index));
                return;
            }
            if (slot == MenuLayout.SLOT_BACK && targets.size() > 1) {
                players();
            } else if (index >= 0 && index < Math.min(reports.reasons().size(), MenuLayout.PAGE_SIZE)) {
                screen.close();
                say(reports.submit(reporter, reporterName, target.id(), reports.reasons().get(index)), target.name());
            }
        }

        void say(Reports.Result r, String targetName) {
            String seconds = String.valueOf(r.waitSeconds());
            switch (r.status()) {
                case SENT -> server.send(reporter, text("report.sent", Map.of("player", targetName)));
                case SAME_TARGET -> server.send(reporter, text("report.same", Map.of("seconds", seconds)));
                case TOO_MANY -> server.send(reporter, text("report.many", Map.of("seconds", seconds)));
                case GONE -> server.send(reporter, text("report.gone", Map.of()));
                case REFUSED -> { }
            }
        }

        Text text(String key, Map<String, String> placeholders) {
            return msg.text(lang, key, placeholders);
        }

        /** A code the messages files do not name is shown as it is. */
        private String label(String code) {
            String key = "report.reason." + code;
            String label = msg.raw(lang, key);
            return label.equals(key) ? code : label;
        }

        private MenuSession.Icon button(String material, String key) {
            return new MenuSession.Icon(material, "ARROW", msg.text(lang, key), List.of(), null, false);
        }

        private Map<Integer, MenuSession.Icon> frame() {
            Map<Integer, MenuSession.Icon> icons = new LinkedHashMap<>();
            for (int i = 0; i < MenuLayout.SIZE; i++) {
                if (i >= MenuLayout.SLOT_BACK) icons.put(i, MenuSession.pane("BLACK_STAINED_GLASS_PANE"));
                else if (MenuLayout.isFrame(i)) icons.put(i, MenuSession.pane("GRAY_STAINED_GLASS_PANE"));
            }
            icons.put(MenuLayout.SLOT_CLOSE, new MenuSession.Icon("BARRIER", "BARRIER", msg.text(lang, "menu.close"), List.of(), null, false));
            return icons;
        }

        private static int inside(int slot) {
            for (int i = 0; i < MenuLayout.INSIDE.length; i++) if (MenuLayout.INSIDE[i] == slot) return i;
            return -1;
        }
    }
}
