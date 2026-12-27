package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.gifts.GiftData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The server's part of {@link TasteCheck}; apart from it, as the server can't load a class that plays the client. */
final class TasteSetup {
    static final String GUESS = "[live run] guess: ";
    /** What a grumbler loves by character; one of these is left out of a set of their own. */
    private static final List<String> LOVED = List.of("minecraft:cooked_mutton", "minecraft:leather_boots");

    private TasteSetup() {
    }

    /** Server side: a grumbler, and two of a thing their character loves that isn't in their own set. */
    static void prepare(ServerPlayer player, ICitizenData citizen) {
        for (String command : List.of("character " + citizen.getId() + " grumbler", "tastes " + citizen.getId())) {
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug " + command);
        }
        String set = player.server.overworld().getDataStorage().computeIfAbsent(GiftData.factory(), GiftData.NAME).save(new CompoundTag(), player.registryAccess())
                .getCompound("sets").getCompound(Citizens.key(citizen)).toString();
        String left = LOVED.stream().filter(id -> !set.contains(id)).findFirst().orElse("");
        LiveRuns.report(left.isEmpty() ? "FAIL, no fair guess outside the set {}" : "a fair guess: " + left, set);
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(left)), 2));
        player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(left)), 1));
        player.sendSystemMessage(Component.literal(GUESS + left));
    }
}
