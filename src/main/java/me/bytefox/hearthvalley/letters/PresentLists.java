package me.bytefox.hearthvalley.letters;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.world.item.ItemStack;

/** The lists presents are taken from, by path: {@code baker/common}, {@code character/joker}, {@code event/raid}. */
@FunctionalInterface
public interface PresentLists {
    /**
     * One thing of a list.
     *
     * @param mod    the mod it is from, "" for the game's own and MineColonies'
     * @param weight how many chances it has, one for most
     * @param make   the thing itself, made anew each time; empty if nothing came of it
     */
    record Thing(String mod, double weight, Supplier<ItemStack> make) {
    }

    /** Everything the list has now; empty if there is no such list. */
    List<Thing> of(String list);
}
