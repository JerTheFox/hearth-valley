package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.calendar.HolidayActivity;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** One more holiday with something to do: a class of its own and a line in the list are all it takes on the server. */
class NewHolidayScenariosTest {
    private Stage stage;
    private UUID alex;

    /** At the Gift Exchange the mayor seats one colonist at the table, by another they pick. */
    private final class Table implements HolidayActivity {
        private String seated = "";

        private boolean today(IColony colony) {
            return stage.calendar.holiday(ColonyKey.of(colony)).map(Holiday::id).filter("gift_exchange"::equals).isPresent();
        }

        @Override
        public String holiday() {
            return "gift_exchange";
        }

        @Override
        public MayorBook.Festivity page(IColony colony, UUID player) {
            return !today(colony) ? null : new MayorBook.Festivity(seated.isEmpty() ? "choose" : "done", List.of(new MayorBook.Somebody(1, "Tom", "")));
        }

        @Override
        public List<String> options(ICitizenData citizen, UUID player) {
            return today(citizen.getColony()) && seated.isEmpty() ? List.of("table") : List.of();
        }

        @Override
        public List<String> choices(ICitizenData citizen, UUID player, String option) {
            return option.equals("table") ? List.of("table.by:2", "table.by:3") : List.of();
        }

        @Override
        public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
            if (!option.startsWith("table.by:") || !today(citizen.getColony())) {
                return Optional.empty();
            }
            seated = option;
            return Optional.of(new TalkMenu.Answer("holiday.gift_exchange.seated"));
        }

        @Override
        public Optional<String> opening(ICitizenData citizen, UUID player) {
            return today(citizen.getColony()) ? Optional.of("holiday.gift_exchange.hungry") : Optional.empty();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom", "Ann", "Kim");
        alex = stage.player.getUUID();
        // In the place of the one that day has.
        stage.activities.remove(stage.exchange);
        stage.activities.add(new Table());
        stage.bornToday();
        stage.calendar.set(stage.colony, 3, 6);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args);
    }

    private MayorBook.Festivity page() {
        return stage.calendarPages.page(stage.colony, alex).festivity();
    }

    @Test
    void itIsInTheMenuTheBookAndTheMorningsLine() {
        ICitizenData tom = stage.citizens.getFirst();
        assertEquals(words("holiday.gift_exchange.chat.choose", "Tom").getString(), stage.chat.getLast());
        assertEquals("choose", page().state());
        assertEquals("holiday.gift_exchange.hungry", stage.talk.open(stage.player, tom).occasion());
        assertEquals("table", stage.talk.options(tom, alex).getFirst());
        assertEquals(List.of("table.by:2", "table.by:3"), stage.talk.choices(tom, alex, "table"));
        assertEquals("holiday.gift_exchange.seated", stage.talk.answer(stage.player, tom, "table.by:2").occasion());
        assertEquals("done", page().state());
        assertFalse(stage.talk.options(tom, alex).contains("table"));
        stage.morning.bell(stage.colony);
        assertEquals(words("holiday.gift_exchange.chat.done", "Tom").getString(), stage.chat.getLast());
    }

    @Test
    void theOtherHolidaysDoNotNoticeIt() {
        stage.calendar.set(stage.colony, 0, 6);
        ICitizenData tom = stage.citizens.getFirst();
        assertEquals(words("holiday.flowers.chat.choose.3", "Tom", "Ann", "Kim").getString(), stage.chat.getLast());
        assertEquals("bouquet", stage.talk.options(tom, alex).getFirst());
        assertEquals("greet", stage.talk.open(stage.player, tom).occasion());
        assertEquals("", stage.talk.answer(stage.player, tom, "table.by:2").occasion());
        stage.calendar.festive(() -> false);
        assertNull(page());
    }

    /** A client could send anything: another holiday's option, one no longer offered, or one made up. */
    @Test
    void whatTheMenuDoesNotOfferIsRefused() {
        ICitizenData tom = stage.citizens.getFirst();
        List<String> all = List.of("table.by:2", "table", "bouquet", "bouquet.for:2:stranger:Ann", "bouquet.for:1:stranger:Tom",
                "bouquet.for:99:stranger:Nobody", "bouquet.for:", "bouquet.for:x", "bouquet.give:Ann", "bouquet.missing:Ann", "bouquet.lost",
                "fair.best:15", "fair.best:0:jobless", "fair.best:", "harvest:item.minecraft.bread", "harvest.food", "harvest.nobody:item.minecraft.bread",
                "harvest.already", "harvest.with:2:stranger:Ann", "harvest.with:",
                "founding.help", "founding.friends", "founding.ask:2:elder:Ann", "founding.ask:", "founding.ask:x", "founding.agree:Ann",
                "founding.introduce:Ann");
        // The last is a day like any other.
        for (int[] date : new int[][] {{0, 6}, {1, 1}, {2, 11}, {3, 6}, {2, 5}}) {
            stage.calendar.set(stage.colony, date[0], date[1]);
            stage.calendar.resetFestival(stage.colony);
            for (String option : all) {
                boolean offered = Stream.concat(stage.talk.options(tom, alex).stream(), stage.talk.options(tom, alex).stream()
                        .flatMap(first -> stage.talk.choices(tom, alex, first).stream()))
                        // The per cent after it is for the button only.
                        .anyMatch(one -> one.equals(option) || one.startsWith("fair.best:") && option.startsWith("fair.best:"));
                if (!offered) {
                    var before = page() == null ? null : page().state();
                    assertEquals("", stage.talk.answer(stage.player, tom, option).occasion(), date[0] + "/" + date[1] + " " + option);
                    assertEquals(before, page() == null ? null : page().state(), option);
                }
            }
        }
        // And what is offered no longer.
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals("holiday.gift_exchange.seated", stage.talk.answer(stage.player, tom, "table.by:2").occasion());
        stage.calendar.festive(() -> false);
        stage.calendar.set(stage.colony, 0, 6);
        assertEquals("", stage.talk.answer(stage.player, tom, "bouquet.for:2:stranger:Ann").occasion());
    }

    @Test
    void withoutWordsOfItsOwnItGoesByItsLines() {
        var plain = HolidayActivities.words("year_end");
        assertEquals("year_end", plain.holiday());
        assertEquals(words("holiday.year_end.choose"), plain.task(new MayorBook.Festivity("choose", List.of())));
        assertEquals(words("feed.holiday.year_end.seated", "Tom"), plain.news(new MayorBook.Past(1, "year_end", "year_end.seated", List.of("Tom"))));
        assertNull(plain.todo());
        assertNull(HolidayActivities.choice("table"));
    }
}
