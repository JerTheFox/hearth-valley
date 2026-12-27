package me.bytefox.hearthvalley.client;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.Whereabouts;
import me.bytefox.hearthvalley.calendar.RemembranceWords;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The Night of Remembrance in the mayor's book: where the day's candles stand, and the departed with a button to take one. */
final class CandlePage {
    private static final int PIN = 8;
    private static final int GAP = 6;

    private CandlePage() {
    }

    /** The day as it stands with the candle the player has just asked for. */
    static MayorBook.Festivity now(MayorBook.Festivity festivity, String asked) {
        return festivity == null || asked == null ? festivity : new MayorBook.Festivity("carry", festivity.people().stream()
                .map(one -> RemembranceWords.ask(one).map(ask -> new MayorBook.Somebody(one.citizenId(), one.name(),
                        one.note().replace("*", "") + (ask.equals(asked) ? "*" : ""))).orElse(one)).toList());
    }

    /** Whose candles stand, who lit them, how far and which way; where it ends. */
    static int standing(BookCanvas canvas, MayorBook.Festivity festivity, int x, int y, int width) {
        for (MayorBook.Somebody one : festivity.people()) {
            RemembranceWords.Standing candle = RemembranceWords.standing(one).orElse(null);
            if (candle == null) {
                continue;
            }
            y = canvas.wrapped(Component.literal(candle.name()), x, y + 2, width, BookStyle.INK);
            y = canvas.wrapped(Component.translatable("hearthvalley.candle.by", candle.by()), x, y, width, BookStyle.FADED);
            BookStyle.pin(canvas.graphics, x, y);
            y = canvas.wrapped(place(candle), x + PIN, y, width - PIN, BookStyle.FADED) + 2;
        }
        return y;
    }

    private static Component place(RemembranceWords.Standing candle) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.level().dimension().location().toString().equals(candle.dimension())) {
            return Component.translatable("hearthvalley.candle.elsewhere");
        }
        double east = candle.x() + 0.5 - player.getX();
        double south = candle.z() + 0.5 - player.getZ();
        return ColonyPeople.away(new MayorBook.Place("", (int) Math.round(Math.hypot(east, south)), Whereabouts.direction(east, south)));
    }

    /** Whether the player can take a candle now, or change the one they have. */
    static boolean takes(MayorBook.Festivity festivity) {
        return List.of("choose", "carry", "lost").contains(festivity.state());
    }

    /** The departed, the last to go first, each with a button; where it ends. */
    static int departed(BookCanvas canvas, BookState state, int colony, MayorBook.Festivity festivity, int x, int y, int width) {
        Component take = Component.translatable("hearthvalley.candle.take");
        int button = ParchmentButton.width(canvas.font, take);
        for (MayorBook.Somebody one : festivity.people()) {
            String ask = RemembranceWords.ask(one).orElse(null);
            if (ask == null) {
                continue;
            }
            Component name = Component.literal(one.name());
            if (!takes(festivity)) {
                y = canvas.wrapped(name, x, y, width, BookStyle.INK) + 1;
                continue;
            }
            // A long name takes its own lines, the button goes under it.
            boolean beside = canvas.font.width(name) + GAP + button <= width;
            int end = canvas.wrapped(name, x, beside ? y + 5 : y, width, BookStyle.INK);
            int at = beside ? y : end + 1;
            if (RemembranceWords.held(one)) {
                canvas.right(Component.translatable("hearthvalley.candle.held"), x + width, at + 5, BookStyle.FADED);
            } else {
                int left = x + width - button;
                ParchmentButton.draw(canvas.graphics, canvas.font, take, left, at, button, true, canvas.over(left, at, button, ParchmentButton.HEIGHT));
                canvas.onClick(left, at, button, ParchmentButton.HEIGHT, () -> state.candle(colony, ask));
            }
            y = at + ParchmentButton.HEIGHT + 2;
        }
        return y;
    }
}
