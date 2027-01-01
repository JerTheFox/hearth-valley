package me.bytefox.hearthvalley.chronicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.Reopened;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** One piece of the chronicle is broken: the rest is read, and the file as it was is kept before the game writes over it. */
class DamagedChronicleFileTest {
    private static final ColonyKey COLONY = ColonyKey.parse("1@minecraft/overworld");
    @TempDir
    private Path folder;

    /** Everything there can be in one. */
    private static CompoundTag whole() {
        ChronicleData data = new ChronicleData();
        Book book = new Book(false, new CalendarDate(0, 24));
        book.day = new CalendarDate(30, 12);
        book.most = 25;
        book.chronicler = 2;
        Person tom = book.add("Tom", false, false, "");
        tom.died = 12;
        tom.seasonDays = 12;
        tom.job = "com.minecolonies.job.farmer";
        tom.departed = new UUID(1, 2);
        Person kim = book.add("Kim", true, true, COLONY + ":4");
        kim.seasonDays = 24;
        book.entries.addAll(List.of(new Entry(new CalendarDate(0, 24), Kind.FOUNDED, List.of(tom.number), null, 0, null),
                new Entry(new CalendarDate(3, 24), Kind.BORN_FIRST, List.of(kim.number, tom.number), null, 0, new Words(tom.number, "veteran", "born_first", 1)),
                new Entry(new CalendarDate(5, 24), Kind.DEFENDED, List.of(tom.number), new UUID(3, 4), 0, null),
                new Entry(new CalendarDate(12, 12), Kind.DIED_RAID, List.of(tom.number), null, 7, null)));
        data.books.put(COLONY, book);
        return data.save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private ChronicleData open(CompoundTag file) throws Exception {
        return Reopened.open(folder, ChronicleData.factory(), ChronicleData.NAME, file);
    }

    private boolean kept() {
        return Reopened.kept(folder, ChronicleData.NAME);
    }

    private static CompoundTag book(CompoundTag file) {
        return file.getCompound("colonies").getCompound(COLONY.toString());
    }

    private static List<String> kinds(ChronicleData data) {
        return data.books.get(COLONY).entries.stream().map(entry -> entry.kind().id()).toList();
    }

    @Test
    void aWholeFileIsReadWhole() throws Exception {
        assertEquals(whole(), open(whole()).save(new CompoundTag(), RegistryAccess.EMPTY));
        assertFalse(kept());
    }

    static Stream<Named<Consumer<CompoundTag>>> brokenOnes() {
        return Stream.of(of("no kind", one -> one.remove("kind")),
                of("a kind of tomorrow", one -> one.putString("kind", "tomorrow")),
                of("no day", one -> one.remove("day")),
                of("a day there can't be", one -> one.putInt("day", -24)),
                of("no people", one -> one.remove("people")),
                of("of nobody", one -> one.putIntArray("people", new int[0])),
                of("of somebody nobody knows", one -> one.putIntArray("people", new int[] {9})),
                of("of no mayor", one -> one.remove("mayor")));
    }

    private static Named<Consumer<CompoundTag>> of(String what, Consumer<CompoundTag> breaks) {
        return Named.of(what, breaks);
    }

    @ParameterizedTest
    @MethodSource("brokenOnes")
    void aBrokenEntryIsLeftOutAndTheOthersStay(Consumer<CompoundTag> breaks) throws Exception {
        CompoundTag file = whole();
        breaks.accept(book(file).getList("entries", Tag.TAG_COMPOUND).getCompound(2));
        assertEquals(List.of("founded", "born_first", "died_raid"), kinds(open(file)));
        assertTrue(kept());
    }

    /** The book names them one by one: with fewer than it takes its page wouldn't open. */
    @ParameterizedTest
    @EnumSource(Kind.class)
    void anEntryHasAllItIsAbout(Kind kind) throws Exception {
        int needed = switch (kind) {
            case FOUNDED, OLD_VILLAGE, PEOPLE, SEASON -> 0;
            case HELPED, QUARREL, RECONCILED, HANDED, SUCCESSOR -> 2;
            default -> 1;
        };
        for (int people = 0; people <= 2; people++) {
            CompoundTag file = whole();
            CompoundTag entry = book(file).getList("entries", Tag.TAG_COMPOUND).getCompound(2);
            entry.putString("kind", kind.id());
            entry.putIntArray("people", java.util.stream.IntStream.rangeClosed(1, people).toArray());
            assertEquals(people >= needed ? 4 : 3, kinds(open(file)).size(), people + " of them");
        }
    }

    /** The days the book itself goes by: with one before the calendar's first it wouldn't open, or would have seasons without end. */
    @ParameterizedTest
    @ValueSource(strings = {"since", "day"})
    void aBookOfAnImpossibleDayBeginsWithTheFirst(String key) throws Exception {
        CompoundTag file = whole();
        book(file).putInt(key, -24);
        ChronicleData data = open(file);
        assertEquals(4, kinds(data).size());
        assertEquals(0, book(data.save(new CompoundTag(), RegistryAccess.EMPTY)).getInt(key));
        assertTrue(kept());
    }

    /** A season of no days would be divided by: the day goes by the book's usual length instead. */
    @ParameterizedTest
    @ValueSource(ints = {0, -12})
    void aLengthThereCantBeIsTheBooksOwn(int days) throws Exception {
        CompoundTag file = whole();
        book(file).getList("entries", Tag.TAG_COMPOUND).getCompound(3).putInt("seasonDays", days);
        ChronicleData data = open(file);
        assertEquals(new CalendarDate(12, 24), data.books.get(COLONY).entries.get(3).date());
        assertTrue(kept());
    }

    /** From before lengths were kept, or with the book's own lost: nothing is taken for granted until somebody says how long it is. */
    @Test
    void aBookWithoutALengthGetsTheOneThereIs() throws Exception {
        CompoundTag file = whole();
        book(file).remove("seasonDays");
        ChronicleData data = open(file);
        assertFalse(data.knowsLength());
        data.length(18);
        assertEquals(new CalendarDate(5, 18), data.books.get(COLONY).entries.get(2).date());
        assertEquals(new CalendarDate(12, 12), data.books.get(COLONY).entries.get(3).date(), "it had its own");
        data.length(6);
        assertEquals(new CalendarDate(5, 18), data.books.get(COLONY).entries.get(2).date(), "once and for all");
    }

    /** Then what is told of them is lost too, but nobody else gets their number. */
    @Test
    void aBrokenPersonTakesOnlyTheirOwnAlong() throws Exception {
        CompoundTag file = whole();
        book(file).getList("people", Tag.TAG_COMPOUND).getCompound(1).remove("name");
        ChronicleData data = open(file);
        assertEquals(List.of("founded", "defended", "died_raid"), kinds(data));
        assertEquals(3, data.books.get(COLONY).add("Rowan", true, false, "").number());
        assertTrue(kept());
    }

    /** Nobody known writes: somebody else takes it up with the first look. */
    @Test
    void aChroniclerNobodyKnowsIsNone() throws Exception {
        CompoundTag file = whole();
        book(file).putInt("chronicler", 9);
        assertEquals(0, open(file).books.get(COLONY).chronicler);
        CompoundTag lost = whole();
        book(lost).getList("people", Tag.TAG_COMPOUND).getCompound(1).remove("name");
        assertEquals(0, open(lost).books.get(COLONY).chronicler);
        CompoundTag before = whole();
        book(before).remove("chronicler");
        assertEquals(0, open(before).books.get(COLONY).chronicler);
    }

    @Test
    void aBrokenColonyDoesntTakeTheOthersAlong() throws Exception {
        CompoundTag file = whole();
        file.getCompound("colonies").put("nowhere", new CompoundTag());
        assertEquals(4, kinds(open(file)).size());
        assertTrue(kept());
    }
}
