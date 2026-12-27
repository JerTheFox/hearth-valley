package me.bytefox.hearthvalley.requests;

import java.util.Locale;

import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a player says to a colonist's request: a button of the window each, but for the last. Those that only close it stay on the player's side. */
public enum Answer {
    TAKE(true), DECLINE(true),
    STILL(false), GIVE_UP(true), LOST(true), SURE(true), TRY_AGAIN(false), HAND_OVER(true),
    WELCOME(false), OK(false),
    /** To one who is at odds with somebody: the ways to talk them round, and the end of the talk after a wrong one. */
    LISTEN(true), JOKE(true), PLAIN(true), TOMORROW(false),
    /** Not a button: the player has the window with the colonist's thanks or reproach before them. */
    SHOWN(true);

    static final Codec<Answer> CODEC = Codec.STRING.xmap(id -> valueOf(id.toUpperCase(Locale.ROOT)), Answer::id);
    public static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(number -> values()[number], Answer::ordinal).cast();

    private final boolean asks;

    Answer(boolean asks) {
        this.asks = asks;
    }

    /** Whether the server is to hear it; any other closes the window. */
    public boolean asks() {
        return asks;
    }

    private String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The words on its button. */
    public Component words() {
        return Component.translatable("hearthvalley.request.answer." + id());
    }
}
