package me.bytefox.hearthvalley.village;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** The mayors' talks with the colony over the last four weeks of play: what counts and for how long. */
class MayorTalksTest {
    private static final ColonyKey COLONY = new ColonyKey(1, Level.OVERWORLD);
    private final MayorTalks talks = new MayorTalks(() -> CohesionTable.DEFAULT);

    private void days(int days) {
        for (int i = 0; i < days; i++) {
            talks.newDay(COLONY);
        }
    }

    @Test
    void fiveDifferentPeopleADayCount() {
        for (int citizen = 1; citizen <= 8; citizen++) {
            talks.talked(COLONY, citizen);
        }
        assertEquals(5, talks.count(COLONY));
        days(1);
        talks.talked(COLONY, 8);
        assertEquals(6, talks.count(COLONY));
    }

    @Test
    void theSamePersonCountsOnceADayAndTwiceAWeek() {
        for (int day = 0; day < 7; day++) {
            talks.talked(COLONY, 1);
            talks.talked(COLONY, 1);
            days(1);
        }
        assertEquals(2, talks.count(COLONY), "the first two days of the week");
        talks.talked(COLONY, 1);
        assertEquals(3, talks.count(COLONY), "the first of them is a week old");
    }

    @Test
    void aTalkCountsForFourWeeks() {
        talks.talked(COLONY, 1);
        days(27);
        assertEquals(1, talks.count(COLONY));
        days(1);
        assertEquals(0, talks.count(COLONY));
    }

    @Test
    void theyAreKeptWithTheWorldAndGoWithTheColony() {
        VillageData data = new VillageData();
        talks.attach(data);
        talks.talked(COLONY, 1);
        days(1);
        talks.talked(COLONY, 2);
        MayorTalks loaded = new MayorTalks(() -> CohesionTable.DEFAULT);
        VillageData again = VillageData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        loaded.attach(again);
        assertEquals(2, loaded.count(COLONY));
        loaded.talked(COLONY, 2);
        assertEquals(2, loaded.count(COLONY), "today's still today's");
        again.forget(COLONY);
        assertEquals(0, loaded.count(COLONY));
    }

    @Test
    void someoneBroughtBackKeepsTheirTalks() {
        VillageData data = new VillageData();
        talks.attach(data);
        talks.talked(COLONY, 1);
        data.move(COLONY.prefix() + 1, COLONY.prefix() + 7);
        talks.talked(COLONY, 7);
        assertEquals(1, talks.count(COLONY), "the same person, today");
    }

    @Test
    void anotherColonistWithTheSameIdStartsAnew() {
        VillageData data = new VillageData();
        talks.attach(data);
        talks.talked(COLONY, 1);
        days(1);
        talks.talked(COLONY, 1);
        data.removeIf(key -> key.equals(COLONY.prefix() + 1));
        assertEquals(2, talks.count(COLONY), "the talks with someone gone still happened");
        days(1);
        talks.talked(COLONY, 1);
        assertEquals(3, talks.count(COLONY));
    }
}
