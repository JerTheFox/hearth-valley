package me.bytefox.hearthvalley.client;

import me.bytefox.hearthvalley.book.Handover;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** The line on how to talk to people: which click it takes is the player's own setting, and the server doesn't know it. */
final class TalkHint {
    private TalkHint() {
    }

    /** The message as the player is to read it: any other one stays as it is. */
    static Component said(Component message, boolean plainClick) {
        return message.getContents() instanceof TranslatableContents words && words.getKey().equals(Handover.TALK)
                ? Component.translatable(Handover.TALK, HelpFacts.click(plainClick)).withStyle(message.getStyle()) : message;
    }
}
