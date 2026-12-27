package me.bytefox.hearthvalley.scenarios;

import static me.bytefox.hearthvalley.calendar.HolidayActivities.TITLES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.admin.Hands;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.debug.Debug;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What /hearthvalley and /hvdebug do to the colony: a colonist found, friendship and character set, tastes taught, the week reset. */
class DebugScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;
    private Hands hands;
    private Debug debug;
    private final List<GiftGiven> given = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        hands = new Hands(stage.personalities, stage.friendship, stage.gifts);
        debug = new Debug(stage.talk);
        stage.events.on(GiftGiven.class, given::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void aColonistIsFoundByIdOrByName() {
        assertEquals(List.of(darcy), CommandKit.matching(stage.colony, "1"));
        assertEquals(List.of(darcy), CommandKit.matching(stage.colony, "darcy"));
        assertEquals(List.of(darcy), CommandKit.matching(stage.colony, "Darcy Abbott"));
        assertTrue(CommandKit.matching(stage.colony, "nobody").isEmpty());
    }

    @Test
    void friendshipIsSetToTheValueAsked() {
        hands.setRapport(darcy, alex, 65);
        assertEquals(65, stage.friendship.rapport(darcy, alex));
        hands.setRapport(darcy, alex, -30);
        assertEquals(-30, stage.friendship.rapport(darcy, alex));
    }

    @Test
    void theCharacterChanges() {
        hands.setCharacter(darcy, "grumbler");
        assertEquals("grumbler", stage.personalities.archetype(darcy).id());
    }

    @Test
    void allTastesCanBeLearnedAtOnce() {
        int all = stage.gifts.likes(darcy).size();
        assertEquals(all, hands.learnAll(darcy, alex));
        assertEquals(all, stage.gifts.known(darcy, alex).size());
        assertTrue(stage.gifts.tellLike(darcy, alex).isEmpty());
    }

    @Test
    void aTitleIsGivenShownAndTaken() {
        ICitizenData hunter = stage.citizens.get(1);
        List<TitleReceived> received = new ArrayList<>();
        stage.events.on(TitleReceived.class, received::add);
        assertFalse(stage.honors.giveNow(darcy, "fair", TITLES.get("fair")), "the calendar hasn't begun");
        stage.calendar.set(stage.colony, 1, 5);
        for (String title : List.of("fair", "tournament", "founding.pupil", "founding.mentor")) {
            assertTrue(stage.honors.giveNow(darcy, title, TITLES.get(title)));
        }
        assertEquals(List.of("Darcy Abbott: fair, days left 96", "Darcy Abbott: founding.mentor, days left 24",
                "Darcy Abbott: founding.pupil, days left 24", "Darcy Abbott: tournament, days left 96"), stage.honors.state(stage.colony));
        assertEquals(new TitleReceived(darcy, "fair", null), received.getFirst());
        assertEquals(4, received.size());
        assertTrue(stage.honors.giveNow(hunter, "fair", TITLES.get("fair")));
        assertTrue(stage.honors.giveNow(hunter, "founding.pupil", TITLES.get("founding.pupil")));
        assertEquals(List.of("founding.pupil", "fair").stream().sorted().toList(), stage.honors.titles(hunter));
        assertEquals(List.of("founding.mentor", "founding.pupil", "tournament"), stage.honors.titles(darcy), "one Craftsperson, many pupils");
        assertTrue(stage.honors.takeNow(darcy, "tournament"));
        assertFalse(stage.honors.takeNow(darcy, "tournament"), "they have it no more");
        assertFalse(stage.honors.takeNow(darcy, "fair"), "it is another's");
        stage.calendar.next(stage.colony);
        assertEquals(List.of("Hunter Casey: fair, days left 95", "Darcy Abbott: founding.mentor, days left 23", "Darcy Abbott: founding.pupil, days left 23",
                "Hunter Casey: founding.pupil, days left 23"), stage.honors.state(stage.colony));
        assertEquals(6, received.size(), "taking one isn't told");
    }

    @Test
    void withHolidaysSwitchedOffThereAreNoTitles() {
        stage.calendar.next(stage.colony);
        stage.honors.on(() -> false);
        assertFalse(stage.honors.giveNow(darcy, "fair", TITLES.get("fair")));
        assertEquals(List.of(), stage.honors.state(stage.colony));
    }

    @Test
    void theFairShowsItsNomineesAndItsWinner() {
        assertEquals("", stage.fair.state(stage.colony, alex), "no fair today");
        stage.job(darcy, "farmer");
        stage.job(stage.citizens.get(1), "miner");
        stage.calendar.set(stage.colony, 1, 1);
        String before = stage.fair.state(stage.colony, alex);
        assertTrue(before.startsWith("fair: nobody chosen, nominees [") && before.contains("Darcy Abbott=") && before.contains("Hunter Casey="), before);
        String option = stage.talk.options(darcy, alex).stream().filter(one -> one.startsWith("fair.best:")).findFirst().orElseThrow();
        assertTrue(debug.say(stage.player, darcy, option).orElseThrow().startsWith("praise.fair ("));
        assertTrue(stage.fair.state(stage.colony, alex).startsWith("fair: winner Darcy Abbott, nominees ["));
        assertEquals(Optional.empty(), debug.say(stage.player, darcy, option), "once");
    }

    @Test
    void whatTheMenuOffersIsShownWithItsChoices() {
        stage.calendar.set(stage.colony, 0, 6);
        assertTrue(debug.options(darcy, alex).contains("bouquet -> bouquet.for:2:stranger:Hunter Casey"), debug.options(darcy, alex).toString());
        assertTrue(debug.say(stage.player, darcy, "bouquet.for:2:stranger:Hunter Casey").isPresent());
        assertEquals(Optional.empty(), debug.say(stage.player, darcy, "comfort"), "they mourn nobody");
    }

    @Test
    void thePlayersLettersAreShownWithTheirColony() {
        assertEquals(List.of(), stage.letters.state(alex));
        stage.calendar.next(stage.colony);
        stage.letters.writeNow(darcy, alex, "none");
        assertEquals(1, stage.letters.state(alex).size());
        String letter = stage.letters.state(alex).getFirst();
        assertTrue(letter.contains(" 1@minecraft/overworld, Darcy Abbott, day 0, unread, ") && letter.endsWith(", no present"), letter);
    }

    @Test
    void theWeeksGiftsStartOver() {
        for (int i = 0; i < 2; i++) {
            stage.gifts.gave(darcy, alex, Map.of(new ItemStack(Items.CAKE), 1));
        }
        hands.resetWeek(darcy, alex);
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(Items.CAKE), 1));
        assertTrue(given.get(2).counted(), "the third gift after the reset didn't count");
    }
}
