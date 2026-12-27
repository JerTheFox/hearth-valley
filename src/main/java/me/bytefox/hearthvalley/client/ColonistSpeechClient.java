package me.bytefox.hearthvalley.client;

import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import me.bytefox.hearthvalley.network.ColonistSpeech;
import net.minecraft.client.Minecraft;

/** A colonist's words from the server, shown as this player chose: a bubble, a chat line, typing dots. */
public final class ColonistSpeechClient {
    private ColonistSpeechClient() {
    }

    public static void apply(ColonistSpeech speech) {
        boolean bubbles = ClientSettings.BUBBLES.get() && speech.entity() >= 0;
        switch (speech.kind()) {
            case ColonistSpeech.LINE -> {
                if (bubbles) {
                    SpeechBubbles.say(speech.entity(), speech.line());
                }
                if (ClientSettings.CHAT_COPY.get().copies(speech.personal(), bubbles)) {
                    Minecraft.getInstance().gui.getChat().addMessage(speech.chat());
                }
            }
            case ColonistSpeech.TYPING -> {
                if (bubbles && ClientSettings.TYPING_DOTS.get()) {
                    SpeechBubbles.typing(speech.entity(), true);
                }
            }
            default -> SpeechBubbles.typing(speech.entity(), false);
        }
    }
}
