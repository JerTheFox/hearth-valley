package me.bytefox.hearthvalley.dev;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.letters.LetterPresents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.AABB;

/**
 * HV-11 check, client side, in {@link Scenes}: a present of every tier comes, is looked at in the book and taken with its
 * button; the special ones are signed; with no room it lies at the player's feet and is picked up later; the banner, the hive
 * and the compass work. {@code presents-again} goes on after a restart: a letter left with its present still has it, and no
 * special present comes a second time. {@code presents-mods} takes mods' presents with those mods installed. {@code no-room}
 * is only the full inventory, in survival and in creative mode: a letter's present, the book, a bouquet. Screenshots
 * {@code live-<run>-<scene>-*-<language>.png}.
 */
final class PresentCheck {
    private static final int STEP = 10;
    private static final int PATIENCE = 60;
    /** The height of the "Take" button. */
    private static final int BUTTON = 17;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final int writer;
    private final Scenes steps = new Scenes(STEP, PATIENCE, this::ready);
    private int taken;
    private ItemStack present = ItemStack.EMPTY;
    /** The key of the open letter's words. */
    private String words = "";
    private int had;

    PresentCheck(int writer) {
        this.writer = writer;
        switch (LiveRuns.run()) {
            case "presents-again" -> steps.scene("after-restart", this::again);
            case "presents-mods" -> mods();
            case "no-room" -> noRoom();
            default -> tiers();
        }
    }

    /** Every scene begins with nothing but the book, in survival. After a restart things are as they were left. */
    private void ready() {
        if (!LiveRuns.run().endsWith("-again")) {
            ask("mode survival");
            emptyHands();
        }
    }

    private void tiers() {
        steps.scene("usual", () -> {
            take("baker", "common", null, false);
            take("teacher", "good", null, true);
            take("baker", "first", null, true);
            take("none", "common", null, true);
        });
        steps.scene("special-in-turn", () -> {
            // One after another, as they come by themselves, and never a fourth.
            take("cook", "special", "minecraft:decorated_pot", true);
            take("cook", "special", "minecraft:enchanted_book", true);
            take("cook", "special", "minecraft:music_disc_wait", true);
            nothing("cook", "special");
        });
        steps.scene("special-by-number", () -> {
            take("cook", "special_1", "minecraft:decorated_pot", true);
            take("cook", "special_2", "minecraft:enchanted_book", true);
            take("cook", "special_3", "minecraft:music_disc_wait", true);
        });
        steps.scene("put-up", () -> {
            take("swineherder", "special_1", "minecraft:pink_banner", true);
            take("deliveryman", "special_2", "minecraft:compass", true);
            take("beekeeper", "special_2", "minecraft:beehive", true);
            ask("use");
            steps.add(() -> {
                String used = answer("use");
                if (used.contains("WRONG") || !used.contains("compass right") || !used.contains("banner keeps") || !used.contains("hive has")) {
                    steps.fail("put to use: " + used);
                }
                minecraft.setScreen(null);
                minecraft.player.setXRot(20);
                return true;
            });
            steps.shot("put-up");
        });
        steps.scene("holidays", () -> {
            for (String holiday : List.of("founding", "flowers", "fair", "tournament", "harvest", "gift_exchange")) {
                take("baker", "holiday_" + holiday, null, holiday.equals("founding"));
            }
        });
        steps.scene("events", () -> {
            for (String event : List.of("level", "child", "well", "built", "tournament", "raid", "help")) {
                take("baker", "event_" + event, null, true);
            }
        });
        steps.scene("no-mod", () -> nothing("mechanic", "mod"));
        // It lies at the feet and comes once there is room.
        steps.scene("no-room", () -> {
            ask("fill");
            write("knight", "special_1");
            open();
            button();
            steps.add(() -> {
                List<ItemEntity> lying = minecraft.level.getEntitiesOfClass(ItemEntity.class, new AABB(minecraft.player.blockPosition()).inflate(4),
                        item -> same(item.getItem()));
                if (lying.isEmpty()) {
                    return false;
                }
                if (count() != 0) {
                    steps.fail("it is in the full inventory too");
                }
                LiveRunsClient.report("no room, {} lies at the feet", lying.get(0).getItem());
                minecraft.setScreen(null);
                minecraft.player.setXRot(50);
                return true;
            });
            steps.shot("no-room");
            ask("empty");
            steps.add(() -> count() == 1);
            steps.add(() -> {
                LiveRunsClient.report("picked up once there was room");
                return true;
            });
        });
        // For presents-again: a letter waits for the restart with its present.
        steps.scene("left", () -> write("baker", "special_1"));
    }

    private void again() {
        open();
        signature("after the restart");
        steps.shot("1-left-before", this::aim);
        button();
        steps.add(() -> count() == 1);
        nothing("cook", "special");
        steps.add(() -> command("hvdebug presents " + writer));
        steps.add(() -> chat().stream().anyMatch(line -> line.contains("special presents given 3 of 3")));
        // They go on writing by themselves for three months of the calendar.
        for (int day = 0; day < 72; day++) {
            steps.add(() -> command("hvdebug calendar next"));
            if (day % 12 == 11) {
                open();
                steps.add(() -> {
                    for (MayorBook.Letter letter : BookDriver.contents(minecraft).letters()) {
                        if (letter.id() > taken) {
                            taken = letter.id();
                            LiveRunsClient.report("by themselves: {} {} {}", letter.author(), letter.key(), letter.present());
                            // Other friends have special presents of their own left.
                            if (letter.author().equals(name()) && letter.present().contains("hearthvalley.present.from")) {
                                steps.fail("a special present came again: " + letter);
                            }
                        }
                        BookDriver.letter(minecraft, letter);
                    }
                    return true;
                });
            }
        }
    }

    private void noRoom() {
        for (String mode : List.of("survival", "creative")) {
            for (String thing : List.of("letter", "book", "bouquet")) {
                steps.scene(mode + "-" + thing, () -> noRoom(mode, thing));
            }
        }
    }

    private void noRoom(String mode, String thing) {
        String name = mode + " " + thing;
        ask("mode " + mode);
        ask("fill");
        if (thing.equals("letter")) {
            write("knight", "special_1");
            open();
            button();
        } else {
            ask("hand " + thing);
        }
        String item = Map.of("letter", "minecraft:decorated_pot", "book", "hearthvalley:mayor_book", "bouquet", "hearthvalley:festival_bouquet").get(thing);
        steps.add(() -> {
            minecraft.setScreen(null);
            return !lying(item).isEmpty();
        });
        steps.add(() -> {
            double far = lying(item).getFirst().position().subtract(minecraft.player.position()).horizontalDistance();
            LiveRunsClient.report("{}: lies {} blocks away", name, String.format("%.2f", far));
            if (far > 0.5) {
                steps.fail(name + ": not at the feet");
            }
            minecraft.player.setXRot(80);
            return true;
        });
        // Longer than the two seconds before a dropped thing can be picked up.
        for (int i = 0; i < 8; i++) {
            steps.add(() -> true);
        }
        steps.shot("on-the-ground");
        steps.add(() -> {
            if (lying(item).isEmpty()) {
                steps.fail(name + ": gone while there was no room");
            }
            return true;
        });
        ask("empty");
        steps.add(() -> true);
        steps.add(() -> true);
        steps.add(() -> true);
        steps.add(() -> {
            long have = minecraft.player.getInventory().items.stream().filter(stack -> id(stack).equals(item)).count();
            LiveRunsClient.report("{}: {} in the inventory once there was room", name, have);
            if (have != (thing.equals("book") ? 2 : 1)) {
                steps.fail(name + ": not picked up once there was room");
            }
            return true;
        });
    }

    private List<ItemEntity> lying(String item) {
        return minecraft.level.getEntitiesOfClass(ItemEntity.class, new AABB(minecraft.player.blockPosition()).inflate(6),
                entity -> id(entity.getItem()).equals(item));
    }

    private static String id(ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private void mods() {
        for (String trade : List.of("cook", "baker", "farmer", "builder", "mechanic", "teacher", "deliveryman")) {
            steps.scene(trade, () -> take(trade, "mod", null, true));
        }
        steps.scene("special", () -> take("mechanic", "special_1", null, true));
    }

    /** A letter with a present of this tier comes, is looked at and taken. */
    private void take(String trade, String tier, String item, boolean picture) {
        String name = trade + "-" + tier;
        write(trade, tier);
        open();
        steps.add(() -> {
            if (present.isEmpty()) {
                steps.fail(name + ": nothing came");
            }
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(present.getItem()).toString();
            if (item != null && !id.equals(item)) {
                steps.fail(name + ": " + id + " came instead of " + item);
            }
            if (!words.matches("hearthvalley\\.line\\.letter\\." + about(trade, tier, item) + "\\..*")) {
                steps.fail(name + " is written in the words of " + words);
            }
            if (!tier.startsWith("special") && !present.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().isEmpty()) {
                steps.fail(name + " is signed");
            }
            LiveRunsClient.report("{}: {}", name, words);
            LiveRunsClient.report("{}: {} x{} \"{}\" {}", name, id, present.getCount(), present.getHoverName().getString(),
                    present.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).toList());
            return true;
        });
        if (tier.startsWith("special")) {
            signature(name);
        }
        if (picture) {
            steps.shot(name + (tier.equals("special") ? "-" + item.substring(item.indexOf(':') + 1) : ""), this::aim);
        }
        button();
        steps.add(() -> count() == had + present.getCount());
        steps.add(() -> {
            minecraft.player.getInventory().items.stream().filter(stack -> same(stack) && !ItemStack.isSameItemSameComponents(stack, present))
                    .forEach(stack -> LiveRunsClient.report("{}: the letter had {}, the hands have {}", name, present.getComponentsPatch(), stack.getComponentsPatch()));
            return true;
        });
    }

    /** What a letter with a present of this tier is about, as a pattern. */
    private static String about(String trade, String tier, String item) {
        if (tier.startsWith("event_")) {
            return "gift_event\\." + tier.substring("event_".length());
        }
        return switch (tier) {
            case "first" -> "gift_first";
            // Of their trade or after their character.
            case "common" -> trade.equals("none") ? "gift_own" : "(gift|gift_own)";
            case "special_1" -> "gift_special";
            case "special" -> item.equals("minecraft:decorated_pot") ? "gift_special" : "gift_rare";
            case "special_2", "special_3" -> "gift_rare";
            default -> tier.startsWith("holiday_") ? "holiday" : "gift";
        };
    }

    /** The writer's. */
    private String name() {
        return com.minecolonies.api.colony.IColonyManager.getInstance().getColonyViews(minecraft.level).stream().findFirst().orElseThrow().getCitizen(writer).getName();
    }

    private void signature(String name) {
        steps.inBothLanguages(() -> {
            List<String> lines = present.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Component::getString).toList();
            String who = name();
            LiveRunsClient.report("{}: signed {}", name, lines);
            if (lines.stream().noneMatch(line -> line.contains(who)) || lines.stream().anyMatch(line -> line.contains("hearthvalley.") || line.contains("com.minecolonies"))) {
                steps.fail(name + " isn't signed by " + who + ": " + lines);
            }
            return true;
        });
    }

    /** A letter of this tier comes with nothing in it. */
    private void nothing(String trade, String tier) {
        write(trade, tier);
        steps.add(() -> {
            if (!answer("write").contains("no present")) {
                steps.fail(trade + " " + tier + " should have nothing: " + answer("write"));
            }
            return true;
        });
    }

    private void write(String trade, String tier) {
        ask("write " + trade + " " + tier);
    }

    private void ask(String words) {
        steps.add(() -> {
            minecraft.setScreen(null);
            minecraft.gui.getChat().clearMessages(false);
            minecraft.player.connection.sendChat(PresentSetup.ASK + words);
            return true;
        });
        steps.add(() -> !answer(words).isEmpty());
    }

    private String answer(String words) {
        return chat().stream().filter(line -> line.startsWith(PresentSetup.ANSWER + words)).findFirst().orElse("");
    }

    /** The newest letter open in the book, with the mouse over what came with it. */
    private void open() {
        steps.add(() -> {
            minecraft.setScreen(null);
            BookDriver.screen(minecraft, 960, 540, 2);
            for (int at = 0; at < 9; at++) {
                if (minecraft.player.getInventory().getItem(at).getItem() instanceof MayorBookItem) {
                    minecraft.player.getInventory().selected = at;
                }
            }
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.LETTERS);
            return true;
        });
        steps.add(() -> {
            MayorBook.Letter letter = BookDriver.contents(minecraft).letters().stream().max(Comparator.comparingInt(MayorBook.Letter::id)).orElseThrow();
            BookDriver.letter(minecraft, letter);
            words = letter.key();
            present = letter.present().isEmpty() ? ItemStack.EMPTY : LetterPresents.read(minecraft.level.registryAccess(), letter.present());
            had = count();
            return true;
        });
        steps.add(this::aim);
    }

    /** The mouse over what came with the open letter. */
    private boolean aim() throws ReflectiveOperationException {
        int[] take = minecraft.screen instanceof MayorBookScreen ? BookDriver.tall(minecraft, BUTTON) : null;
        if (take != null) {
            BookDriver.hover(minecraft, 21, take[1]);
        }
        return true;
    }

    private void button() {
        steps.add(() -> {
            int[] take = BookDriver.tall(minecraft, BUTTON);
            if (take == null) {
                return false;
            }
            BookDriver.body(minecraft, take[0], take[1]);
            return true;
        });
    }

    /** The present itself: the client may know bees in a hive in other words than the letter, the signature is the same. */
    private boolean same(ItemStack stack) {
        return stack.is(present.getItem()) && java.util.Objects.equals(stack.get(DataComponents.LORE), present.get(DataComponents.LORE))
                && java.util.Objects.equals(stack.get(DataComponents.CUSTOM_NAME), present.get(DataComponents.CUSTOM_NAME));
    }

    /** How many of the present the player has. */
    private int count() {
        return minecraft.player.getInventory().items.stream().filter(this::same).mapToInt(ItemStack::getCount).sum();
    }

    /** Nothing but the book. */
    private void emptyHands() {
        steps.add(() -> {
            minecraft.player.connection.sendCommand("clear @s");
            minecraft.player.connection.sendCommand("kill @e[type=item,distance=..20]");
            return true;
        });
        steps.add(() -> {
            minecraft.player.connection.sendCommand("item replace entity @s hotbar.0 with hearthvalley:mayor_book");
            return true;
        });
        steps.add(() -> minecraft.player.getInventory().getItem(0).getItem() instanceof MayorBookItem);
    }

    private boolean command(String command) {
        minecraft.player.connection.sendCommand(command);
        return true;
    }

    private List<String> chat() {
        return steps.chat();
    }

    /** One client tick; true when the check is over. */
    boolean tick() {
        return steps.tick();
    }
}
