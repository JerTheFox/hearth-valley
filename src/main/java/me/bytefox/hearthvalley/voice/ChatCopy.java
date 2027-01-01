package me.bytefox.hearthvalley.voice;

import me.bytefox.hearthvalley.SettingNames;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;

/** Which colonists' lines a player also gets in the chat, besides the bubble. */
public enum ChatCopy implements TranslatableEnum {
    /** Every line, remarks in passing too. */
    ALL,
    /** Only what is said to the player: thanks for a gift, a new level of friendship. */
    PERSONAL,
    /** Bubbles only. */
    NONE;

    @Override
    public Component getTranslatedName() {
        return SettingNames.of("chatCopy", this);
    }

    public boolean copies(boolean personal) {
        return this == ALL || this == PERSONAL && personal;
    }

    /** With bubbles off the chat is the only place a line shows, so it gets every line unless the player chose none. */
    public boolean copies(boolean personal, boolean bubbles) {
        return bubbles ? copies(personal) : this != NONE;
    }
}
