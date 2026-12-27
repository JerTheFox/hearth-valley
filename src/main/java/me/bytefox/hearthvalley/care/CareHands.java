package me.bytefox.hearthvalley.care;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.CommonHooks;

/** Care done in the world, on the spot: hearts back, the poison gone, a meal eaten, armour mended a little, an effect. */
public final class CareHands implements Care.Hands {
    /** Health points of a player with ten hearts; one with more is healed the same share. */
    private static final float USUAL_HEALTH = 20;
    private static final int HEART = 2;
    /** Hunger a meal takes away, as a steak does; no saturation. */
    private static final int MEAL = 8;
    private static final int FULL = 20;
    /** How much of each worn piece's wear a smith mends, and how worn one has to be for them to take it up. */
    private static final double MEND = 0.1;
    private static final double WORN = 0.25;
    private static final int MINUTE = 60 * 20;

    @Override
    public boolean help(ServerPlayer player, ICitizenData helper, Help help) {
        Component line = line(player, helper, help);
        boolean done = switch (help.kind()) {
            case Help.CURE -> cure(player, help);
            case Help.FOOD -> feed(player);
            case Help.REPAIR -> mend(player);
            case Help.BOOST, Help.CHEER -> effect(player, help);
            default -> heal(player, help.hearts());
        };
        if (done) {
            player.displayClientMessage(line, true);
        }
        return done;
    }

    /** The line over the hotbar: who helps and with what. Made before the help, while the player still has the wither. */
    private static Component line(ServerPlayer player, ICitizenData helper, Help help) {
        if (help.effect() != null) {
            return Component.translatable("hearthvalley.care." + help.kind(), helper.getName(), name(help.effect()), help.minutes());
        }
        boolean wither = help.kind().equals(Help.CURE) && player.hasEffect(MobEffects.WITHER) && !player.hasEffect(MobEffects.POISON);
        return Component.translatable("hearthvalley.care." + (wither ? "wither" : help.kind()), helper.getName());
    }

    /** The effect as the game calls it, its level too past the first. */
    private static Component name(CareTable.Effect effect) {
        MutableComponent name = instance(effect, 0).map(known -> Component.translatable(known.getDescriptionId())).orElseGet(Component::empty);
        return effect.level() <= 1 ? name : Component.translatable("potion.withAmplifier", name,
                Component.translatable("potion.potency." + (effect.level() - 1)));
    }

    private static boolean heal(ServerPlayer player, int hearts) {
        player.heal(hearts * HEART * Math.max(1, player.getMaxHealth() / USUAL_HEALTH));
        return true;
    }

    private static boolean cure(ServerPlayer player, Help help) {
        for (MobEffectInstance effect : new ArrayList<>(player.getActiveEffects())) {
            if (effect.is(MobEffects.POISON) || effect.is(MobEffects.WITHER) || help.everything() && harmfulOfTheGame(effect.getEffect())) {
                player.removeEffect(effect.getEffect());
            }
        }
        return help.hearts() == 0 || heal(player, help.hearts());
    }

    /** Another mod's effect may be part of its game: it stays. */
    private static boolean harmfulOfTheGame(Holder<MobEffect> effect) {
        return effect.value().getCategory() == MobEffectCategory.HARMFUL
                && effect.unwrapKey().filter(key -> key.location().getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)).isPresent();
    }

    private static boolean feed(ServerPlayer player) {
        int food = player.getFoodData().getFoodLevel();
        if (food >= FULL) {
            return false;
        }
        player.getFoodData().setFoodLevel(Math.min(FULL, food + MEAL));
        return true;
    }

    private static boolean mend(ServerPlayer player) {
        List<ItemStack> armour = new ArrayList<>();
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            ItemStack worn = player.getItemBySlot(slot);
            // Wings take the place of armour, but they are no work for a smith.
            if (worn.isDamageableItem() && worn.isDamaged() && !(worn.getItem() instanceof ElytraItem)) {
                armour.add(worn);
            }
        }
        if (armour.stream().noneMatch(worn -> worn.getDamageValue() > worn.getMaxDamage() * WORN)) {
            return false;
        }
        armour.forEach(worn -> worn.setDamageValue(Math.max(0, worn.getDamageValue() - (int) Math.ceil(worn.getMaxDamage() * MEND))));
        return true;
    }

    private static boolean effect(ServerPlayer player, Help help) {
        Optional<MobEffectInstance> given = instance(help.effect(), help.minutes() * MINUTE);
        // A stronger one of a beacon hides ours until it runs out: that is no refusal, though the game says nothing changed.
        if (given.isEmpty() || !wanted(player, given.get())) {
            return false;
        }
        player.addEffect(given.get());
        return true;
    }

    @Override
    public boolean takes(ServerPlayer player, CareTable.Effect effect) {
        return instance(effect, MINUTE).filter(given -> wanted(player, given)).isPresent();
    }

    /** Whether the game and other mods let the player have it, and they don't have as good for a minute more. */
    private static boolean wanted(ServerPlayer player, MobEffectInstance given) {
        MobEffectInstance has = player.getEffect(given.getEffect());
        return (has == null || has.getAmplifier() < given.getAmplifier() || !has.isInfiniteDuration() && has.getDuration() < MINUTE)
                && CommonHooks.canMobEffectBeApplied(player, given, null);
    }

    /** Nothing for an effect the game doesn't know. */
    private static Optional<MobEffectInstance> instance(CareTable.Effect effect, int ticks) {
        return Optional.ofNullable(ResourceLocation.tryParse(effect.id())).flatMap(BuiltInRegistries.MOB_EFFECT::getHolder)
                .map(known -> new MobEffectInstance(known, ticks, Math.max(0, effect.level() - 1)));
    }

    /** The colony's colonists out in the world, how far each stands from the player and whether they see them. */
    public static List<Care.Near> nearby(IColony colony, ServerPlayer player) {
        List<Care.Near> near = new ArrayList<>();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            citizen.getEntity().filter(AbstractEntityCitizen::isAlive).ifPresent(body -> near.add(
                    new Care.Near(citizen, Math.sqrt(body.distanceToSqr(player)), () -> body.hasLineOfSight(player))));
        }
        return near;
    }
}
