package me.bytefox.hearthvalley.care;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/** The waits of care outlive a restart, go with the colonist, and don't pile up. */
class CareDataTest {
    private static final String TIM = "1@minecraft:overworld:4";
    private final UUID alex = UUID.randomUUID();
    private final UUID kate = UUID.randomUUID();

    private static CareData again(CareData data) {
        return CareData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
    }

    @Test
    void everyWaitIsSaved() {
        CareData data = new CareData();
        data.helped(TIM, alex, 100, 18100, 48100);
        data.spoke(TIM, alex, 100, 18200, 48200);
        data.rolled(alex, 7);
        data.cheered(TIM, alex, 7, 3);
        assertTrue(data.isDirty());
        data = again(data);
        assertTrue(data.waits(alex, 18099));
        assertFalse(data.waits(alex, 18100));
        assertTrue(data.rests(TIM, alex, 48099));
        assertFalse(data.rests(TIM, alex, 48100));
        assertTrue(data.heard(alex, 18199));
        assertTrue(data.said(TIM, 48199));
        assertFalse(data.said(TIM, 48200));
        assertTrue(data.rolledOn(alex, 7));
        assertFalse(data.rolledOn(alex, 8));
        assertTrue(data.cheeredSince(TIM, alex, 7));
        assertFalse(data.cheeredSince(TIM, alex, 8));
    }

    @Test
    void aColonistRestsFromEachMayorOnTheirOwn() {
        CareData data = new CareData();
        data.helped(TIM, alex, 0, 10, 20);
        assertFalse(data.rests(TIM, kate, 5));
        assertFalse(data.waits(kate, 5));
    }

    @Test
    void waitsThatAreOverAreLetGo() {
        CareData data = new CareData();
        for (int i = 0; i < 500; i++) {
            data.helped("1:" + i, alex, i * 100L, i * 100L + 50, i * 100L + 150);
            data.spoke("1:" + i, alex, i * 100L, i * 100L + 50, i * 100L + 150);
            data.rolled(alex, i);
            data.cheered("1:" + i, alex, i, 3);
        }
        assertTrue(data.save(new CompoundTag(), RegistryAccess.EMPTY).toString().length() < 1500);
    }

    @Test
    void whatIsKeptForAColonistMovesAndGoesWithThem() {
        CareData data = new CareData();
        data.helped(TIM, alex, 0, 10, 20);
        data.spoke(TIM, alex, 0, 10, 20);
        data.cheered(TIM, alex, 0, 3);
        data.move(TIM, "1@minecraft:overworld:9");
        assertFalse(data.rests(TIM, alex, 5));
        assertTrue(data.rests("1@minecraft:overworld:9", alex, 5));
        assertTrue(data.said("1@minecraft:overworld:9", 5));
        assertTrue(data.cheeredSince("1@minecraft:overworld:9", alex, 0));
        data.removeIf("1@minecraft:overworld:9"::equals);
        assertFalse(data.rests("1@minecraft:overworld:9", alex, 5));
        assertFalse(data.said("1@minecraft:overworld:9", 5));
        assertFalse(data.cheeredSince("1@minecraft:overworld:9", alex, 0));
        assertTrue(data.waits(alex, 5), "the player's own wait stays");
    }

    @Test
    void theFileSaysItsFormat() {
        assertEquals(1, new CareData().save(new CompoundTag(), RegistryAccess.EMPTY).getInt("formatVersion"));
    }
}
