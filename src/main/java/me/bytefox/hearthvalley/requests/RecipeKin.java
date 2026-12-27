package me.bytefox.hearthvalley.requests;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

/** What is made of what, one recipe away: a reward isn't made of the thing asked for, nor what that thing is made of. */
public final class RecipeKin {
    private RecipeKin() {
    }

    public static Set<Item> of(Collection<RecipeHolder<?>> recipes, HolderLookup.Provider registries, Set<Item> things) {
        Set<Item> kin = new HashSet<>();
        for (RecipeHolder<?> holder : recipes) {
            try {
                add(kin, holder.value(), registries, things);
            } catch (RuntimeException | LinkageError e) {
                // Another mod's recipe that can't say what it makes says nothing about the reward either.
            }
        }
        return kin;
    }

    private static void add(Set<Item> kin, Recipe<?> recipe, HolderLookup.Provider registries, Set<Item> things) {
        ItemStack result = recipe.getResultItem(registries);
        if (result == null || result.isEmpty()) {
            return;
        }
        boolean wanted = things.contains(result.getItem());
        for (Ingredient ingredient : recipe.getIngredients()) {
            for (ItemStack part : ingredient.getItems()) {
                if (wanted) {
                    kin.add(part.getItem());
                }
                if (things.contains(part.getItem())) {
                    kin.add(result.getItem());
                }
            }
        }
    }
}
