package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.Map;

import com.minecolonies.core.MineColonies;
import me.bytefox.hearthvalley.bonus.ColonyEffects;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.mood.Mood;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

/**
 * The village's mood in the mayor's book: the world's own book shown with every mood in turn, its tooltip under the mouse,
 * on a wide sheet with the word and on a narrow one without; then the fire of every holiday of the real world, asked for
 * with {@code /hvdebug hearth}; and its cohesion on both sides of 40, where work slows down. Screenshots {@code live-moods-*.png}.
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
        steps.scene("cohesion-wide", () -> cohesion(960, 540, 17));
        steps.scene("cohesion-narrow", () -> cohesion(640, 480, 26));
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

    /** The row of the cohesion on both sides of 40 and in a usual village, with its tooltips, and on a server without bonuses. */
    private void cohesion(int width, int height, int row) {
        open(width, height, false);
        for (int cohesion : new int[] {0, 39, 40, 52, 70, 100}) {
            steps.add(() -> {
                MayorBookScreen.apply(new MayorBookContents(with("calm", cohesion, true)));
                BookDriver.noMouse(minecraft);
                return true;
            });
            steps.shot("at-" + cohesion);
            steps.shot("at-" + cohesion + "-tip", () -> hover(30, row));
        }
        steps.add(() -> {
            MayorBookScreen.apply(new MayorBookContents(with("calm", 52, true)));
            return true;
        });
        steps.shot("mark-tip", () -> hover(mark(52), row));
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            MayorBookScreen.apply(new MayorBookContents(with("calm", 39, false)));
            return true;
        });
        steps.shot("turned-off");
    }

    private boolean hover(int x, int y) throws ReflectiveOperationException {
        BookDriver.hover(minecraft, x, y);
        return true;
    }

    /** Where the mark at 40 is, by the layout of the row of a village without bonuses in {@code VillageTab}. */
    private int mark(int cohesion) throws ReflectiveOperationException {
        int trend = real.villages().getFirst().trend();
        String arrow = trend > 0 ? " \u2191" : trend < 0 ? " \u2193" : "";
        int bar = minecraft.font.width(Component.translatable("hearthvalley.book.village.cohesion",
                Component.literal(cohesion + arrow).withStyle(ChatFormatting.BOLD))) + 8;
        int width = BookDriver.sheet(minecraft, "bodyWidth");
        int free = width - bar - minecraft.font.width(Component.translatable("hearthvalley.book.village.bonuses_from", ColonyEffects.GOOD)) - 14;
        return bar + (free >= 70 ? Math.min(220, free) : width - bar) * ColonyEffects.LOW / 100;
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
        return with(mood, one.cohesion(), one.effect(), one.steps());
    }

    /** The village at this cohesion, with what the mod's own rules give it on a server with bonuses or without. */
    private MayorBook.Contents with(String mood, int cohesion, boolean bonuses) {
        double strength = bonuses ? 1 : 0;
        return with(mood, cohesion, ColonyEffects.of(cohesion, 0, strength), new ColonyLife.Steps(ColonyEffects.of(ColonyEffects.GOOD, 0, strength),
                ColonyEffects.of(ColonyEffects.TOP, 1, strength), false));
    }

    private MayorBook.Contents with(String mood, int cohesion, Effect effect, ColonyLife.Steps levels) {
        var one = real.villages().getFirst();
        return new MayorBook.Contents(real.friends(), real.album(), real.albumPercent(), List.of(new MayorBook.Village(one.colony(), one.colonyId(),
                cohesion, one.band(), one.trend(), one.happiness(), mood, WHY.getOrDefault(mood, ""), one.grownUps(), one.friendPairs(), one.quarrelCount(), one.lonelyCount(),
                one.needed(), one.yesterday(), one.yesterdayMore(), one.today(), one.todayMore(), one.lonely(), one.quarrels(), one.friends(), effect, levels, one.date())),
                real.calendars(), real.letters(), real.requests(), real.chronicle());
    }

    boolean tick() {
        return steps.tick();
    }
}
