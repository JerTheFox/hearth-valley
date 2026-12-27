package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.voice.Airtime;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Two weeks and a bit of a colony of twelve: three workshops, six houses, a mayor who drops by each day, talks to a few,
 * gives a gift now and then, and walks past colonists who would like to say something. Nothing floods, nothing jumps,
 * nothing piles up. Run with {@code ./gradlew test -PwithSlow --tests '*ColonyWeek*'}.
 */
@Tag("slow")
class ColonyWeekScenariosTest {
    private static final int DAYS = 16;
    /** Ticks of each day the mayor spends in the colony. */
    private static final int VISIT = 1800;

    private Stage stage;
    private final Random random = new Random(7);

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray", "Mia Kerr", "Noe Gupta", "Elsa Crawley",
                "Idris Crawley", "Adair Asplin", "Teresa Kumar", "Brooke Kumar", "Landyn Gascoigne", "Janelle Gupta");
        List<IBuilding> workshops = List.of(mock(IBuilding.class), mock(IBuilding.class), mock(IBuilding.class));
        workshops.forEach(workshop -> when(workshop.getPosition()).thenReturn(net.minecraft.core.BlockPos.ZERO));
        List<IBuilding> houses = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            houses.add(mock(IBuilding.class));
        }
        for (int i = 0; i < stage.citizens.size(); i++) {
            ICitizenData citizen = stage.citizens.get(i);
            when(citizen.getWorkBuilding()).thenReturn(workshops.get(i % 3));
            when(citizen.getHomeBuilding()).thenReturn(houses.get(i / 2));
        }
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData anyone() {
        return stage.citizens.get(random.nextInt(stage.citizens.size()));
    }

    @Test
    void aFortnightInTheColony() throws Exception {
        List<Integer> chatAt = new ArrayList<>();
        List<Integer> cohesion = new ArrayList<>();
        // The first day's news: a quarrel and a friendship, old news by the end.
        stage.bonds.nudge(stage.citizens.get(0), stage.citizens.get(3), -45);
        stage.bonds.nudge(stage.citizens.get(1), stage.citizens.get(4), 45);
        assertEquals(2, stage.feed.recent(Stage.COLONY, 1).size());
        int tick = 0;
        for (int day = 0; day < DAYS; day++) {
            for (int i = 0; i < 3; i++) {
                stage.friendship.talked(anyone(), stage.player.getUUID());
            }
            for (int t = 0; t < VISIT; t++) {
                if (t % 60 == 0) {
                    stage.speech.remarkLine(anyone(), List.of(stage.player), Component.literal("Nice day for it."));
                }
                if (t % 900 == 450) {
                    stage.gifts.gave(anyone(), stage.player.getUUID(), Map.of(new ItemStack(Items.BREAD), 1));
                }
                int before = stage.chat.size();
                stage.runTicks(1);
                for (int n = before; n < stage.chat.size(); n++) {
                    chatAt.add(tick);
                }
                tick++;
            }
            stage.nextDay();
            cohesion.add(stage.cohesion.score(stage.colony).value());
            // The visits of different days are a day apart: a gap in the ticks keeps the minutes apart too.
            tick += Airtime.WINDOW;
        }

        // At most the remarks a minute allows, plus the two gifts' thanks of a visit.
        for (int i = 0; i < chatAt.size(); i++) {
            int from = chatAt.get(i);
            long inMinute = chatAt.stream().filter(at -> at >= from && at < from + Airtime.WINDOW).count();
            assertTrue(inMinute <= Airtime.REMARKS + 2, "lines in a minute from tick " + from + ": " + inMinute);
        }
        assertTrue(chatAt.size() >= DAYS, "the colony isn't silent either: " + chatAt.size());

        for (int i = 1; i < cohesion.size(); i++) {
            assertTrue(Math.abs(cohesion.get(i) - cohesion.get(i - 1)) <= 15, "cohesion by day: " + cohesion);
        }

        List<FeedEntry> feed = stage.feed.recent(Stage.COLONY, 100);
        assertTrue(feed.stream().allMatch(entry -> stage.day() - entry.day() <= Feed.KEEP_DAYS), "the feed keeps two weeks: " + feed);
        assertTrue(feed.size() <= 3 * stage.citizens.size(), "the feed doesn't pile up: " + feed.size());
        assertEquals(List.of(), stage.warnings);
    }
}
