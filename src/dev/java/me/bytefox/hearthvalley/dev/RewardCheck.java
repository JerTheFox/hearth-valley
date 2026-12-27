package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

/**
 * {@code reward} (HV-77): what a colonist gives for a request in a real world: the pay promised is the pay that comes, a full
 * inventory loses nothing, a restart gives nothing twice. With Create: Numismatics in {@code run/mods} the pay is its coins,
 * without it emeralds: the same scenes, run once each way.
 */
final class RewardCheck {
    private static final Map<String, Integer> COINS = Map.of("spur", 1, "bevel", 8, "sprocket", 16, "cog", 64, "crown", 512, "sun", 4096);
    private static final Pattern WORTH = Pattern.compile("worth (\\d+) emeralds");
    /** In the client's folder: whose request waits over the restart, and what it is worth. */
    private static final Path NOTE = Path.of("live-run-reward");

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(10, 60, () -> { });
    private final boolean coins = ModList.get().isLoaded("numismatics");
    private int colonist;
    private int worth;

    RewardCheck(int colonist) {
        this.colonist = colonist;
        LiveRunsClient.report("reward: the pay is {}", coins ? "coins" : "emeralds");
        if (LiveRuns.run().equals("reward")) {
            steps.scene("window", this::window);
            steps.scene("full", this::full);
            steps.scene("debug", this::debug);
            steps.scene("keep", this::keep);
        } else {
            steps.scene("once", this::once);
        }
    }

    boolean tick() {
        return steps.tick();
    }

    private void command(String command) {
        steps.add(() -> {
            minecraft.player.connection.sendCommand(command.replace("%c", String.valueOf(colonist)));
            return true;
        });
    }

    private void clearChat() {
        steps.add(() -> {
            minecraft.gui.getChat().clearMessages(false);
            return true;
        });
    }

    private void told(String words) {
        steps.add(() -> steps.chat().stream().anyMatch(line -> line.contains(words)));
    }

    /** An empty inventory and a hard request, taken; its worth is read from the chat. */
    private void taken() {
        command("gamemode survival");
        command("clear @s");
        command("hvdebug request close %c");
        clearChat();
        command("hvdebug request give %c practice hard");
        steps.add(() -> {
            for (String line : steps.chat()) {
                Matcher found = WORTH.matcher(line);
                if (found.find()) {
                    worth = Integer.parseInt(found.group(1));
                    LiveRunsClient.report("reward: {}", line);
                    return true;
                }
            }
            return false;
        });
        steps.add(() -> {
            if (worth < 20 || worth > 32) {
                steps.fail("a hard one is worth " + worth);
            }
            return true;
        });
        command("hvdebug request take %c");
        told("practice, taken");
    }

    private static int emeralds(List<ItemStack> stacks, boolean coins) {
        int sum = 0;
        for (ItemStack stack : stacks) {
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (coins && id.getNamespace().equals("numismatics")) {
                sum += COINS.get(id.getPath()) * stack.getCount();
            } else if (!coins && stack.is(Items.EMERALD)) {
                sum += stack.getCount();
            }
        }
        return coins ? sum / 8 : sum;
    }

    private List<ItemStack> carried() {
        var inventory = minecraft.player.getInventory();
        return IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).filter(stack -> !stack.isEmpty()).toList();
    }

    private List<ItemStack> lying() {
        return minecraft.level.getEntitiesOfClass(ItemEntity.class, minecraft.player.getBoundingBox().inflate(3)).stream().map(ItemEntity::getItem).toList();
    }

    /** All of the pay is there, and a thing beside it. */
    private void paid() {
        steps.add(() -> emeralds(carried(), coins) == worth && carried().stream().anyMatch(stack -> !money(stack)));
        steps.add(() -> {
            LiveRunsClient.report("reward: worth {}, carried {}", worth, carried());
            return true;
        });
    }

    private static boolean money(ItemStack stack) {
        return stack.is(Items.EMERALD) || BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("numismatics");
    }

    /** Done, it is handed in as the thanks are shown in MineColonies' window. */
    private void window() {
        taken();
        steps.add(() -> {
            if (!carried().isEmpty()) {
                steps.fail("something came before it was handed in: " + carried());
            }
            return true;
        });
        command("hvdebug request done %c");
        told("practice, done");
        steps.add(() -> {
            for (var entity : minecraft.level.entitiesForRendering()) {
                if (entity instanceof com.minecolonies.api.entity.citizen.AbstractEntityCitizen citizen && citizen.getCivilianID() == colonist) {
                    minecraft.gameMode.interact(minecraft.player, entity, InteractionHand.MAIN_HAND);
                    return true;
                }
            }
            return false;
        });
        paid();
        steps.shot("1-carried", () -> {
            if (!(minecraft.screen instanceof InventoryScreen)) {
                minecraft.setScreen(new InventoryScreen(minecraft.player));
            }
            return true;
        });
    }

    /** What doesn't fit lies at the feet with the line over the hotbar, is the player's alone and comes once there is room. */
    private void full() {
        for (String language : List.of("ru_ru", "en_us")) {
            taken();
            command("kill @e[type=item]");
            for (int slot = 0; slot < 27; slot++) {
                command("item replace entity @s inventory." + slot + " with minecraft:dirt 64");
            }
            for (int slot = 0; slot < 9; slot++) {
                command("item replace entity @s hotbar." + slot + " with minecraft:dirt 64");
            }
            command("hvdebug request done %c");
            told("practice, done");
            steps.add(() -> {
                Scenes.language(minecraft, language);
                minecraft.gui.getChat().clearMessages(false);
                return minecraft.player.getInventory().getFreeSlot() < 0;
            });
            steps.calm();
            command("hvdebug request handin %c");
            steps.add(() -> emeralds(lying(), coins) == worth && lying().stream().anyMatch(stack -> !money(stack)));
            told("practice, handed_in");
            clearChat();
            // A frame without the chat over the line.
            steps.add(() -> true);
            steps.snap("line-" + language.substring(0, 2));
            steps.hurry();
            steps.add(() -> {
                Scenes.language(minecraft, "en_us");
                return true;
            });
            command("data get entity @e[type=item,sort=nearest,limit=1] Owner");
            told("entity data");
            command("clear @s minecraft:dirt");
            paid();
        }
    }

    private void debug() {
        command("clear @s");
        clearChat();
        for (String difficulty : List.of("easy", "medium", "hard")) {
            command("hvdebug request reward %c " + difficulty);
            told(", " + difficulty + ": ");
        }
        steps.shot("1-chat");
    }

    /** Done and not handed in when the server stops. */
    private void keep() {
        taken();
        command("hvdebug request done %c");
        told("practice, done");
        steps.add(() -> {
            write(colonist + " " + worth);
            return true;
        });
    }

    private static void write(String note) {
        try {
            Files.writeString(NOTE, note);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String[] noted() {
        try {
            return Files.readString(NOTE).split(" ");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void once() {
        steps.add(() -> {
            String[] note = noted();
            colonist = Integer.parseInt(note[0]);
            worth = Integer.parseInt(note[1]);
            return true;
        });
        command("clear @s");
        command("hvdebug request handin %c");
        paid();
        clearChat();
        command("hvdebug request handin %c");
        told("asks for nothing");
        paid();
    }
}
