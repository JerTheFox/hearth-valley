package me.bytefox.hearthvalley.letters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** What is kept of presents between a colonist and a player: through a save and a colonist's return. */
class LetterDataTest {
    private static final ColonyKey HOME = new ColonyKey(1, Level.OVERWORLD);
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String DARCY = HOME.prefix() + "4";
    private static final String BOND = DARCY + ":" + ALEX;

    private static LetterData reloaded(LetterData data) {
        return LetterData.factory().deserializer().apply(data.save(new CompoundTag(), null), null);
    }

    private static LetterData full() {
        LetterData data = new LetterData();
        data.specials(BOND, 2);
        data.waits(BOND);
        data.waits(DARCY + "0:" + ALEX);
        data.marked(BOND, "raid", 31);
        return data;
    }

    @Test
    void whatWasGivenIsSaved() {
        LetterData data = reloaded(full());
        assertEquals(2, data.specials(BOND));
        assertEquals(0, data.specials(DARCY + ":" + UUID.randomUUID()));
        assertEquals(List.of(BOND, DARCY + "0:" + ALEX), data.waiting());
        assertTrue(data.isMarked(BOND, "raid", 31));
        assertTrue(!data.isMarked(BOND, "raid", 40), "another raid is another occasion");
        assertTrue(!data.isMarked(BOND, "child", 31));
    }

    @Test
    void itFollowsAColonistWhoCameBack() {
        LetterData data = full();
        data.move(DARCY, HOME.prefix() + "9");
        String now = HOME.prefix() + "9:" + ALEX;
        assertEquals(2, data.specials(now));
        assertEquals(0, data.specials(BOND));
        assertEquals(List.of(now, DARCY + "0:" + ALEX), data.waiting(), "the fortieth isn't the fourth");
        assertTrue(data.isMarked(now, "raid", 31));
    }

    @Test
    void itGoesWithAColonistGoneForGood() {
        LetterData data = full();
        data.removeIf(DARCY::equals);
        assertEquals(0, data.specials(BOND));
        assertEquals(List.of(DARCY + "0:" + ALEX), data.waiting());
        assertTrue(!data.isMarked(BOND, "raid", 31));
    }

    private static LetterData reread(CompoundTag tag) {
        return LetterData.factory().deserializer().apply(tag, null);
    }

    private static LetterData.Letter letter(LetterData data, String author, String present) {
        return data.add(ALEX, HOME, author, "note", "", present, 3, true);
    }

    @Test
    void everyLetterHasANumberOfItsOwnWhateverTheFileSays() {
        LetterData data = new LetterData();
        letter(data, "A", "a");
        letter(data, "B", "b");
        CompoundTag tag = data.save(new CompoundTag(), null);
        tag.remove("next");
        LetterData loaded = reread(tag);
        letter(loaded, "C", "c");
        assertEquals(List.of(1, 2, 3), loaded.of(ALEX).stream().map(LetterData.Letter::id).toList());
        tag = loaded.save(new CompoundTag(), null);
        tag.getCompound("players").getList(ALEX.toString(), 10).forEach(one -> ((CompoundTag) one).putInt("id", 7));
        loaded = reread(tag);
        assertEquals(3, loaded.of(ALEX).stream().map(LetterData.Letter::id).distinct().count());
        loaded.replace(ALEX, loaded.of(ALEX).get(0).emptied());
        assertEquals(List.of("a", "b", "c"), loaded.of(ALEX).stream().map(LetterData.Letter::present).toList());
        assertEquals(1, loaded.of(ALEX).stream().filter(LetterData.Letter::taken).count());
    }

    /** The game can't write a text longer than 65,535 bytes. */
    @Test
    void aVeryLongPresentIsSavedWhole() throws Exception {
        String book = "я".repeat(70000) + "!";
        LetterData data = new LetterData();
        letter(data, "A", book);
        var bytes = new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.NbtIo.writeCompressed(data.save(new CompoundTag(), null), bytes);
        CompoundTag read = net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(bytes.toByteArray()),
                net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        assertEquals(book, reread(read).of(ALEX).get(0).present());
    }

    @Test
    void oneBrokenBoxLeavesTheOthersTheirLetters() {
        LetterData data = new LetterData();
        letter(data, "A", "a");
        CompoundTag tag = data.save(new CompoundTag(), null);
        tag.getCompound("players").put("broken", new net.minecraft.nbt.ListTag());
        assertEquals(1, reread(tag).of(ALEX).size());
    }
}
