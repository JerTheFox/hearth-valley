package me.bytefox.hearthvalley.needs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class NeedsDataTest {
    private static final ColonyKey FIRST = new ColonyKey(1, Level.OVERWORLD);
    private static final ColonyKey SECOND = new ColonyKey(2, Level.OVERWORLD);
    private static final UUID ALEX = new UUID(1, 2);

    private static NeedsData reloaded(NeedsData data) {
        return NeedsData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
    }

    @Test
    void waitsAndWhatWasPutAsideOutliveARestart() {
        NeedsData data = new NeedsData();
        data.waiting(FIRST, Set.of("request:a"), 4);
        data.snooze(ALEX, FIRST, "homeless|citizen:3", 24100, 100);
        NeedsData after = reloaded(data);
        assertEquals(4, after.since(FIRST, "request:a", 50));
        assertEquals(24100, after.snoozed(ALEX, FIRST, "homeless|citizen:3"));
    }

    @Test
    void whatNoLongerWaitsIsLetGo() {
        NeedsData data = new NeedsData();
        data.waiting(FIRST, Set.of("request:a"), 1);
        data.waiting(SECOND, Set.of("request:a"), 1);
        data.waiting(FIRST, Set.of(), 2);
        assertEquals(9, data.since(FIRST, "request:a", 9), "asked anew");
        assertEquals(1, data.since(SECOND, "request:a", 9), "another colony's stays");
    }

    /** Format 1 counted waits in ticks from the first look at the book, and put all the homeless aside as one. */
    @Test
    void aFileOfTheFirstFormatKeepsWhatWasPutAside() {
        CompoundTag old = new CompoundTag();
        CompoundTag waits = new CompoundTag();
        waits.putLong(FIRST + "|request:a", 123456);
        old.put("waits", waits);
        CompoundTag aside = new CompoundTag();
        aside.putLong(ALEX + "|" + FIRST + "|sick_no_healer|citizen:2", 24100);
        aside.putLong(ALEX + "|" + FIRST + "|homeless|colony", 24100);
        old.put("snoozed", aside);
        old.putInt("formatVersion", 1);
        CompoundTag now = DataVersions.read(NeedsData.NAME, old, NeedsData.VERSION, NeedsData::daysAndPeople);
        assertEquals(2, now.getInt("formatVersion"));
        assertEquals(Set.of(), now.getCompound("waits").getAllKeys(), "ticks aren't days: counted anew from the next morning");
        assertEquals(Set.of(ALEX + "|" + FIRST + "|sick_no_healer|citizen:2"), now.getCompound("snoozed").getAllKeys());
    }

    @Test
    void aDeletedColonyTakesOnlyItsOwn() {
        NeedsData data = new NeedsData();
        data.waiting(FIRST, Set.of("request:a"), 1);
        data.snooze(ALEX, FIRST, "sick_no_healer|citizen:2", 24100, 100);
        data.snooze(ALEX, SECOND, "sick_no_healer|citizen:1", 24100, 100);
        data.forget(FIRST);
        assertEquals(9, data.since(FIRST, "request:a", 9));
        assertEquals(0, data.snoozed(ALEX, FIRST, "sick_no_healer|citizen:2"));
        assertEquals(24100, data.snoozed(ALEX, SECOND, "sick_no_healer|citizen:1"));
    }
}
