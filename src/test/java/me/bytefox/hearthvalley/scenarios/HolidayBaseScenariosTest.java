package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CalendarPages;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.HolidayActivity;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.calendar.HolidayEvening;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.calendar.PastHolidays;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the holidays share: the evening, the titles, the day's lists, what a holiday keeps, signed items, the book's requests. */
class HolidayBaseScenariosTest {
    private Stage stage;
    private final List<String> evenings = new ArrayList<>();
    private Evenings clock;
    /** The world's time of day, and whether raiders are about. */
    private long time;
    private boolean raid;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, 6).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        clock = new Evenings(stage.calendar, stage.events, colony -> 24000 * 7 + time, colony -> raid);
        stage.events.on(HolidayEvening.class, evening -> evenings.add(evening.holiday() + " " + evening.date() + (evening.late() ? " late" : "")));
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private void at(long time) {
        this.time = time;
        clock.check(List.of(stage.colony));
    }

    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(stage.calendarData.save(new CompoundTag(), null), null));
    }

    private void fair() {
        stage.calendar.set(stage.colony, 1, 1);
    }

    private static final String FAIR = "fair summer 1, year 1";

    @Test
    void theEveningComesOnceAtSunset() {
        fair();
        at(100);
        at(11999);
        assertEquals(List.of(), evenings);
        at(12000);
        assertEquals(List.of(FAIR), evenings);
        at(12020);
        restart();
        at(13000);
        stage.calendar.next(stage.colony);
        at(12000);
        assertEquals(List.of(FAIR), evenings);
    }

    @Test
    void onAnyOtherDayThereIsNone() {
        stage.calendar.set(stage.colony, 1, 2);
        at(100);
        at(12000);
        stage.calendar.next(stage.colony);
        assertEquals(List.of(), evenings);
    }

    @Test
    void aHolidayThatBeganLateGoesOnForTwoMinutesFirst() {
        fair();
        at(9601);
        at(12000);
        assertEquals(List.of(), evenings);
        at(12001);
        assertEquals(List.of(FAIR), evenings);
        evenings.clear();
        fair();
        at(9600);
        at(12000);
        assertEquals(List.of(FAIR), evenings);
        evenings.clear();
        fair();
        at(15000);
        at(17399);
        assertEquals(List.of(), evenings);
        at(17400);
        assertEquals(List.of(FAIR), evenings);
    }

    @Test
    void theEveningWaitsOutARaid() {
        fair();
        at(100);
        raid = true;
        at(12000);
        at(14000);
        assertEquals(List.of(), evenings);
        raid = false;
        at(14020);
        assertEquals(List.of(FAIR), evenings);
    }

    @Test
    void aDayThatWasOverFirstIsSettledOnTheNextOne() {
        fair();
        at(100);
        stage.nextDay();
        at(12000);
        assertEquals(List.of(), evenings, "nobody was there: the calendar still stands");
        restart();
        stage.calendar.next(stage.colony);
        assertEquals(List.of(FAIR + " late"), evenings);
        stage.calendar.next(stage.colony);
        assertEquals(1, evenings.size());
        evenings.clear();
        fair();
        at(23000);
        at(23999);
        stage.calendar.next(stage.colony);
        assertEquals(List.of(FAIR + " late"), evenings);
    }

    @Test
    void aHolidaySavedBeforeEveningsIsNotSettledAgainButTodaysHasOne() {
        fair();
        at(100);
        HolidayBase.withoutEvening(stage.calendar, stage.colony);
        restart();
        stage.calendar.next(stage.colony);
        assertEquals(List.of(), evenings);
        fair();
        restart();
        at(3000);
        at(12000);
        assertEquals(List.of(FAIR), evenings);
    }

    @Test
    void aDebugCommandBringsTheEveningAtOnce() {
        stage.calendar.set(stage.colony, 1, 2);
        assertFalse(clock.now(stage.colony), "no holiday");
        fair();
        time = 500;
        assertTrue(clock.now(stage.colony));
        assertEquals(List.of(FAIR), evenings);
        assertFalse(clock.now(stage.colony));
        at(12000);
        assertEquals(1, evenings.size());
    }

    @Test
    void withHolidaysOffThereIsNoEvening() {
        stage.calendar.festive(() -> false);
        fair();
        at(100);
        at(12000);
        stage.calendar.next(stage.colony);
        assertEquals(List.of(), evenings);
    }

    private int day() {
        return stage.calendar.date(Stage.COLONY).orElseThrow().day();
    }

    private double learns(int id) {
        return stage.life.colonist(who(id), stage.life.effect(stage.colony)).xp() - stage.life.effect(stage.colony).xp();
    }

    private List<MayorBook.Title> titles() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID()).titles();
    }

    @Test
    void aColonistMayHaveSeveralTitlesAndTheBookShowsThemAll() {
        fair();
        stage.job(who(2), "farmer");
        stage.honors.learns("founding.pupil", 0.10);
        HolidayBase.award(stage.honors, stage.colony, "fair", who(2), day());
        HolidayBase.grant(stage.honors, stage.colony, "founding.pupil", who(2), day(), 24);
        HolidayBase.grant(stage.honors, stage.colony, "founding.pupil", who(3), day(), 24);
        assertEquals(List.of("fair", "founding.pupil"), stage.honors.titles(who(2)));
        assertEquals(List.of("fair", "founding.pupil"), stage.talk.titles(who(2)));
        assertEquals(List.of(new MayorBook.Title(2, "fair", 15), new MayorBook.Title(2, "founding.pupil", 10),
                new MayorBook.Title(3, "founding.pupil", 10)), titles());
        assertEquals(0.15, learns(2), 1e-9, "the most of the two, not both");
        stage.job(who(3), "farmer");
        assertEquals(0.10, learns(3), 1e-9);
        restart();
        assertEquals(3, titles().size());
    }

    @Test
    void eachTitleLastsItsOwnTime() {
        fair();
        HolidayBase.award(stage.honors, stage.colony, "fair", who(2), day());
        HolidayBase.grant(stage.honors, stage.colony, "founding.pupil", who(2), day(), 24);
        restart();
        IntStream.range(0, 23).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals(List.of("fair", "founding.pupil"), stage.honors.titles(who(2)));
        stage.calendar.next(stage.colony);
        assertEquals(List.of("fair"), stage.honors.titles(who(2)));
        IntStream.range(0, 72).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals(List.of(), stage.honors.titles(who(2)));
    }

    @Test
    void oneAwardedPassesOnAndOneGrantedIsShared() {
        fair();
        HolidayBase.award(stage.honors, stage.colony, "fair", who(2), day());
        HolidayBase.award(stage.honors, stage.colony, "fair", who(3), day());
        assertEquals(List.of(), stage.honors.titles(who(2)));
        assertEquals(List.of("fair"), stage.honors.titles(who(3)));
        HolidayBase.grant(stage.honors, stage.colony, "founding.pupil", who(3), day(), 24);
        HolidayBase.grant(stage.honors, stage.colony, "founding.pupil", who(3), day(), 24);
        assertEquals(List.of("fair", "founding.pupil"), stage.honors.titles(who(3)), "once is enough");
    }

    @Test
    void eachMayorHasAListOfTheirOwnForTheDay() {
        stage.calendar.set(stage.colony, 2, 11);
        UUID alex = stage.player.getUUID();
        UUID sam = UUID.randomUUID();
        assertEquals(List.of(who(1), who(2)), HolidayBase.list(stage.calendar, stage.colony, alex, one -> true, () -> List.of(who(1), who(2))));
        assertEquals(List.of(who(3)), HolidayBase.list(stage.calendar, stage.colony, sam, one -> true, () -> List.of(who(3))));
        assertEquals(List.of(who(4)), HolidayBase.list(stage.calendar, stage.colony, null, one -> true, () -> List.of(who(4))));
        stage.calendarMove(3, 7);
        ICitizenData back = stage.newcomer(7, "Colonist 3");
        restart();
        assertEquals(List.of(who(2)), HolidayBase.list(stage.calendar, stage.colony, alex, one -> one.getId() != 1, () -> List.of(who(5))));
        assertEquals(List.of(who(5)), HolidayBase.list(stage.calendar, stage.colony, alex, one -> one.getId() > 2, () -> List.of(who(5))));
        assertEquals(List.of(back), HolidayBase.list(stage.calendar, stage.colony, sam, one -> true, List::of));
    }

    @Test
    void whatAHolidayKeepsFollowsItsPeople() {
        fair();
        at(100);
        CompoundTag own = HolidayBase.own(stage.calendar, stage.colony);
        String two = Citizens.key(who(2));
        String three = Citizens.key(who(3));
        own.putString("champion", two);
        own.putString("name", "Colonist 2");
        CompoundTag pairs = new CompoundTag();
        pairs.putString(two, "helped by");
        ListTag people = new ListTag();
        people.add(StringTag.valueOf(three));
        people.add(StringTag.valueOf(two));
        pairs.put(three, people);
        own.put("pairs", pairs);
        HolidayBase.keep(stage.calendar, stage.colony, "fair", 1, own);
        stage.calendarMove(2, 7);
        restart();
        own = HolidayBase.own(stage.calendar, stage.colony);
        String seven = two.substring(0, two.length() - 1) + 7;
        assertEquals(seven, own.getString("champion"));
        assertEquals("Colonist 2", own.getString("name"));
        assertEquals("helped by", own.getCompound("pairs").getString(seven));
        assertEquals(List.of(three, seven), own.getCompound("pairs").getList(three, 8).stream().map(one -> one.getAsString()).toList());
        stage.calendar.set(stage.colony, 2, 11);
        at(100);
        assertTrue(HolidayBase.own(stage.calendar, stage.colony).isEmpty(), "the next holiday starts with nothing");
    }

    @Test
    void someoneGoneForGoodIsNobodyInWhatAHolidayKeeps() {
        fair();
        at(100);
        CompoundTag own = HolidayBase.own(stage.calendar, stage.colony);
        String two = Citizens.key(who(2));
        own.putString("champion", two);
        CompoundTag pairs = new CompoundTag();
        pairs.putString(two, "helped by");
        own.put("pairs", pairs);
        HolidayBase.keep(stage.calendar, stage.colony, "fair", 1, own);
        stage.citizens.remove(who(2));
        stage.sweep();
        own = HolidayBase.own(stage.calendar, stage.colony);
        assertEquals(null, Citizens.of(stage.colony, own.getString("champion")));
        assertTrue(own.getCompound("pairs").isEmpty());
    }

    @Test
    void aHolidayReadsItsOwnOlderFormatAndNothingItDoesNotKnow() {
        fair();
        CompoundTag data = new CompoundTag();
        data.putInt("bread", 2);
        HolidayBase.keep(stage.calendar, stage.colony, "fair", 2, data);
        restart();
        assertEquals(Optional.of("2 of 2"), HolidayBase.own(stage.calendar, stage.colony, "fair", 3, (from, tag) -> tag.getInt("bread") + " of " + from));
        assertEquals(Optional.empty(), HolidayBase.own(stage.calendar, stage.colony, "fair", 1, (from, tag) -> "read"), "from a newer version");
        assertEquals(Optional.empty(), HolidayBase.own(stage.calendar, stage.colony, "harvest", 3, (from, tag) -> "read"), "another holiday's");
        assertEquals(Optional.empty(), HolidayBase.own(stage.calendar, stage.colony, "fair", 2, (from, tag) -> UUID.fromString("broken")));
        restart();
        assertEquals(Optional.of(2), HolidayBase.own(stage.calendar, stage.colony, "fair", 2, (from, tag) -> tag.getInt("bread")), "still there");
        HolidayBase.keep(stage.calendar, stage.colony, "fair", 2, new CompoundTag());
        assertEquals(Optional.of(0), HolidayBase.own(stage.calendar, stage.colony, "fair", 2, (from, tag) -> tag.getInt("bread")));
    }

    /** Every part of the day in turn is something else than it should be; the calendar and the other parts stay. */
    @Test
    void aBrokenPartOfAHolidayLeavesTheCalendarAlone() {
        fair();
        at(100);
        HolidayBase.award(stage.honors, stage.colony, "fair", who(2), day());
        stage.events.post(new ColonistDied(who(1)));
        HolidayBase.keep(stage.calendar, stage.colony, "fair", 1, new CompoundTag());
        CompoundTag whole = stage.calendarData.save(new CompoundTag(), null);
        int day = day();
        CompoundTag strange = new CompoundTag();
        strange.put("nobody", StringTag.valueOf("?"));
        ListTag numbers = new ListTag();
        numbers.add(new IntArrayTag(new int[] {1, 2}));
        ListTag words = new ListTag();
        words.add(StringTag.valueOf("?"));
        for (String part : List.of("told", "treated", "bouquets", "nominees", "lists", "own", "winner", "evening", "honors")) {
            for (Tag wrong : List.of(strange, numbers, words, StringTag.valueOf("?"))) {
                CompoundTag broken = whole.copy();
                CompoundTag colony = broken.getCompound("colonies").getCompound(Stage.COLONY.toString());
                CompoundTag in = part.equals("honors") ? colony : colony.getCompound("festival");
                in.put(part, wrong.copy());
                stage.calendar.attach(CalendarData.factory().deserializer().apply(broken, null));
                String what = part + " as " + wrong;
                assertEquals(day, day(), what);
                assertEquals(List.of("Colonist 1"), stage.calendar.departed(Stage.COLONY), what);
                assertEquals(part.equals("honors") ? List.of() : List.of("fair"), stage.honors.titles(who(2)), what);
                assertEquals(Optional.empty(), HolidayBase.own(stage.calendar, stage.colony, "fair", 1, (from, tag) -> UUID.fromString("broken")), what);
                stage.calendarPages.page(stage.colony, stage.player.getUUID());
                HolidayBase.save(stage.calendar);
                stage.calendar.next(stage.colony);
                assertEquals(day + 1, day(), what);
            }
        }
    }

    private static HolidayNote note(UUID id) {
        return new HolidayNote(id, Stage.COLONY.toString(), 43, 1, 20, 1, UUID.randomUUID(), Map.of("wearer", "Colonist 2"));
    }

    @Test
    void aSignedItemKeepsItsNoteAndIsNoGift() {
        HolidayNote note = note(UUID.randomUUID());
        ItemStack stack = HolidayItem.write(new ItemStack(Items.SADDLE), note);
        assertEquals(note, HolidayItem.read(stack).orElseThrow());
        assertEquals("Colonist 2", note.name("wearer"));
        assertEquals("", note.name("to"));
        assertTrue(HolidayItem.is(stack));
        assertFalse(GiftMenu.giftable(stack, RegistryAccess.EMPTY));
        assertTrue(GiftMenu.giftable(new ItemStack(Items.SADDLE), RegistryAccess.EMPTY));
    }

    @Test
    void aBouquetFromAnEarlierVersionIsStillRead() {
        HolidayNote note = note(UUID.randomUUID());
        ItemStack old = new ItemStack(Items.SADDLE);
        CompoundTag tag = new CompoundTag();
        tag.put("hearthvalley_bouquet", HolidayBase.save(note));
        old.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        assertEquals(note, HolidayItem.read(old).orElseThrow());
        assertFalse(GiftMenu.giftable(old, RegistryAccess.EMPTY));
    }

    @Test
    void onlyAMayorAsksAndOnlyTheHolidayThatIsOn() {
        List<String> asked = new ArrayList<>();
        HolidayActivity fair = activity("fair", asked);
        HolidayActivity harvest = activity("harvest", asked);
        CalendarPages pages = new CalendarPages(stage.calendar, stage.birthdays, List.of(fair, harvest), stage.honors);
        fair();
        assertTrue(pages.ask(stage.colony, stage.player, "candle"));
        assertFalse(pages.ask(stage.colony, stage.player, "no"));
        assertFalse(pages.ask(null, stage.player, "candle"));
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertFalse(pages.ask(stage.colony, stage.player, "candle"));
        stage.rank(IPermissions.OFFICER_RANK_ID);
        stage.calendar.festive(() -> false);
        assertFalse(pages.ask(stage.colony, stage.player, "candle"));
        stage.calendar.festive(() -> true);
        stage.calendar.next(stage.colony);
        assertFalse(pages.ask(stage.colony, stage.player, "candle"));
        assertEquals(List.of("fair candle", "fair no"), asked);
    }

    /** The book's page and whoever else asks are told the same, of that colony alone. */
    @Test
    void whatTheHolidaysAreRememberedFor() {
        CalendarPages pages = new CalendarPages(stage.calendar, stage.birthdays, List.of(), stage.honors);
        assertEquals(List.of(), pages.past(Stage.COLONY));
        fair();
        PastHolidays.record(stage.calendar, stage.colony, "fair", "fair.won", "Colonist 1", "miner");
        PastHolidays.record(stage.calendar, stage.colony, "tournament", "tournament.winner", "Colonist 2");
        assertEquals(List.of(new MayorBook.Past(1, "fair", "fair.won", List.of("Colonist 1", "miner")),
                new MayorBook.Past(1, "tournament", "tournament.winner", List.of("Colonist 2"))), pages.past(Stage.COLONY));
        assertEquals(pages.past(Stage.COLONY), pages.page(stage.colony, stage.player.getUUID()).past());
        assertEquals(List.of(), pages.past(new ColonyKey(77, Stage.COLONY.dimension())));
    }

    private static HolidayActivity activity(String holiday, List<String> asked) {
        HolidayActivity activity = mock(HolidayActivity.class);
        when(activity.holiday()).thenReturn(holiday);
        when(activity.ask(any(), any(), any())).thenAnswer(call -> {
            asked.add(holiday + " " + call.getArgument(2));
            return call.getArgument(2).equals("candle");
        });
        return activity;
    }

    @Test
    void aSaluteOverAPlaceGoesOnAsLongAsAsked() throws Exception {
        assertTrue(HolidayBase.salute(stage.celebrations, stage.colony, new BlockPos(1, 70, 2), 1200));
        assertEquals(List.of("salute 1, 70, 2 for 1200"), stage.sights);
        stage.runTicks(1199);
        assertTrue(stage.celebrations.underway());
        stage.runTicks(2);
        assertFalse(stage.celebrations.underway());
    }

    @Test
    void whoeverIsBroughtBackIsNoLongerAmongTheDeparted() {
        ICitizenData two = who(2);
        stage.events.post(new ColonistDied(who(1)));
        stage.events.post(new ColonistDied(two));
        assertEquals(List.of("Colonist 1", "Colonist 2"), stage.calendar.departed(Stage.COLONY));
        ICitizenData back = stage.newcomer(7, "Colonist 2");
        stage.events.post(new CitizenCameBack(Citizens.key(two), Citizens.key(back), back));
        assertEquals(List.of("Colonist 1"), stage.calendar.departed(Stage.COLONY));
        restart();
        assertEquals(List.of("Colonist 1"), stage.calendar.departed(Stage.COLONY));
    }
}
