package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.book.Chroniclers.Writer;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.network.ChroniclerAnswer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Whom the mayor's book offers as a chronicler, and what comes of picking one who is no longer what the page said. */
class ChroniclerChoiceScenariosTest {
    private static final int YEAR = 4 * 24;

    private Stage stage;
    private Chroniclers chroniclers;

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private void open(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        chroniclers = stage.parts.chronicles.chroniclers;
        stage.chronicle.attach(new ChronicleData());
        stage.raid(false);
        stage.calendar.next(stage.colony);
        stage.chronicle.look(stage.colony);
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private int number(int id) {
        return stage.chronicle.person(who(id)).number();
    }

    private Chroniclers.Page page() {
        return chroniclers.page(stage.colony, stage.player);
    }

    private Handed hand(int number) {
        return stage.chronicle.hand(stage.player, stage.colony, number);
    }

    private String writes() {
        return stage.chronicle.chronicler(Stage.COLONY).orElseThrow().name();
    }

    private void dies(int id) {
        ICitizenData dead = who(id);
        stage.citizens.remove(dead);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    @Test
    void theLongestHereComeFirstAndChildrenAreLeftOut() throws Exception {
        open(3);
        when(who(2).isChild()).thenReturn(true);
        IntStream.range(0, YEAR).forEach(day -> stage.calendar.next(stage.colony));
        ICitizenData newcomer = stage.newcomer(4, "Aaron Abel");
        stage.chronicle.arrived(newcomer, CitizenAddedSource.HIRED);
        stage.personalities.setArchetype(newcomer, "grumbler");
        Chroniclers.Page page = page();
        assertEquals(List.of("Colonist 1", "Colonist 3", "Aaron Abel"), page.writers().stream().map(Writer::name).toList());
        assertEquals(number(1), page.chronicler());
        assertTrue(page.may());
        Writer last = page.writers().getLast();
        assertEquals("grumbler", last.character());
        assertEquals(2, last.year());
        assertEquals(0, page.writers().getFirst().year(), "there before the chronicle: nobody knows since when");
        assertTrue(((TranslatableContents) last.sample().getContents()).getKey().startsWith("hearthvalley.line.chronicle.sample.grumbler.1"));
    }

    @Test
    void theFirstSettlersAreHereSinceTheFounding() throws Exception {
        stage = new Stage();
        chroniclers = stage.parts.chronicles.chroniclers;
        stage.chronicle.attach(new ChronicleData());
        stage.raid(false);
        stage.chronicle.founded(stage.colony);
        stage.calendar.next(stage.colony);
        stage.chronicle.arrived(stage.newcomer(1, "Colonist 1"), CitizenAddedSource.INITIAL);
        assertEquals(1, page().writers().getFirst().year());
    }

    @ParameterizedTest
    @ValueSource(ints = {IPermissions.OWNER_RANK_ID, IPermissions.OFFICER_RANK_ID, IPermissions.FRIEND_RANK_ID, IPermissions.NEUTRAL_RANK_ID, IPermissions.HOSTILE_RANK_ID})
    void aFriendReadsAndAStrangerIsToldNothing(int rank) throws Exception {
        open(2);
        stage.rank(rank);
        boolean may = rank == IPermissions.OWNER_RANK_ID || rank == IPermissions.OFFICER_RANK_ID;
        if (may || rank == IPermissions.FRIEND_RANK_ID) {
            assertEquals(may, page().may());
            assertEquals(2, page().writers().size());
        } else {
            assertNull(page());
        }
        // Whatever their client says.
        assertEquals(may ? Handed.DONE : Handed.NOT_ALLOWED, hand(number(2)));
        assertEquals(may ? "Colonist 2" : "Colonist 1", writes());
    }

    @Test
    void theColonyIsGone() throws Exception {
        open(1);
        assertNull(chroniclers.page(null, stage.player));
    }

    /** Their number in MineColonies goes to a newcomer: the chronicle isn't handed to somebody nobody picked. */
    @Test
    void whoDiedMeanwhileIsNotHereThoughANewcomerHasTheirNumber() throws Exception {
        open(3);
        int picked = number(2);
        dies(2);
        stage.chronicle.arrived(stage.newcomer(2, "Mia Kerr"), CitizenAddedSource.HIRED);
        assertEquals(Handed.NOT_HERE, hand(picked));
        assertEquals("Colonist 1", writes());
        assertEquals(List.of("Colonist 1", "Colonist 3", "Mia Kerr"), page().writers().stream().map(Writer::name).toList());
        assertEquals(Handed.NOT_HERE, hand(999));
        assertEquals(Handed.NOT_HERE, hand(-1));
    }

    @Test
    void theChroniclerChangedMeanwhile() throws Exception {
        open(3);
        assertEquals(Handed.DONE, hand(number(3)));
        assertEquals(Handed.ALREADY, hand(number(3)));
        dies(3);
        assertEquals("Colonist 1", writes(), "the eldest took it up");
        assertEquals(number(1), page().chronicler());
        when(who(2).isChild()).thenReturn(true);
        assertEquals(Handed.CHILD, hand(number(2)));
    }

    @Test
    void withChildrenAloneThereIsNobodyToPick() throws Exception {
        stage = new Stage("Colonist 1");
        chroniclers = stage.parts.chronicles.chroniclers;
        when(who(1).isChild()).thenReturn(true);
        stage.chronicle.attach(new ChronicleData());
        stage.chronicle.look(stage.colony);
        assertEquals(new Chroniclers.Page(0, true, List.of()), page());
    }

    @Test
    void aHundredAndFiftyOfThemArriveAsTheyWereSent() throws Exception {
        open(150);
        ChroniclerAnswer answer = new ChroniclerAnswer(1, 5, Handed.NOT_HERE, page());
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ChroniclerAnswer.STREAM_CODEC.encode(buf, answer);
        assertTrue(buf.writerIndex() < 64 * 1024, buf.writerIndex() + " bytes");
        assertEquals(answer, ChroniclerAnswer.STREAM_CODEC.decode(buf));
        for (ChroniclerAnswer bare : List.of(new ChroniclerAnswer(1, 0, null, null), new ChroniclerAnswer(1, 0, null, new Chroniclers.Page(0, false, List.of())))) {
            ChroniclerAnswer.STREAM_CODEC.encode(buf, bare);
            assertEquals(bare, ChroniclerAnswer.STREAM_CODEC.decode(buf));
        }
        assertEquals(0, buf.readableBytes());
    }
}
