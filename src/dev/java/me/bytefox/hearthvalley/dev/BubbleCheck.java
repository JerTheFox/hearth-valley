package me.bytefox.hearthvalley.dev;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;

/**
 * Task 116 check, client side: a colonist given a cake types (dots over the head), then thanks the player in a bubble
 * and in the chat. Screenshots {@code live-bubble-*.png}.
 */
final class BubbleCheck {
    private static final int TIMEOUT = 600;

    private int ticks;
    private boolean typingSeen;
    private int lineSince = -1;

    /** One client tick; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        try {
            for (Object bubble : bubbles().values()) {
                if (!typingSeen && (long) field(bubble, "typingSince") >= 0) {
                    typingSeen = true;
                    LiveRunsClient.report("typing dots at tick {}", ticks);
                    LiveRunsClient.shot(minecraft, "live-bubble-1-typing");
                }
                if (lineSince < 0 && !((Collection<?>) field(bubble, "lines")).isEmpty()) {
                    lineSince = ticks;
                    LiveRunsClient.report("line at tick {}", ticks);
                }
            }
        } catch (ReflectiveOperationException e) {
            LiveRunsClient.report("FAIL, can't read the bubbles: {}", e);
            return true;
        }
        if (lineSince >= 0 && ticks - lineSince == 10) {
            LiveRunsClient.shot(minecraft, "live-bubble-2-line");
            String chat = lastChat(minecraft);
            LiveRunsClient.report("chat: {}", chat);
            boolean ok = typingSeen && !chat.isEmpty();
            LiveRunsClient.report(ok ? "PASS, the colonist types, then says the line in a bubble and in the chat"
                    : "FAIL, typing seen " + typingSeen + ", chat " + (chat.isEmpty() ? "empty" : "ok"));
            return true;
        }
        if (ticks > TIMEOUT) {
            LiveRunsClient.report("FAIL, typing seen {}, no line in {} ticks", typingSeen, TIMEOUT);
            return true;
        }
        return false;
    }

    static Map<?, ?> bubbles() throws ReflectiveOperationException {
        Field field = SpeechBubbles.class.getDeclaredField("BUBBLES");
        field.setAccessible(true);
        return (Map<?, ?>) field.get(null);
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    @SuppressWarnings("unchecked")
    private static String lastChat(Minecraft minecraft) {
        try {
            Field field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            List<GuiMessage> messages = (List<GuiMessage>) field.get(minecraft.gui.getChat());
            return messages.isEmpty() ? "" : messages.get(0).content().getString();
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }
}
