package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/**
 * What a colonist's window and the mark over their head show of one request, and to whom. MineColonies sends the same to
 * everyone, so the player's side picks its own with {@link #of}.
 *
 * @param to      the players it is for: the one who took it, or those of the colony who may
 * @param words   what the colonist says
 * @param need    the plain words after it
 * @param answers the buttons
 * @param tells   whether the server is to hear that the player has it before them ({@link Answer#SHOWN})
 */
public record WindowEntry(UUID request, Mark mark, List<UUID> to, Component words, Optional<Need> need,
                          List<Answer> answers, boolean tells) {
    /** The mark over the head: MineColonies' own of the quests. */
    public enum Mark {
        NONE(""), OFFER("queststart"), TAKEN("opentask"), READY("nexttask");

        static final Codec<Mark> CODEC = Codec.STRING.xmap(Mark::valueOf, Mark::name);
        private final String icon;

        Mark(String icon) {
            this.icon = icon;
        }

        /** The name of its picture among MineColonies' icons. */
        public String icon() {
            return icon;
        }
    }

    public static final Codec<List<WindowEntry>> LIST_CODEC = RecordCodecBuilder.<WindowEntry>create(entry -> entry.group(
            UUIDUtil.CODEC.fieldOf("request").forGetter(WindowEntry::request),
            Mark.CODEC.fieldOf("mark").forGetter(WindowEntry::mark),
            UUIDUtil.CODEC.listOf().fieldOf("to").forGetter(WindowEntry::to),
            ComponentSerialization.CODEC.fieldOf("words").forGetter(WindowEntry::words),
            Need.CODEC.optionalFieldOf("need").forGetter(WindowEntry::need),
            Answer.CODEC.listOf().fieldOf("answers").forGetter(WindowEntry::answers),
            Codec.BOOL.fieldOf("tells").forGetter(WindowEntry::tells)).apply(entry, WindowEntry::new)).listOf();

    /** The one this player sees, or null: a colonist has one thing to say at a time. */
    public static WindowEntry of(List<WindowEntry> entries, UUID player) {
        return entries.stream().filter(entry -> entry.to.contains(player)).findFirst().orElse(null);
    }
}
