package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.Whereabouts;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The Gift Exchange in the mayor's book: whom to hide a present for, where they live and a button that hands over the box. */
final class ExchangePage {
    private static final String HOLIDAY = "gift_exchange";
    private static final int PIN = 8;

    private ExchangePage() {
    }

    /** The day as it stands with the box the player has just asked for, that colonist first. */
    static MayorBook.Festivity now(MayorBook.Festivity festivity, MayorBook.Somebody asked) {
        if (festivity == null || !ExchangeWords.takes(festivity)) {
            return festivity;
        }
        List<MayorBook.Somebody> people = new ArrayList<>(List.of(asked));
        for (MayorBook.Somebody one : festivity.people()) {
            if (one.citizenId() != asked.citizenId()) {
                // Where the last box stood is no home, and that one is gone.
                ExchangeWords.address(one).filter(address -> !address.home().isEmpty())
                        .ifPresent(address -> people.add(new MayorBook.Somebody(one.citizenId(), one.name(), one.note().replace("*", ""))));
            }
        }
        return new MayorBook.Festivity("carry", people);
    }

    /** Whether the player can take a box for them now: any grown-up but the one who has it. */
    static boolean takes(MayorBook.Calendar calendar, MayorBook.Friend friend) {
        return calendar != null && calendar.holiday().equals(HOLIDAY) && calendar.festivity() != null && ExchangeWords.takes(calendar.festivity())
                && !friend.child() && (calendar.festivity().state().equals("lost") || !held(calendar.festivity(), friend.citizenId()));
    }

    private static boolean held(MayorBook.Festivity festivity, int citizen) {
        return festivity.people().stream().filter(one -> one.citizenId() == citizen)
                .anyMatch(one -> ExchangeWords.address(one).map(ExchangeWords.Address::chosen).orElse(true));
    }

    /** The one the box is for and those to think of, each a link with why them and where they live; where it ends. */
    static int people(ColonyPeople people, MayorBook.Calendar calendar, int x, int y, int width, boolean buttons) {
        BookCanvas canvas = people.canvas();
        for (MayorBook.Somebody one : calendar.festivity().people()) {
            MayorBook.Friend friend = people.state().person(people.colony(), one.citizenId());
            y = friend == null ? canvas.wrapped(Component.literal(one.name()), x, y + 2, width, BookStyle.INK)
                    : people.names(List.of(one.citizenId()), x, y + 2, width);
            ExchangeWords.Address address = ExchangeWords.address(one).orElse(null);
            if (address != null) {
                y = canvas.wrapped(HolidayActivities.words(HOLIDAY).note(address.why()), x, y, width, BookStyle.FADED);
                BookStyle.pin(canvas.graphics, x, y);
                y = canvas.wrapped(place(address), x + PIN, y, width - PIN, BookStyle.FADED);
            }
            if (buttons && friend != null && takes(calendar, friend)) {
                y = button(canvas, people.state(), friend, x, y + 1);
            } else if (buttons && address != null && address.chosen() && !address.home().isEmpty()) {
                y = canvas.wrapped(Component.translatable("hearthvalley.book.gift.held"), x, y, width, BookStyle.TITLE);
            }
            y += 3;
        }
        return y;
    }

    private static Component place(ExchangeWords.Address address) {
        var player = Minecraft.getInstance().player;
        Component home = Component.translatable(address.home());
        if (player == null || !player.level().dimension().location().toString().equals(address.dimension())) {
            return address.home().isEmpty() ? Component.translatable("hearthvalley.candle.elsewhere")
                    : Component.translatable("hearthvalley.book.gift.elsewhere", home);
        }
        double east = address.x() + 0.5 - player.getX();
        double south = address.z() + 0.5 - player.getZ();
        Component away = ColonyPeople.away(new MayorBook.Place("", (int) Math.round(Math.hypot(east, south)), Whereabouts.direction(east, south)));
        return address.home().isEmpty() ? Component.translatable("hearthvalley.book.gift.box", away) : Component.translatable("hearthvalley.book.gift.home", home, away);
    }

    /** "Prepare a gift"; where it ends. */
    static int button(BookCanvas canvas, BookState state, MayorBook.Friend friend, int x, int y) {
        Component words = Component.translatable("hearthvalley.book.gift.prepare");
        int width = ParchmentButton.width(canvas.font, words);
        ParchmentButton.draw(canvas.graphics, canvas.font, words, x, y, width, true, canvas.over(x, y, width, ParchmentButton.HEIGHT));
        canvas.onClick(x, y, width, ParchmentButton.HEIGHT, () -> state.box(friend));
        return y + ParchmentButton.HEIGHT;
    }
}
