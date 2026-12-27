package me.bytefox.hearthvalley.book;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * Which colony a mayor's book belongs to, as MineColonies' clipboard does: kept on the item (the colony's id, its
 * dimension and its name for the tooltip). A colonist hands over a book of their colony; Shift + right click on a hut
 * of one's colony binds a book to it; a book with none opened by a player with only one colony binds to it.
 */
public final class BookBinding {
    private static final String ID = "hearthvalley_colony";
    private static final String DIMENSION = "hearthvalley_colony_dimension";
    private static final String NAME = "hearthvalley_colony_name";

    private BookBinding() {
    }

    public static OptionalInt colony(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(ID) ? OptionalInt.empty() : OptionalInt.of(data.copyTag().getInt(ID));
    }

    /** The bound colony's name as it was when the book was bound; "" for a book with none. */
    public static String name(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().getString(NAME);
    }

    public static void bind(ItemStack stack, IColony colony) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putInt(ID, colony.getID());
            tag.putString(DIMENSION, colony.getDimension().location().toString());
            tag.putString(NAME, colony.getName());
        });
    }

    /** The colony the book belongs to, if it still exists. */
    static IColony resolve(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(ID)) {
            return null;
        }
        var tag = data.copyTag();
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(DIMENSION));
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension == null ? Level.OVERWORLD.location() : dimension);
        return IColonyManager.getInstance().getColonyByDimension(tag.getInt(ID), key);
    }

    /**
     * The colony the player opens the book for: the one it belongs to, if they still have a place in it; a book with
     * none is bound first to the player's only colony. Empty with a word to the player
     * when there is none to open.
     */
    public static Optional<IColony> open(ServerPlayer player, ItemStack stack) {
        if (colony(stack).isPresent()) {
            IColony colony = resolve(stack);
            if (colony == null) {
                player.displayClientMessage(Component.translatable("hearthvalley.book.bound.gone", name(stack)), true);
                return Optional.empty();
            }
            if (Colonies.role(player, colony) == Colonies.Role.OTHER) {
                player.displayClientMessage(Component.translatable("hearthvalley.book.bound.no_access", colony.getName()), true);
                return Optional.empty();
            }
            return Optional.of(colony);
        }
        // A book with no colony binds itself only when there is no choosing: the player has one colony.
        List<IColony> mine = Colonies.all().stream().filter(colony -> Colonies.role(player, colony) != Colonies.Role.OTHER).toList();
        IColony here = mine.size() == 1 ? mine.get(0) : null;
        if (here == null) {
            player.displayClientMessage(Component.translatable("hearthvalley.book.bound.none"), true);
            return Optional.empty();
        }
        bind(stack, here);
        player.displayClientMessage(Component.translatable("hearthvalley.book.bound", here.getName()), true);
        return Optional.of(here);
    }
}
