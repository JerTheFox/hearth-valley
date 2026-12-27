package me.bytefox.hearthvalley.client;

import me.bytefox.hearthvalley.voice.ChatCopy;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Each player's own settings, in {@code config/hearthvalley-client.toml} and the mod list's Config screen. */
public final class ClientSettings {
    public static final ModConfigSpec SPEC;
    /** A plain right click opens the talk menu and Shift and right click MineColonies' window, instead of the other way. */
    public static final ModConfigSpec.BooleanValue SWAP_TALK_CLICK;
    /** Colonists' lines over their heads. */
    public static final ModConfigSpec.BooleanValue BUBBLES;
    /** Which lines also go to the chat. */
    public static final ModConfigSpec.EnumValue<ChatCopy> CHAT_COPY;
    /** Dots while a colonist "types", over their head and in the talk menu. */
    public static final ModConfigSpec.BooleanValue TYPING_DOTS;
    /** The help of the mayor's book has been opened once: its mark glows no more. */
    public static final ModConfigSpec.BooleanValue HELP_SEEN;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SWAP_TALK_CLICK = builder.comment("A plain right click on a colonist opens the talk menu, and Shift + right click opens "
                        + "MineColonies' citizen window (the other way round by default).")
                .translation("hearthvalley.configuration.swapTalkClick")
                .define("swapTalkClick", false);
        BUBBLES = builder.comment("Colonists' lines show in speech bubbles over their heads.")
                .translation("hearthvalley.configuration.bubbles")
                .define("bubbles", true);
        CHAT_COPY = builder.comment("Which colonists' lines also go to the chat: ALL, PERSONAL (only what is said to you) or NONE. With bubbles off, every line goes to the chat unless NONE.")
                .translation("hearthvalley.configuration.chatCopy")
                .defineEnum("chatCopy", ChatCopy.PERSONAL);
        TYPING_DOTS = builder.comment("Dots show while a colonist is about to say something, over their head and in the talk menu.")
                .translation("hearthvalley.configuration.typingDots")
                .define("typingDots", true);
        HELP_SEEN = builder.comment("The help behind the question mark in the Mayor's Book has been opened. Until then the mark is highlighted.")
                .translation("hearthvalley.configuration.helpSeen")
                .define("helpSeen", false);
        SPEC = builder.build();
    }

    private ClientSettings() {
    }
}
