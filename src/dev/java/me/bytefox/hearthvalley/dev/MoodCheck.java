package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.Map;

import com.minecolonies.core.MineColonies;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.mood.Mood;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * The village's mood in the mayor's book: the world's own book shown with every mood in turn, its tooltip under the mouse,
 * on a wide sheet with the word and on a narrow one without; then the fire of every holiday of the real world, asked for
 * with {@code /hvdebug hearth}. Screenshots {@code live-moods-*.png}.
 */
final class MoodCheck {
    private static final int STEP = 8;
    private static final int PATIENCE = 60;

    private static final List<String> HOLIDAYS = List.of("newyear", "valentine", "lunar", "patrick", "easter", "fools", "minecraft", "pride", "pirate", "halloween");

    private static final Map<String, String> WHY = Map.of("panic", "raid", "grief", "death", "joy", "birth", "pride", "building_built",
            "relief", "raid_over", "worry", "illness", "gloom", "unhappy", "festive", "holiday");

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private MayorBook.Contents real;

    MoodCheck() {
        steps.scene("wide", () -> moods(960, 540));
        steps.scene("narrow", () -> moods(640, 480));
        steps.scene("holidays", this::holidays);
    }

    /** The moods as on an ordinary day, whatever the computer's date: MineColonies' setting is off. */
    private void moods(int width, int height) {
        open(width, height, false);
        for (Mood mood : Mood.values()) {
            show(mood.id(), mood.id());
        }
    }

    /** Every holiday over the calm fire, then what it leaves alone. */
    private void holidays() {
        open(960, 540, true);
        for (String holiday : HOLIDAYS) {
            ask(holiday, "Hearth: " + holiday + ",");
            show("calm", holiday);
        }
        show("relief", "over-relief");
        show("joy", "not-over-joy");
        show("grief", "not-over-grief");
        setting(false);
        show("calm", "turned-off");
        setting(true);
        ask("today", "by the computer's date");
        show("calm", "today");
    }

    private void ask(String holiday, String answer) {
        steps.add(() -> {
            minecraft.player.connection.sendCommand("hvdebug hearth " + holiday);
            return true;
        });
        steps.add(() -> steps.chat().getFirst().contains(answer));
    }

    /** MineColonies' {@code holidayFeatures}, as its settings window changes it; not saved. */
    private void setting(boolean holidays) {
        steps.add(() -> {
            MineColonies.getConfig().getClient().holidayFeatures.set(holidays);
            return true;
        });
    }

    private void open(int width, int height, boolean holidays) {
        setting(holidays);
        steps.add(() -> {
            BookDriver.screen(minecraft, width, height, 2);
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            real = BookDriver.contents(minecraft);
            return true;
        });
    }

    private void show(String mood, String name) {
        steps.add(() -> {
            MayorBookScreen.apply(new MayorBookContents(with(mood)));
            BookDriver.hover(minecraft, BookDriver.sheet(minecraft, "bodyWidth") - 5, 4);
            return true;
        });
        steps.shot(name);
    }

    private MayorBook.Contents with(String mood) {
        var one = real.villages().getFirst();
        return new MayorBook.Contents(real.friends(), real.album(), real.albumPercent(), List.of(new MayorBook.Village(one.colony(), one.colonyId(),
                one.cohesion(), one.band(), one.trend(), one.happiness(), mood, WHY.getOrDefault(mood, ""), one.grownUps(), one.friendPairs(), one.quarrelCount(), one.lonelyCount(),
                one.needed(), one.yesterday(), one.yesterdayMore(), one.today(), one.todayMore(), one.lonely(), one.quarrels(), one.friends(), one.effect(), one.steps(), one.date())),
                real.calendars(), real.letters(), real.requests());
    }

    boolean tick() {
        return steps.tick();
    }
}
