package me.bytefox.hearthvalley.requests;

import java.util.Optional;
import java.util.Set;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** What rewards need of the game: the server's currency, the items there are and the recipes. */
public interface RewardWorld {
    Payment.Settings payment();

    /** Empty if no installed mod has it. */
    Optional<Item> item(ResourceLocation id);

    /** Everything made of any of these, and everything they are made of, by one recipe. */
    Set<Item> kin(Set<Item> things);
}
