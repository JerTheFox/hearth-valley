package me.bytefox.hearthvalley.dev;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;

/** Task 126 check, client side: the player types a few /hvdebug commands and the server answers each. */
final class DebugCheck {
    private static final int STEP = 30;
    private static final List<String> COMMANDS = List.of(
            "hvdebug colonists",
            "hvdebug friendship %s 45",
            "hvdebug learn %s all",
            "hvdebug character %s grumbler",
            "hvdebug bark %s",
            "hvdebug book give",
            "hvdebug feed add test.live %s",
            "hvdebug bond %s %2$s 45",
            "hvdebug bonds %s",
            "hvdebug drift",
            "hvdebug feed",
            "hvdebug cohesion",
            "hvdebug lonely",
            "hvdebug village",
            "hvdebug airtime",
            "hvdebug mood raise death",
            "hvdebug research strong_community 1",
            "hvdebug bonus %s",
            "hvdebug research tree",
            "hvdebug research finish get_togethers",
            "hvdebug research tree",
            "hvdebug grief %s start",
            "hvdebug grief %s",
            "hvdebug grow %s",
            "hvdebug grow first",
            "hvdebug tastes %s",
            "hvdebug care",
            "hvdebug care %s",
            "hvdebug care fight",
            "hvdebug care bandage %s",
            "hvdebug care boost %s",
            "hvdebug care cheer %s",
            "hvdebug care guards",
            "hvdebug care reset",
            "hvdebug calendar",
            "hvdebug calendar next",
            "hvdebug calendar set summer 4",
            "hvdebug birthday %s",
            "hvdebug birthday %2$s today",
            "hvdebug holiday harvest",
            "hvdebug bell",
            "hvdebug letter %s",
            "hvdebug letter %s first",
            "hvdebug letter %s holiday_harvest",
            "hvdebug presents %s",
            "hvdebug calendar",
            "hvdebug needs",
            "hvdebug letters",
            "hvdebug grief %s start",
            "hvdebug talk %s",
            "hvdebug talk %s comfort",
            "hvdebug holiday fair",
            "hvdebug festival",
            "hvdebug title give %s fair",
            "hvdebug title",
            "hvdebug festival",
            "hvdebug title take %s fair",
            "hvdebug title take %s fair",
            "hvdebug title give %s nonsense");

    private final int citizenId;
    private int ticks;

    DebugCheck(int citizenId) {
        this.citizenId = citizenId;
    }

    /** One client tick; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        if (ticks % STEP != 0) {
            return false;
        }
        int step = ticks / STEP - 1;
        if (step < COMMANDS.size()) {
            // A second colonist for the pair commands: the first or second id, whichever isn't the placed one.
            minecraft.player.connection.sendCommand(String.format(COMMANDS.get(step), citizenId, citizenId == 1 ? 2 : 1));
            return false;
        }
        List<String> chat = chat(minecraft);
        chat.forEach(line -> LiveRunsClient.report("chat: {}", line.replace('\n', '|')));
        boolean failed = chat.stream().anyMatch(line -> line.contains("Unknown") || line.contains("No colonist")
                || line.contains("permission") || line.contains("Incorrect"));
        boolean answered = chat.stream().anyMatch(line -> line.contains("friendship 45"))
                && chat.stream().anyMatch(line -> line.contains("tastes learned"))
                && chat.stream().anyMatch(line -> line.contains("is now grumbler"))
                && chat.stream().anyMatch(line -> line.contains("now 45"))
                && chat.stream().anyMatch(line -> line.contains("feed of the last 7 days") && line.contains("test.live")
                        && line.contains("bond.friends"))
                && chat.stream().anyMatch(line -> line.contains(", cohesion "))
                && chat.stream().anyMatch(line -> line.contains(", lonely:"))
                && chat.stream().anyMatch(line -> line.contains(", village pages: "))
                && chat.stream().anyMatch(line -> line.contains("Airtime busy:"))
                && chat.stream().anyMatch(line -> line.contains(", mood grief:"))
                && chat.stream().anyMatch(line -> line.contains("research strong_community at 1"))
                && chat.stream().anyMatch(line -> line.contains("Colony life for"))
                && chat.stream().anyMatch(line -> line.contains("hearthvalley:community is in") && !line.contains("MISSING"))
                && chat.stream().anyMatch(line -> line.contains("research get_togethers finished, complete true"))
                && chat.stream().anyMatch(line -> line.contains("get_togethers at 1.0"))
                && chat.stream().anyMatch(line -> line.contains(" mourns ") && line.contains(" left"))
                && chat.stream().anyMatch(line -> line.contains(" is grown already") || line.contains(" has grown up"))
                && chat.stream().anyMatch(line -> line.contains("Grown up: ") && line.contains("child false")
                        && line.contains("first talk grown.greet, then greet"))
                && chat.stream().anyMatch(line -> line.contains("wrote to you (first): ") && !line.contains("no present"))
                && chat.stream().anyMatch(line -> line.contains("wrote to you (holiday_harvest): ") && !line.contains("no present"))
                && chat.stream().anyMatch(line -> line.contains("special presents given ") && line.contains("/special_3: "))
                && chat.stream().anyMatch(line -> line.contains("needs in"))
                && chat.stream().anyMatch(line -> line.contains(" letters:") && line.contains("@minecraft/overworld"))
                && chat.stream().anyMatch(line -> line.contains("you can say:") && line.contains("comfort"))
                && chat.stream().anyMatch(line -> line.endsWith(": comfort") || line.contains(": comfort ("))
                && chat.stream().anyMatch(line -> line.contains("nobody chosen") && line.contains("nominees ["))
                && chat.stream().anyMatch(line -> line.contains("has the title fair now"))
                && chat.stream().anyMatch(line -> line.contains(", titles:") && line.contains("fair, days left "))
                && chat.stream().anyMatch(line -> line.contains("has the title fair no more"))
                && chat.stream().anyMatch(line -> line.contains("has no title fair"))
                && chat.stream().anyMatch(line -> line.contains("Titles: ["));
        LiveRunsClient.report(!failed && answered ? "PASS, /hvdebug answers" : "FAIL, see the chat above");
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<String> chat(Minecraft minecraft) {
        try {
            Field field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            return ((List<GuiMessage>) field.get(minecraft.gui.getChat())).stream().map(message -> message.content().getString())
                    .filter(line -> !line.startsWith("[live run]")).toList().reversed();
        } catch (ReflectiveOperationException e) {
            return List.of();
        }
    }
}
