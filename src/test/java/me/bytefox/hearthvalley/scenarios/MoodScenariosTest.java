package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.mood.ColonyMoods;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.mood.Mood;
import me.bytefox.hearthvalley.mood.MoodTable;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What happens in the colony stirs its mood: a raid, a death, an outbreak, a colony unhappy for long. */
class MoodScenariosTest {
    private static final long DAY = 24000;
    private Stage stage;
    private ColonyMoods moods;
    private ColonyWatch watch;
    private long now;
    private final List<IColonyEventDescription> log = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        MoodTable table = MoodTable.parse(ContentLibrary.bundled(MoodTable.FILE));
        moods = new ColonyMoods(() -> table, () -> now, stage.events);
        watch = new ColonyWatch(moods, () -> now, stage.grief::mourners, stage.feed);
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        watch.check(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** The watch looks every five seconds for {@code ticks}. */
    private void watchFor(long ticks) {
        for (long end = now + ticks; now < end; now += ColonyWatch.CHECK_TICKS) {
            watch.check(stage.colony);
        }
    }

    @Test
    void aRaidBringsPanicForAsLongAsItLastsThenRelief() {
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        watchFor(DAY / 8);
        assertEquals(Mood.PANIC, moods.leading(stage.colony).mood());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        watchFor(200);
        assertEquals(Mood.RELIEF, moods.leading(stage.colony).mood(), "the panic is over with the raid");
    }

    @Test
    void aDeathInTheColonyBringsMourning() {
        ICitizenEventDescription died = mock(ICitizenEventDescription.class);
        when(died.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_died"));
        when(died.getCitizenName()).thenReturn("Old Tom");
        log.add(died);
        watch.check(stage.colony);
        assertEquals(Mood.GRIEF, moods.leading(stage.colony).mood());
        assertEquals(List.of("Old Tom"), moods.leading(stage.colony).names());
        assertEquals(List.of("death"), stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.kind()).toList());
    }

    @Test
    void whatHappenedBeforeTheServerStartedIsntNews() {
        ColonyWatch fresh = new ColonyWatch(moods, () -> now, stage.grief::mourners, stage.feed);
        ICitizenEventDescription died = mock(ICitizenEventDescription.class);
        when(died.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_died"));
        log.add(died);
        fresh.check(stage.colony);
        assertEquals(Mood.CALM, moods.leading(stage.colony).mood());
    }

    @Test
    void oneIllColonistInABigColonyIsJustLife() {
        for (int id = 10; id < 17; id++) {
            stage.newcomer(id, "Newcomer " + id);
        }
        when(stage.citizens.get(0).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        watchFor(DAY / 4);
        assertEquals(Mood.CALM, moods.leading(stage.colony).mood(), "one in ten is ill: the healer's business");
    }

    @Test
    void anOutbreakWorriesTheColony() {
        ICitizenData darcy = stage.citizens.get(0);
        when(darcy.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        watchFor(DAY / 4);
        assertEquals(Mood.WORRY, moods.leading(stage.colony).mood());
    }

    @Test
    void aColonyUnhappyForHalfADayIsGlum() {
        when(stage.colony.getOverallHappiness()).thenReturn(4.0);
        watchFor(DAY / 4);
        assertEquals(Mood.CALM, moods.leading(stage.colony).mood(), "a bad hour is just that");
        watchFor(DAY / 4 + 200);
        assertEquals(Mood.GLOOM, moods.leading(stage.colony).mood());
    }

    @Test
    void homelessNewcomersAndMealTimeArentGloom() {
        when(stage.citizens.get(0).getHomeBuilding()).thenReturn(null);
        when(stage.citizens.get(1).getSaturation()).thenReturn(2.0);
        watchFor(DAY);
        assertEquals(Mood.CALM, moods.leading(stage.colony).mood());
    }
}
