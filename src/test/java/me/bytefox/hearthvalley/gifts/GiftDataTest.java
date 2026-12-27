package me.bytefox.hearthvalley.gifts;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/** What the gifts remember outlives a restart: the week's gifts, what was learned, the misses and everyone's set. */
class GiftDataTest {
    @Test
    void everythingComesBackAfterARestart() {
        GiftData data = new GiftData();
        data.counted("1:2:p").add(5L);
        data.learn("1:2:p", "minecraft:cake", Taste.LIKE);
        data.miss("1:2:p", "minecraft:command_block");
        Map<Taste, List<String>> own = Map.of(Taste.LOVE, List.of("minecraft:diamond"), Taste.LIKE, List.of("minecraft:cake"),
                Taste.NEUTRAL, List.of(), Taste.DISLIKE, List.of("minecraft:dirt"), Taste.HATE, List.of());
        Map<Taste, List<String>> work = Map.of(Taste.LOVE, List.of("minecraft:sugar"), Taste.LIKE, List.of(), Taste.NEUTRAL,
                List.of("minecraft:bowl"), Taste.DISLIKE, List.of(), Taste.HATE, List.of("minecraft:rotten_flesh"));
        data.keep("1:2", new GiftData.Kept("workhorse", "cook", own, work));

        CompoundTag saved = data.save(new CompoundTag(), null);
        GiftData loaded = GiftData.factory().deserializer().apply(saved, null);

        assertEquals(List.of(5L), loaded.counted("1:2:p"));
        assertEquals(Map.of("minecraft:cake", Taste.LIKE), loaded.known("1:2:p"));
        assertEquals(Set.of("minecraft:command_block"), loaded.missed("1:2:p"));
        GiftData.Kept kept = loaded.kept("1:2");
        assertEquals("workhorse", kept.character());
        assertEquals("cook", kept.job());
        assertEquals(GiftTastes.join(own, work), GiftTastes.join(kept.own(), kept.work()));
    }
}
