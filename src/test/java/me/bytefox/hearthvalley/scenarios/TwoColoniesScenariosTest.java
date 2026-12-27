package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.book.OpenBooks;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * MineColonies numbers the colonies of each dimension on their own: colony 1 of the overworld and colony 1 of the Nether
 * are two colonies, and nothing the mod keeps for one shows in the other.
 */
class TwoColoniesScenariosTest {
    private Stage stage;
    private IColony nether;
    private ICitizenData tom;
    private ICitizenData ann;
    private final List<ICitizenData> netherPeople = new ArrayList<>();
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott");
        nether = stage.another(Stage.COLONY_ID, Level.NETHER, netherPeople, "Kim Lee", "Rowan Hale");
        tom = stage.citizens.get(0);
        ann = stage.citizens.get(1);
        alex = stage.player.getUUID();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void whatIsKeptOfColonistsIsKeptApart() {
        stage.calendar.next(stage.colony);
        stage.calendar.next(nether);
        stage.friendship.change(tom, alex, 65);
        stage.bonds.nudge(tom, ann, 45);
        stage.grief.mourn(tom, ann, 3);
        stage.birthdays.learn(tom, alex);
        ICitizenData kim = netherPeople.get(0);
        assertEquals(0, stage.friendship.rapport(kim, alex), "friendship");
        assertEquals(0, stage.bonds.rapport(kim, netherPeople.get(1)), "bonds");
        assertFalse(stage.grief.grieving(kim), "grief");
        assertFalse(stage.birthdays.knows(kim, alex), "a known birthday");
    }

    @Test
    void eachColonyHasItsOwnCalendarNewsAndLetters() {
        stage.calendar.next(stage.colony);
        stage.friendship.change(tom, alex, 65);
        stage.letters.writeNow(tom, alex, "common");
        var home = stage.book.contents(stage.player, stage.colony);
        assertEquals(1, home.letters().size());
        assertFalse(home.villages().get(0).today().isEmpty(), "news of the friendship");
        var other = stage.book.contents(stage.player, nether);
        assertNull(other.calendars().get(0).date(), "the calendar of the colony in the Nether hasn't begun");
        assertTrue(other.letters().isEmpty(), "letters: " + other.letters());
        assertTrue(other.villages().get(0).today().isEmpty(), "news: " + other.villages().get(0).today());
    }

    @Test
    void deletingOneLeavesTheOther() {
        stage.calendar.next(stage.colony);
        stage.calendar.next(nether);
        ICitizenData kim = netherPeople.get(0);
        stage.friendship.change(tom, alex, 65);
        stage.friendship.change(kim, alex, 65);
        stage.letters.writeNow(tom, alex, "common");
        stage.letters.writeNow(kim, alex, "common");
        stage.events.post(new ColonyDeleted(ColonyKey.of(nether)));
        assertEquals(65, stage.friendship.rapport(tom, alex));
        assertEquals(0, stage.friendship.rapport(kim, alex));
        assertTrue(stage.calendar.date(Stage.COLONY).isPresent());
        assertTrue(stage.calendar.date(ColonyKey.of(nether)).isEmpty());
        assertEquals(List.of("Tom Abbott"), stage.letters.of(alex).stream().map(letter -> letter.author()).toList());
    }

    @Test
    void theBookInHandSaysWhichOfTheTwoIsMeant() {
        OpenBooks books = new OpenBooks();
        assertEquals(Stage.COLONY, books.colony(stage.player, Stage.COLONY_ID), "no book opened yet: the player's dimension");
        books.opened(stage.player, nether);
        assertEquals(ColonyKey.of(nether), books.colony(stage.player, Stage.COLONY_ID), "the Nether's book, read in the overworld");
        assertEquals(new ColonyKey(7, Level.OVERWORLD), books.colony(stage.player, 7));
    }
}
