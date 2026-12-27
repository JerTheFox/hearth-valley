package me.bytefox.hearthvalley.colony;

import com.minecolonies.api.colony.IColony;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * A colony as the mod keeps it: MineColonies numbers the colonies of each dimension on their own, so a number alone
 * may mean two of them. As text {@code 1@minecraft/overworld}, without a colon: that parts the pieces of longer keys
 * ({@code colony:citizen:player}).
 */
public record ColonyKey(int id, ResourceKey<Level> dimension) {
    public static ColonyKey of(IColony colony) {
        return new ColonyKey(colony.getID(), colony.getDimension());
    }

    /** The colony a text names, as {@link #toString} writes it. */
    public static ColonyKey parse(String text) {
        int at = text.indexOf('@');
        int slash = text.indexOf('/', at);
        return new ColonyKey(Integer.parseInt(text.substring(0, at)), ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath(text.substring(at + 1, slash), text.substring(slash + 1))));
    }

    /** What the keys of the colony's colonists start with; {@link Citizens} makes them and takes them apart. */
    public String prefix() {
        return this + ":";
    }

    @Override
    public String toString() {
        ResourceLocation at = dimension.location();
        return id + "@" + at.getNamespace() + "/" + at.getPath();
    }
}
