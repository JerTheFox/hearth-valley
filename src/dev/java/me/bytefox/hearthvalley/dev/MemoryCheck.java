package me.bytefox.hearthvalley.dev;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;

/**
 * What colonists remember aloud (HV-132): a year is made to pass by {@code /hvdebug}. {@code bubble}: over the head of one who
 * is passed by; {@code talk}: the first line of a talk, once, and a greeting after it; {@code holiday}: the fair of the year
 * before, spoken of in a talk at the fair; {@code longest}: the longest lines there are with long names, over the head and in
 * the talk. Screenshots {@code live-memories-*.png}.
 */
final class MemoryCheck {
    private static final int STEP = 20;
    private static final int PATIENCE = 60;
    /** Steps for the server to look at who lives here and to draw the day's nominees. */
    private static final int LOOK = 8;
    /** About as long as MineColonies' own names get. */
    private static final Object[] LONG = {"Maximiliano T. Goodrington", "Christopher M. Pericherla"};
    /** Rows of a bubble, as {@code SpeechBubbles} breaks them. */
    private static final int BUBBLE = 150;
    private static final int ROWS = 5;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, this::ready);
    private final int colonyId;
    private int teller;
    private int other;

    MemoryCheck(int colonyId) {
        this.colonyId = colonyId;
        steps.scene("bubble", this::bubble);
        steps.scene("talk", this::talk);
        steps.scene("holiday", this::holiday);
        steps.scene("longest", this::longest);
    }

    boolean tick() {
        return steps.tick();
    }

    /** One stands before the player; whatever the copied world was sad about is over. */
    private void ready() {
        steps.add(() -> {
            List<Integer> all = colonists();
            teller = all.get(0);
            other = all.get(1);
            minecraft.player.connection.sendChat(FestivalCheck.BRING + teller);
            minecraft.player.setXRot(0);
            return true;
        });
        command("time set day");
    }

    private void bubble() {
        nextYear("spring 10");
        command(() -> "hvdebug chronicle add reconciled " + teller + " " + other);
        nextYear("spring 10");
        steps.calm();
        // Whatever they said by themselves is over first; and they may have begun again.
        steps.add(() -> BubbleCheck.bubbles().isEmpty());
        steps.add(() -> {
            if (steps.chat().stream().anyMatch(line -> line.contains(" remembers: past.year.reconciled"))) {
                return true;
            }
            server("hvdebug airtime reset");
            server("hvdebug recollect " + teller + " say");
            return false;
        });
        steps.add(() -> !BubbleCheck.bubbles().isEmpty());
        steps.add(this::inView);
        steps.shot("bubble", this::inView);
    }

    private void talk() {
        nextYear("spring 10");
        command(() -> "hvdebug chronicle add hard_request " + teller);
        nextYear("spring 10");
        command(() -> "hvdebug recollect " + teller + " talk");
        open();
        steps.add(() -> opensWith("past.year.hard_request"));
        steps.shot("talk");
        steps.add(() -> {
            minecraft.setScreen(null);
            return true;
        });
        waits(3);
        open();
        steps.add(() -> {
            if (opensWith("past.")) {
                steps.fail("the past twice in a day: " + said());
            }
            return true;
        });
    }

    private void holiday() {
        nextYear("summer 1");
        // The village chooses by itself the day after.
        waits(LOOK);
        command("hvdebug calendar next");
        waits(LOOK);
        nextYear("summer 1");
        int[] asked = {0};
        // The one who won speaks of it as their own: the next one then.
        steps.add(() -> {
            if (steps.chat().stream().anyMatch(line -> line.contains("will open the next talk"))) {
                return true;
            }
            List<Integer> all = colonists();
            teller = all.get(asked[0]++ % all.size());
            server("hvdebug recollect " + teller);
            server("hvdebug recollect " + teller + " talk");
            return false;
        });
        steps.add(() -> {
            LiveRunsClient.report("at the fair: {}", steps.chat());
            minecraft.player.connection.sendChat(FestivalCheck.BRING + teller);
            return true;
        });
        waits(3);
        open();
        steps.add(() -> opensWith("past.holiday.fair"));
        steps.shot("holiday");
    }

    private void longest() {
        steps.calm();
        steps.inBothLanguages(() -> {
            int rows = longest(false).mapToInt(line -> minecraft.font.split(line, BUBBLE).size()).max().orElse(0);
            LiveRunsClient.report("a bubble has {} rows at most", rows);
            if (rows == 0 || rows > ROWS) {
                steps.fail(rows + " rows in a bubble");
            }
            return true;
        });
        for (String language : List.of("en_us", "ru_ru")) {
            steps.add(this::inView);
            steps.add(() -> {
                SpeechBubbles.clear();
                SpeechBubbles.say(teller().getId(), longestIn(language, false));
                return true;
            });
            steps.add(this::inView);
            steps.shot("bubble-" + language.substring(0, 2), this::inView);
        }
        open();
        for (String language : List.of("en_us", "ru_ru")) {
            steps.add(() -> {
                var field = TalkMenuScreen.class.getDeclaredField("line");
                field.setAccessible(true);
                field.set(minecraft.screen, longestIn(language, true));
                Scenes.language(minecraft, "en_us");
                return true;
            });
            steps.shot("talk-" + language.substring(0, 2));
        }
    }

    private Entity teller() {
        return minecraft.level.getEntity(IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizen(teller).getEntityId());
    }

    /** The player looks over the teller's head; whether they stand in the open and near enough. */
    private boolean inView() {
        Entity body = teller();
        if (body == null) {
            return false;
        }
        minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, body.getEyePosition().add(0, 0.8, 0));
        double far = body.distanceTo(minecraft.player);
        return far > 1.5 && far < 8 && minecraft.player.hasLineOfSight(body);
    }

    /** The widest line in this language; the game is in English again after it. */
    private Component longestIn(String language, boolean holiday) {
        Scenes.language(minecraft, language);
        Component line = longest(holiday).max(Comparator.comparingInt(minecraft.font::width)).orElseThrow();
        LiveRunsClient.report("the longest: {}", line.getString());
        Scenes.language(minecraft, "en_us");
        return line;
    }

    private static Stream<Component> longest(boolean holiday) {
        return List.copyOf(Language.getInstance().getLanguageData().keySet()).stream()
                .filter(key -> key.startsWith(LineBook.PREFIX + (holiday ? "past.holiday." : "past.")) && (holiday || !key.contains(".holiday.")))
                .map(key -> LineBook.read(key, LONG));
    }

    /** The last day of this year, the first of the next, and on to the day. */
    private void nextYear(String day) {
        command("hvdebug calendar set winter 1000");
        command("hvdebug calendar next");
        command("hvdebug calendar set " + day);
        waits(LOOK);
    }

    private List<Integer> colonists() {
        return IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().values().stream()
                .filter(one -> !one.isChild()).map(one -> one.getId()).sorted().toList();
    }

    private void open() {
        command(() -> "hvdebug menu " + teller);
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
    }

    private boolean opensWith(String occasion) throws ReflectiveOperationException {
        return said().startsWith(LineBook.PREFIX + occasion);
    }

    /** The key of the line on the open menu; the words too in the log. */
    private String said() throws ReflectiveOperationException {
        var field = TalkMenuScreen.class.getDeclaredField("line");
        field.setAccessible(true);
        Component line = (Component) field.get(minecraft.screen);
        String key = line.getContents() instanceof TranslatableContents words ? words.getKey() : "";
        LiveRunsClient.report("{} = {}{}", key, line.getString(), key.isEmpty() || Language.getInstance().has(key) ? "" : ", no such line");
        return key;
    }

    private void waits(int many) {
        int[] waited = {0};
        steps.add(() -> ++waited[0] >= many);
    }

    private void command(String command) {
        command(() -> command);
    }

    private void command(java.util.function.Supplier<String> command) {
        steps.add(() -> {
            server(command.get());
            return true;
        });
    }

    private void server(String command) {
        minecraft.player.connection.sendCommand(command);
    }
}
