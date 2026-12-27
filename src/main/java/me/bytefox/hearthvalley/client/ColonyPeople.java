package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.network.chat.Component;

/** Draws the colonists of the village page: a name or a pair, each a link to their page, and where they are now. */
record ColonyPeople(BookCanvas canvas, BookState state, int colony, Consumer<String> open) {
    private static final int LINE = BookCanvas.LINE;
    private static final int INDENT = 8;
    private static final int PIN = 8;
    /** Closer than this is right here. */
    private static final int NEAR = 4;

    private List<MayorBook.Friend> known(List<Integer> who) {
        return who.stream().map(citizen -> state.person(colony, citizen)).filter(Objects::nonNull).toList();
    }

    private Component link(MayorBook.Friend friend) {
        return BookCanvas.person(friend.name(), Citizens.inBook(colony, friend.citizenId()));
    }

    /** "Ann", "Ann and Bob"; null when the book knows none of them. */
    Component words(List<Integer> who) {
        List<MayorBook.Friend> friends = known(who);
        return friends.isEmpty() ? null : friends.size() == 1 ? link(friends.get(0))
                : Component.translatable("hearthvalley.book.village.pair", link(friends.get(0)), link(friends.get(1)));
    }

    /** One name, or two: on a line if they fit, else the second under the first. */
    int names(List<Integer> who, int x, int y, int width) {
        Component all = words(who);
        if (all == null) {
            return y;
        }
        List<MayorBook.Friend> friends = known(who);
        if (friends.size() == 1 || canvas.font.width(all) <= width) {
            return canvas.people(all, x, y, width, BookStyle.INK, open);
        }
        y = canvas.people(link(friends.get(0)), x, y, width, BookStyle.INK, open);
        // "and Bob": the pair's own words with the first name taken out.
        String and = Component.translatable("hearthvalley.book.village.pair", "", "").getString().strip();
        return canvas.people(Component.literal(and + " ").append(link(friends.get(1))), x + INDENT, y, width - INDENT, BookStyle.INK, open);
    }

    /** The building, or outdoors how far; null when it isn't known. */
    static Component place(MayorBook.Place place) {
        return place == null ? null : place.building().isEmpty() ? away(place) : Component.translatable(place.building());
    }

    static boolean near(MayorBook.Place place) {
        return place.away() >= 0 && place.away() < NEAR;
    }

    /** How far and which way; null in another dimension. */
    static Component away(MayorBook.Place place) {
        return place.away() < 0 ? null : near(place) ? Component.translatable("hearthvalley.book.place.near")
                : Component.translatable("hearthvalley.book.place.away." + place.direction(), place.away());
    }

    /** None for a pair with the place of one unknown: a place alone wouldn't say whose it is. */
    private List<Component> places(List<Integer> who) {
        List<Component> places = known(who).stream().map(friend -> place(friend.place())).toList();
        return places.contains(null) ? List.of() : places;
    }

    /** How wide the places are on one line; 0 when none is known. */
    int placesWidth(List<Integer> who) {
        return places(who).stream().mapToInt(place -> PIN + canvas.font.width(place) + INDENT).sum() - (places(who).isEmpty() ? 0 : INDENT);
    }

    /** Where they are, side by side or one under another; nothing when it isn't known. */
    int places(List<Integer> who, int x, int y, int width) {
        List<Component> places = places(who);
        boolean row = placesWidth(who) <= width;
        int at = x;
        for (Component place : places) {
            BookStyle.pin(canvas.graphics, at, y);
            if (row) {
                canvas.text(place, at + PIN, y, BookStyle.FADED);
                at += PIN + canvas.font.width(place) + INDENT;
            } else {
                y = canvas.wrapped(place, x + PIN, y, width - PIN, BookStyle.FADED);
            }
        }
        return row && !places.isEmpty() ? y + LINE : y;
    }

    /** How far they are, for a tooltip: only what the row itself doesn't say. */
    List<Component> distances(List<Integer> who) {
        List<MayorBook.Friend> friends = known(who);
        boolean silent = friends.size() > 1 && friends.stream().anyMatch(friend -> place(friend.place()) == null);
        List<Component> lines = new ArrayList<>();
        for (MayorBook.Friend friend : friends) {
            Component place = place(friend.place());
            if (place == null) {
                continue;
            }
            boolean outdoors = friend.place().building().isEmpty();
            Component away = away(friend.place());
            Component says = outdoors ? silent ? place : null : !silent ? away
                    : away == null ? place : Component.empty().append(place).append(", ").append(away);
            if (says != null) {
                lines.add(friends.size() == 1 ? says : Component.literal(friend.name() + ": ").append(says));
            }
        }
        return lines;
    }

    /** What the one who speaks says of them, their own name under it unless they speak of themselves; empty for no words. */
    List<Component> says(MayorBook.Needed need, int width) {
        MayorBook.Friend speaker = state.person(colony, need.speaker());
        if (need.line().isEmpty() || speaker == null) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>();
        Component words = LineBook.read(LineBook.PREFIX + need.line(), state.names(colony, need.who()).toArray());
        canvas.font.getSplitter().splitLines(words, width, net.minecraft.network.chat.Style.EMPTY).forEach(line -> lines.add(Component.literal(line.getString().strip())));
        if (!need.who().contains(need.speaker())) {
            lines.add(Component.literal("— " + speaker.name()).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return lines;
    }

    /** News, the names of those still in the colony as links. */
    Component news(FeedEntry entry) {
        Object[] names = entry.names().toArray();
        for (int i = 0; i < Math.min(names.length, entry.citizens().size()); i++) {
            MayorBook.Friend friend = state.person(colony, entry.citizens().get(i));
            // Someone else may have the number of one who is gone.
            if (friend != null && friend.name().equals(names[i])) {
                names[i] = link(friend);
            }
        }
        if (names.length == 1 && (entry.kind().equals("building_built") || entry.kind().equals("building_upgraded"))) {
            // MineColonies' own key of the building; one it doesn't know shows as it is.
            names[0] = Component.translatable(entry.names().getFirst());
        }
        return Component.translatable("hearthvalley.feed." + entry.kind(), names);
    }
}
