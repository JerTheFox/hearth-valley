package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Departed;
import me.bytefox.hearthvalley.book.ChroniclePages.Former;
import me.bytefox.hearthvalley.book.ChroniclePages.Line;
import me.bytefox.hearthvalley.book.ChroniclePages.Past;
import me.bytefox.hearthvalley.book.ChroniclePages.Season;
import me.bytefox.hearthvalley.book.ChroniclePages.State;
import me.bytefox.hearthvalley.book.ChroniclePages.Year;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The chronicle as the mayor's book asks for it: a year at a time, the dead, one colonist's past, each for the one who asks. */
class ChroniclePagesScenariosTest {
    private static final int YEAR = 4 * 24;

    private Stage stage;
    private ChroniclePages pages;

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private void open(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        pages = stage.parts.chronicles.pages;
        stage.chronicle.attach(new ChronicleData());
        stage.news.attach(new BookNewsData());
        stage.raid(false);
    }

    /** Founded today, with its settlers. */
    private void founded(int settlers) throws Exception {
        open(0);
        stage.chronicle.founded(stage.colony);
        stage.calendar.next(stage.colony);
        for (int id = 1; id <= settlers; id++) {
            comes(id, "Colonist " + id, CitizenAddedSource.INITIAL);
        }
    }

    /** One that was there before the chronicle, from its calendar's first day. */
    private void old(int people) throws Exception {
        open(people);
        stage.calendar.next(stage.colony);
        stage.chronicle.look(stage.colony);
    }

    private ICitizenData comes(int id, String name, CitizenAddedSource source) {
        ICitizenData citizen = stage.newcomer(id, name);
        stage.chronicle.arrived(citizen, source);
        return citizen;
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private int number(int id) {
        return stage.chronicle.person(who(id)).number();
    }

    private void dies(int id, OptionalInt raid) {
        ICitizenData dead = who(id);
        stage.citizens.remove(dead);
        stage.chronicle.struck(dead, raid);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    private void days(int days) {
        IntStream.range(0, days).forEach(day -> stage.calendar.next(stage.colony));
    }

    private void write(Kind kind, UUID mayor, Integer... people) {
        stage.chronicle.write(stage.colony, kind, List.of(people), mayor, 0);
    }

    private ChroniclePages.Page ask(Ask what, int number) {
        return pages.page(stage.colony, stage.player, what, number);
    }

    private Year year(int number) {
        return assertInstanceOf(Year.class, ask(Ask.YEAR, number));
    }

    private Past past(int number) {
        return assertInstanceOf(Past.class, ask(Ask.PAST, number));
    }

    private List<State> states(int year) {
        return year(year).seasons().stream().map(Season::state).toList();
    }

    private List<String> facts(List<Line> lines) {
        return lines.stream().map(line -> said(line.fact())).toList();
    }

    /** {@code past.helped Colonist 2}: the words' key without what all have, and what is in them. */
    private static String said(Component text) {
        TranslatableContents contents = (TranslatableContents) text.getContents();
        List<String> all = new ArrayList<>(List.of(contents.getKey().replace("hearthvalley.chronicle.", "")));
        for (Object arg : contents.getArgs()) {
            all.add(arg instanceof Component name ? name.getString() : arg.toString());
        }
        return String.join(" ", all);
    }

    /** One entry of an impossible day and one of nobody: every page opens, and the chronicler can still be chosen. */
    @Test
    void aDamagedFileStillOpensInTheBook() throws Exception {
        open(3);
        ChronicleData data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.calendar.next(stage.colony);
        stage.chronicle.look(stage.colony);
        int ash = stage.chronicle.person(comes(7, "Ash Reed", CitizenAddedSource.HIRED)).number();
        int rowan = stage.chronicle.person(comes(8, "Rowan Hale", CitizenAddedSource.HIRED)).number();
        CompoundTag file = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        var entries = file.getCompound("colonies").getCompound(Stage.COLONY.toString()).getList("entries", 10);
        assertEquals(3, entries.size());
        entries.getCompound(1).putInt("day", -24);
        entries.getCompound(2).putIntArray("people", new int[0]);
        stage.chronicle.attach(ChronicleData.factory().deserializer().apply(file, RegistryAccess.EMPTY));
        assertEquals(List.of(), past(ash).lines());
        assertEquals(List.of(), past(rowan).lines());
        assertEquals(1, year(0).first());
        assertEquals(5, stage.chronicle.candidates(stage.colony).size());
        assertEquals(2, stage.warnings.size(), stage.warnings.toString());
        stage.warnings.clear();
    }

    /** The numbers of those whose names in the text lead to their past. */
    private static List<String> links(Component text) {
        List<String> links = new ArrayList<>(Optional.ofNullable(text.getStyle().getInsertion()).stream().toList());
        if (text.getContents() instanceof TranslatableContents contents) {
            Stream.of(contents.getArgs()).filter(Component.class::isInstance).forEach(arg -> links.addAll(links((Component) arg)));
        }
        text.getSiblings().forEach(one -> links.addAll(links(one)));
        return links;
    }

    private static int size(ChronicleAnswer answer) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ChronicleAnswer.STREAM_CODEC.encode(buf, answer);
        int size = buf.writerIndex();
        assertEquals(answer, ChronicleAnswer.STREAM_CODEC.decode(buf), "arrives as it was sent");
        assertEquals(0, buf.readableBytes());
        return size;
    }

    @Test
    void theFirstDayOfAVillageHasItsFoundingAndNothingElse() throws Exception {
        founded(4);
        Year year = year(0);
        assertEquals(new MayorBook.Date(0, 1, 1), year.today());
        assertEquals(1, year.first());
        assertNull(year.begins(), "the chronicle was there from the start");
        assertEquals("Colonist 1", year.chronicler().name());
        assertEquals(List.of(State.NOW, State.AHEAD, State.AHEAD, State.AHEAD), states(0));
        Season spring = year.seasons().getFirst();
        assertEquals(List.of("fact.founded"), facts(spring.lines()));
        assertEquals(4, spring.residents());
        assertEquals(List.of(), spring.end());
        assertEquals(-1, year.seasons().get(1).residents());
        assertEquals(new Former(List.of()), ask(Ask.FORMER, 0));
    }

    /** The colony's calendar waits for a mayor to spend a while there. */
    @Test
    void beforeTheCalendarBeginsThereAreNoSeasons() throws Exception {
        open(2);
        stage.chronicle.look(stage.colony);
        assertNull(year(0).today());
        assertEquals(List.of(), year(0).seasons());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 12})
    void theBookOpensOnTheYearItIsAndHasAllBefore(int years) throws Exception {
        old(3);
        days((years - 1) * YEAR + 30);
        Year now = year(0);
        assertEquals(years, now.year());
        assertEquals(1, now.first());
        assertEquals(List.of(State.OVER, State.NOW, State.AHEAD, State.AHEAD), states(0));
        assertEquals(now, year(years), "the same by its number");
        for (int year = 1; year < years; year++) {
            assertEquals(List.of(State.OVER, State.OVER, State.OVER, State.OVER), states(year));
            assertEquals(year, year(year).year());
        }
    }

    @Test
    void aQuietSeasonHasItsLastWordAlone() throws Exception {
        old(3);
        days(48);
        // The spring has the introduction.
        Season summer = year(1).seasons().get(1);
        assertEquals(List.of(), summer.lines());
        assertEquals(0, summer.left());
        assertTrue(said(summer.end().getFirst()).contains("season.quiet"));
        assertEquals(3, summer.residents());
    }

    /** A village older than its chronicle: what was before isn't known, and nobody is counted there. */
    @Test
    void theSeasonsBeforeTheChronicleAreNotTold() throws Exception {
        open(5);
        days(YEAR + 30);
        stage.chronicle.attach(new ChronicleData());
        stage.chronicle.look(stage.colony);
        assertEquals(2, year(0).first(), "the first year is empty");
        assertEquals(new MayorBook.Date(1, 6, 2), year(0).begins());
        assertEquals(List.of(State.BEFORE, State.NOW, State.AHEAD, State.AHEAD), states(0));
        assertEquals(-1, year(0).seasons().getFirst().residents());
        assertNull(ask(Ask.YEAR, 1));
    }

    @Test
    void howManyLivedThereIsCountedBack() throws Exception {
        old(5);
        comes(6, "Rowan Hale", CitizenAddedSource.HIRED);
        days(24);
        comes(7, "Mia Kerr", CitizenAddedSource.HIRED);
        dies(2, OptionalInt.of(3));
        dies(3, OptionalInt.of(3));
        days(24);
        ICitizenData back = stage.newcomer(12, "Colonist 2");
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        assertEquals(List.of(6, 5, 6, -1), year(1).seasons().stream().map(Season::residents).toList());
    }

    /** One MineColonies no longer has, though nobody died: when they left isn't known, so they are never counted. */
    @Test
    void whoeverLeftWithoutADeathIsNotCounted() throws Exception {
        old(5);
        comes(6, "Rowan Hale", CitizenAddedSource.HIRED);
        days(30);
        stage.citizens.remove(who(6));
        comes(6, "Mia Kerr", CitizenAddedSource.HIRED);
        assertEquals(List.of(5, 6), year(1).seasons().subList(0, 2).stream().map(Season::residents).toList());
    }

    @Test
    void theNamesLeadToThePastsOfTheirOwners() throws Exception {
        old(4);
        dies(3, OptionalInt.of(7));
        dies(4, OptionalInt.of(7));
        Line raid = year(0).seasons().getFirst().lines().getLast();
        List<String> fallen = stage.chronicle.dead(Stage.COLONY).stream().map(Person::number).sorted().map(Object::toString).toList();
        assertEquals("fact.died_raid Colonist 3, Colonist 4", said(raid.fact()));
        assertEquals(fallen, links(raid.fact()).stream().distinct().toList());
        assertEquals(fallen, links(raid.words().getFirst()).stream().distinct().toList());
        Past dead = past(Integer.parseInt(fallen.getFirst()));
        assertEquals("Colonist 3", dead.name());
        assertEquals(new MayorBook.Date(0, 1, 1), dead.died());
        assertEquals(List.of("past.died_raid"), facts(dead.lines()));
        assertEquals(1, dead.lines().getFirst().words().size(), "the village's chronicle has it too");
        assertNull(past(number(1)).died(), "the living have a past as well");
    }

    /** Only children are left: what happens is told in the book's own words. */
    @Test
    void whatNobodyWroteOfIsStillTold() throws Exception {
        open(2);
        stage.citizens.forEach(one -> when(one.isChild()).thenReturn(true));
        stage.calendar.next(stage.colony);
        stage.chronicle.look(stage.colony);
        dies(2, OptionalInt.empty());
        days(24);
        assertNull(year(0).chronicler());
        Season spring = year(0).seasons().getFirst();
        assertEquals(List.of("fact.old_village", "fact.died Colonist 2"), facts(spring.lines()));
        spring.lines().forEach(line -> assertEquals(List.of(), line.words()));
        assertEquals(List.of(), spring.end());
        assertEquals(-1, pages.unread(stage.colony, stage.player.getUUID()), "nothing was said to read");
    }

    @Test
    void whatIsBetweenAColonistAndAMayorIsForThatMayorAlone() throws Exception {
        old(3);
        UUID alex = stage.player.getUUID();
        UUID sam = UUID.randomUUID();
        write(Kind.BEST_FRIEND, alex, 1);
        write(Kind.DEFENDED, sam, 1);
        write(Kind.HARD_REQUEST, sam, 1);
        write(Kind.QUARREL, null, 1, 2);
        Past past = past(1);
        assertEquals(List.of("past.best_friend", "past.quarrel Colonist 2"), facts(past.lines()));
        assertEquals(List.of(true, false), past.lines().stream().map(Line::personal).toList());
        assertEquals(List.of("fact.old_village"), facts(year(0).seasons().getFirst().lines()), "the village isn't told");
    }

    /** Both read the past of the same living colonist, each finds only their own. */
    @Test
    void ofOneLivingColonistEachMayorReadsTheirOwn() throws Exception {
        old(2);
        ServerPlayer sam = mock(ServerPlayer.class);
        when(sam.getUUID()).thenReturn(UUID.randomUUID());
        when(stage.colony.getPermissions().getRank(sam)).thenReturn(new Rank(IPermissions.OFFICER_RANK_ID, "Officer", false));
        write(Kind.BEST_FRIEND, stage.player.getUUID(), 1);
        write(Kind.HARD_REQUEST, sam.getUUID(), 1);
        write(Kind.RECONCILED, null, 1, 2);
        int number = stage.book.contents(stage.player).album().stream().filter(known -> known.citizenId() == 1).findFirst().orElseThrow().past();
        assertEquals(List.of("past.best_friend", "past.reconciled Colonist 2"), facts(past(number).lines()));
        Past theirs = assertInstanceOf(Past.class, pages.page(stage.colony, sam, Ask.PAST, number));
        assertEquals(List.of("past.hard_request", "past.reconciled Colonist 2"), facts(theirs.lines()));
        assertEquals(1, theirs.lines().getLast().words().size(), "the chronicler's words are under what the village has too");
    }

    /** By it the colonist's page asks for their past. */
    @Test
    void theBookHasEveryonesNumberInTheChronicle() throws Exception {
        old(3);
        dies(2, OptionalInt.empty());
        // MineColonies gives the dead one's number to a newcomer.
        comes(2, "Mia Kerr", CitizenAddedSource.HIRED);
        List<MayorBook.Known> album = stage.book.contents(stage.player).album();
        assertEquals(3, album.size());
        album.forEach(known -> assertEquals(known.name(), past(known.past()).name()));
        assertFalse(past(album.stream().filter(known -> known.citizenId() == 2).findFirst().orElseThrow().past()).dead());
    }

    /** Opened before the first look at the colony, or before one at somebody's new name: the book writes nothing down itself. */
    @Test
    void whomTheChronicleDoesNotHaveYetHasNoNumber() throws Exception {
        open(2);
        assertEquals(List.of(0, 0), stage.book.contents(stage.player).album().stream().map(MayorBook.Known::past).toList());
        assertTrue(stage.chronicle.begins(Stage.COLONY).isEmpty());
        stage.chronicle.look(stage.colony);
        when(who(1).getName()).thenReturn("Rowan Hale");
        assertEquals(List.of(true, false), stage.book.contents(stage.player).album().stream().map(known -> known.past() == 0).toList());
    }

    /** As the book of a player has it, after the network. */
    private List<Line> sent() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ChronicleAnswer.STREAM_CODEC.encode(buf, new ChronicleAnswer(new ChronicleRequest(stage.colony.getID(), Ask.YEAR, 0), year(0)));
        return ((Year) ChronicleAnswer.STREAM_CODEC.decode(buf).page()).seasons().getFirst().lines();
    }

    /** "They named me Worker of the Year" is nobody's once somebody else writes: the book adds the fact, with the name. */
    @Test
    void whatAChroniclerWroteOfThemselvesSaysWhoTheyWere() throws Exception {
        old(3);
        write(Kind.FAIR, null, 1);
        write(Kind.TOURNAMENT, null, 2);
        write(Kind.HELPED, null, 1, 2);
        write(Kind.RECONCILED, null, 3, 1);
        days(1);
        stage.chronicle.hand(stage.colony, who(2));
        days(1);
        dies(2, OptionalInt.empty());
        List<Line> lines = sent();
        assertEquals(List.of("fact.fair Colonist 1", "fact.helped Colonist 1 Colonist 2", "fact.reconciled Colonist 3 Colonist 1",
                "fact.handed Colonist 1 Colonist 2", "fact.handed Colonist 2 Colonist 1"), facts(lines.stream().filter(Line::unnamed).toList()));
        assertTrue(lines.stream().anyMatch(line -> line.kind() == Kind.TOURNAMENT && !line.unnamed()), "others are named in the words");
    }

    /** Every kind has words for each of those it happened to. */
    @Test
    void eachOfThoseItHappenedToHasTheirOwnSideOfIt() throws Exception {
        old(3);
        write(Kind.BORN, null, 3, 1, 2);
        write(Kind.HELPED, null, 1, 2);
        write(Kind.RECONCILED, null, 1, 2);
        write(Kind.HANDED, null, 1, 2);
        write(Kind.SUCCESSOR, null, 2, 1);
        assertEquals(List.of("past.child Colonist 3", "past.helped Colonist 2", "past.reconciled Colonist 2", "past.handed Colonist 2", "past.took_over Colonist 2"),
                facts(past(1).lines()));
        assertEquals(List.of("past.child Colonist 3", "past.settled Colonist 1", "past.reconciled Colonist 1", "past.took_over Colonist 1", "past.handed Colonist 1"),
                facts(past(2).lines()));
        assertEquals(List.of("past.born"), facts(past(3).lines()));
    }

    @ParameterizedTest
    @EnumSource(Ask.class)
    void whoeverHasNoPlaceInTheColonyIsToldNothing(Ask what) throws Exception {
        old(3);
        days(30);
        for (int rank : List.of(IPermissions.NEUTRAL_RANK_ID, IPermissions.HOSTILE_RANK_ID)) {
            stage.rank(rank);
            assertNull(ask(what, 1));
        }
        stage.rank(IPermissions.OWNER_RANK_ID);
        assertEquals(0, pages.unread(stage.colony, stage.player.getUUID()), "nor is it taken for read");
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertTrue(what == Ask.SEEN || ask(what, 1) != null, "a friend may read");
    }

    @Test
    void whatIsNotThereHasNoPage() throws Exception {
        old(3);
        for (int year : List.of(-1, 2, Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            assertNull(ask(Ask.YEAR, year), "year " + year);
        }
        for (int number : List.of(0, -1, 99, Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            assertNull(ask(Ask.PAST, number), "number " + number);
        }
        for (Ask what : Ask.values()) {
            assertNull(pages.page(null, stage.player, what, 1), "the colony is gone");
        }
    }

    @Test
    void theStarComesWithTheEndOfASeasonAndGoesOnceItIsRead() throws Exception {
        old(3);
        UUID alex = stage.player.getUUID();
        assertEquals(-1, stage.book.contents(stage.player).chronicle().unread());
        days(23);
        assertEquals(-1, pages.unread(stage.colony, alex), "its last day");
        days(1);
        assertEquals(new MayorBook.Chronicle(stage.colony.getID(), 0), stage.book.contents(stage.player).chronicle());
        ask(Ask.SEEN, 0);
        assertEquals(-1, pages.unread(stage.colony, alex));
        assertEquals(0, pages.unread(stage.colony, UUID.randomUUID()), "another player's book");
        days(48);
        assertEquals(2, pages.unread(stage.colony, alex), "the last of the two");
        ask(Ask.SEEN, 0);
        assertEquals(2, pages.unread(stage.colony, alex), "an older one again");
        ask(Ask.SEEN, Integer.MAX_VALUE);
        assertEquals(-1, pages.unread(stage.colony, alex));
        days(24);
        assertEquals(3, pages.unread(stage.colony, alex), "nobody reads ahead");
    }

    @Test
    void whatWasReadIsSavedAndGoesWithTheColony() throws Exception {
        old(3);
        UUID alex = stage.player.getUUID();
        BookNewsData data = new BookNewsData();
        stage.news.attach(data);
        days(24);
        ask(Ask.SEEN, 0);
        stage.news.attach(BookNewsData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY));
        assertEquals(-1, pages.unread(stage.colony, alex));
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        stage.chronicle.look(stage.colony);
        // Its calendar begins anew.
        days(25);
        assertEquals(0, pages.unread(stage.colony, alex), "another colony of the number");
    }

    @Test
    void everyAnswerArrivesAsItWasSent() throws Exception {
        founded(5);
        days(30);
        dies(3, OptionalInt.of(1));
        dies(4, OptionalInt.empty());
        write(Kind.BEST_FRIEND, stage.player.getUUID(), 2);
        for (Ask what : List.of(Ask.YEAR, Ask.FORMER, Ask.PAST)) {
            ChroniclePages.Page page = ask(what, what == Ask.YEAR ? 1 : 2);
            assertFalse(page == null);
            assertTrue(size(new ChronicleAnswer(new ChronicleRequest(1, what, 2), page)) > 10);
        }
        Departed last = ((Former) ask(Ask.FORMER, 0)).all().getFirst();
        assertEquals("Colonist 4", last.name());
        size(new ChronicleAnswer(new ChronicleRequest(1, Ask.PAST, -5), null));
        // One of whom nobody knows when they died.
        size(new ChronicleAnswer(new ChronicleRequest(1, Ask.FORMER, 0), new Former(List.of(new Departed(3, "Ann", "", null)))));
        size(new ChronicleAnswer(new ChronicleRequest(1, Ask.PAST, 3), new ChroniclePages.Past(3, "Ann", true, "", null, null, List.of())));
    }

    // A village older than its chronicle

    /** On day 130 of its calendar, which knows this much of it. */
    private void older(String settled, String departed, String held) throws Exception {
        open(2);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        stage.calendar.attach(CalendarData.factory().deserializer().apply(TagParser.parseTag(("{formatVersion: 3, births: {}, settled: {%s}, known: [], greeted: {}, "
                + "colonies: {'%s': {day: 130, yearOf: 2, departed: [%s], chronicle: [%s]}}}").formatted(settled, Stage.COLONY, departed, held)), RegistryAccess.EMPTY));
        stage.chronicle.look(stage.colony);
    }

    private static String departed(String name, int day, int born) {
        return "{id: %s, name: '%s', citizen: '', job: 'com.minecolonies.job.farmer', born: %d, day: %d}"
                .formatted(NbtUtils.createUUID(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8))), name, born, day);
    }

    private static String held(String holiday, String event, String name) {
        return "{year: 1, holiday: '%s', event: '%s', names: ['%s', 'job', 'kind', 'Alex']}".formatted(holiday, event, name);
    }

    private Departed former(String name) {
        return ((Former) ask(Ask.FORMER, 0)).all().stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void anOldVillageBeginsWithTheIntroduction() throws Exception {
        older("", "", "");
        assertEquals(new MayorBook.Date(1, 11, 2), year(0).begins());
        Season summer = year(0).seasons().get(1);
        assertEquals(List.of("fact.old_village"), facts(summer.lines()));
        assertEquals(Kind.OLD_VILLAGE, summer.lines().getFirst().kind());
        assertEquals(1, summer.lines().getFirst().words().size(), "in the chronicler's own words");
        assertEquals(State.BEFORE, year(0).seasons().getFirst().state());
        size(new ChronicleAnswer(new ChronicleRequest(1, Ask.YEAR, 0), year(0)));
    }

    @Test
    void whatIsRestoredIsToldAsAFact() throws Exception {
        older("'%s:2': {day: 40, grown: 0b, guessed: 0b}".formatted(Stage.COLONY), departed("Old Tom", 20, 30), "");
        assertEquals(1, year(0).first(), "the year before the chronicle is there to read");
        Season spring = year(1).seasons().getFirst();
        assertEquals(State.OVER, spring.state());
        assertEquals(List.of("fact.died Old Tom"), facts(spring.lines()));
        assertEquals(List.of(), spring.lines().getFirst().words());
        assertEquals(List.of(), spring.end());
        assertEquals(-1, spring.residents(), "nobody counted them");
        assertEquals(State.BEFORE, year(1).seasons().get(1).state(), "an arrival is in the colonist's own past alone");
        assertEquals(List.of("past.arrived"), facts(past(number(2)).lines()));
        Past tom = past(former("Old Tom").number());
        assertEquals(List.of("past.died"), facts(tom.lines()));
        assertEquals(List.of(), tom.lines().getFirst().words());
    }

    @Test
    void aDeathNobodyKnowsTheDayOfHasNoDate() throws Exception {
        older("", departed("Ann Gray", -1, -1) + ", " + departed("Old Tom", 20, 30), held("remembrance", "remembrance.lit", "Ann Gray"));
        assertNull(former("Ann Gray").died());
        Past ann = past(former("Ann Gray").number());
        assertTrue(ann.dead());
        assertNull(ann.died());
        assertEquals(List.of("past.candle"), facts(ann.lines()));
        assertEquals(new MayorBook.Date(0, 21, 1), former("Old Tom").died());
        assertEquals(new MayorBook.Date(0, 21, 1), past(former("Old Tom").number()).died());
    }

    @Test
    void theDeadHaveTheirBirthdayIfItIsKnown() throws Exception {
        older("", departed("Ann Gray", 21, -1) + ", " + departed("Old Tom", 20, 30), "");
        Past tom = past(former("Old Tom").number());
        assertEquals(new MayorBook.Date(1, 7, 1), tom.born());
        assertNull(past(former("Ann Gray").number()).born());
        assertNull(past(number(1)).born(), "the living tell theirs to their friends");
        size(new ChronicleAnswer(new ChronicleRequest(1, Ask.PAST, tom.number()), tom));
    }

    @Test
    void whoIsOnlyANameLeadsNowhere() throws Exception {
        older("", departed("Old Tom", 20, 30), held("fair", "fair.won", "Rowan Hale") + ", " + held("tournament", "tournament.winner", "Colonist 1"));
        Season summer = year(1).seasons().get(1);
        assertEquals(List.of("fact.fair Rowan Hale", "fact.tournament Colonist 1"), facts(summer.lines()));
        assertEquals(List.of(), links(summer.lines().getFirst().fact()));
        assertEquals(List.of(Integer.toString(number(1))), links(summer.lines().getLast().fact()));
        assertEquals(List.of("Old Tom"), ((Former) ask(Ask.FORMER, 0)).all().stream().map(Departed::name).toList());
        int rowan = IntStream.range(1, 10).filter(one -> stage.chronicle.person(Stage.COLONY, one).filter(who -> who.name().equals("Rowan Hale")).isPresent())
                .findFirst().orElseThrow();
        assertNull(ask(Ask.PAST, rowan), "not even if somebody asks by the number");
    }
}
