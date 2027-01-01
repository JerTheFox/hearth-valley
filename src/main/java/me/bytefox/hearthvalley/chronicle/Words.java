package me.bytefox.hearthvalley.chronicle;

import net.minecraft.nbt.CompoundTag;

/**
 * How the chronicler put an entry, settled once: it stays so whoever writes later, and whatever becomes of the author.
 *
 * @param author   the number of the {@link Person} who wrote it
 * @param voice    the character they had then
 * @param occasion the lines it is from, {@code hearthvalley.line.chronicle.<occasion>.<voice>.<variant>}; "" if the author
 *                 has no words for it and only the fact is told
 * @param variant  which of them, from 1; 0 without an occasion
 */
public record Words(int author, String voice, String occasion, int variant) {
    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("author", author);
        tag.putString("voice", voice);
        if (!occasion.isEmpty()) {
            tag.putString("occasion", occasion);
            tag.putInt("variant", variant);
        }
        return tag;
    }

    static Words load(CompoundTag tag) {
        return new Words(tag.getInt("author"), tag.getString("voice"), tag.getString("occasion"), tag.getInt("variant"));
    }
}
