package me.bytefox.hearthvalley.memory;

import me.bytefox.hearthvalley.colony.Citizens;
import net.minecraft.nbt.CompoundTag;

/**
 * What a colonist remembers of a player's help with one kind of request.
 *
 * @param count how well, 1 to {@link HelpMemory#MOST}, as it was on {@code since}
 * @param since the mod's day of the last help; every {@link HelpMemory#FADES} days from it take one off
 * @param tells whether the lines about it fit in this colonist's mouth: they are written for whoever asked, or quarreled
 * @param other the other one the last help was about, {@code colony:citizen}; empty if there was none or they are gone
 * @param name  the other one's name then
 */
public record Help(int count, long since, boolean tells, String other, String name) {
    /** What is left of it on the day. */
    int left(long today) {
        return (int) Math.max(0, count - Math.max(0, today - since) / HelpMemory.FADES);
    }

    /** The same without the other one. */
    Help alone() {
        return new Help(count, since, tells, "", "");
    }

    Help moved(String from, String to) {
        return other.equals(from) ? new Help(count, since, tells, to, name) : this;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("count", count);
        tag.putLong("since", since);
        tag.putBoolean("tells", tells);
        if (!other.isEmpty()) {
            tag.putString("other", other);
            tag.putString("name", name);
        }
        return tag;
    }

    static Help load(CompoundTag tag) {
        String other = tag.getString("other");
        Help help = new Help(Math.clamp(tag.getInt("count"), 0, HelpMemory.MOST), tag.getLong("since"), tag.getBoolean("tells"),
                other, tag.getString("name"));
        return Citizens.isKey(other) ? help : help.alone();
    }
}
