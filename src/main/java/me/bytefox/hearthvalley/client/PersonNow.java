package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.network.chat.Component;

/**
 * How a colonist is now and what the player can do for them: their troubles, where they are, what they can be praised
 * for and whether a gift counts. A frame on top of their page, red when something can't wait.
 */
record PersonNow(boolean urgent, List<Line> lines) {
    /**
     * @param icon   the kind of trouble, or {@code sick}, {@code place}, {@code praise}, {@code gift}
     * @param urgent red: it can't wait
     * @param now    it is so now; faded when there is nothing to do yet
     * @param tip    what the words don't say, or null
     */
    record Line(String icon, Component words, boolean urgent, boolean now, Component tip) {
        Line(String icon, Component words, boolean now) {
            this(icon, words, false, now, null);
        }
    }

    /** @param needed everyone in their colony who needs the mayor */
    static PersonNow of(MayorBook.Friend friend, MayorBook.Known known, List<MayorBook.Needed> needed) {
        List<Line> lines = new ArrayList<>(troubles(friend, known, needed));
        boolean urgent = lines.stream().anyMatch(Line::urgent);
        Component place = ColonyPeople.place(friend.place());
        if (place != null) {
            boolean outdoors = friend.place().building().isEmpty();
            lines.add(new Line("place", outdoors || !lines.isEmpty() ? place : words("page.now", place), false, true,
                    outdoors ? null : ColonyPeople.away(friend.place())));
        }
        lines.add(praise(known));
        lines.add(gift(friend, known));
        return new PersonNow(urgent, List.copyOf(lines));
    }

    private static List<Line> troubles(MayorBook.Friend friend, MayorBook.Known known, List<MayorBook.Needed> needed) {
        List<Line> lines = new ArrayList<>();
        Set<String> kinds = new LinkedHashSet<>();
        if (!known.odds().isEmpty()) {
            // The page names those they are at odds with.
            kinds.add("neighbor_quarrel");
        }
        for (MayorBook.Needed need : needed) {
            if (need.who().contains(friend.citizenId()) && kinds.add(need.kind())) {
                lines.add(new Line(need.kind(), words("need." + need.kind(), need.days()), VillageTab.urgent(need.kind()), true, null));
            }
        }
        if (friend.sick() && !kinds.contains("sick_no_healer")) {
            lines.add(new Line("sick", words("page.sick"), true));
        }
        String state = switch (friend.status()) {
            case "grief" -> "neighbor_grief";
            case "lonely" -> "neighbor_lonely";
            case "odds" -> "neighbor_quarrel";
            default -> "";
        };
        if (!state.isEmpty() && kinds.add(state)) {
            lines.add(new Line(state, words("status." + friend.status()), true));
        }
        return lines;
    }

    private static Line praise(MayorBook.Known known) {
        if (known.praiseIn() > 0) {
            return new Line("praise", known.praiseIn() == 1 ? words("page.praise.tomorrow") : words("page.praise.wait", known.praiseIn()), false);
        }
        return known.praise().isEmpty() ? new Line("praise", words("page.praise.none"), false)
                : new Line("praise", words("page.praise", Component.translatable("hearthvalley.menu.praise.for." + known.praise())), true);
    }

    private static Line gift(MayorBook.Friend friend, MayorBook.Known known) {
        if (known.giftIn() > 0) {
            return new Line("gift", known.giftIn() == 1 ? words("page.gifts.tomorrow") : words("page.gifts.next", known.giftIn()), false);
        }
        // Past the week's two one still counts: the birthday's.
        int left = GiftService.COUNTED_A_WEEK - known.giftsThisWeek();
        return new Line("gift", left <= 0 && friend.birthday() ? Component.translatable("hearthvalley.gift.birthday")
                : words("page.gifts.left", Math.max(0, left)), true);
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("hearthvalley.book." + key, args);
    }
}
