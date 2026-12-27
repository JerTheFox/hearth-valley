package me.bytefox.hearthvalley.voice;

import java.util.Collection;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Where a colonist's words go: over their head and into the chat, as each player chose; a test stand records them. */
public interface SpeechOutput {
    /** Typing dots over the colonist start for these players, or stop. */
    void typing(ICitizenData citizen, Collection<ServerPlayer> audience, boolean on);

    /**
     * A line the colonist says to these players.
     *
     * @param personal said to this player (a thanks, a milestone), not a remark in passing
     */
    void line(ICitizenData citizen, Collection<ServerPlayer> audience, Component line, boolean personal);
}
