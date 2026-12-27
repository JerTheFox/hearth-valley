package me.bytefox.hearthvalley;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/** A thing lying in the world: time passes over it, the world is saved, and somebody comes by. */
public final class OnTheGround {
    private static final int NEVER = 32767;

    private OnTheGround() {
    }

    /** As a player drops it: it can be picked up after two seconds. */
    static ItemEntity dropped(ItemStack stack) {
        ServerLevel level = mock(ServerLevel.class);
        when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        ItemEntity thing = new ItemEntity(level, 0, 64, 0, stack, 0, 0, 0);
        thing.setPickUpDelay(40);
        return thing;
    }

    /** What the game counts in so many ticks. */
    public static void pass(ItemEntity thing, int ticks) {
        CompoundTag tag = new CompoundTag();
        thing.addAdditionalSaveData(tag);
        int delay = tag.getShort("PickupDelay");
        tag.putShort("PickupDelay", (short) (delay == NEVER ? NEVER : Math.max(0, delay - ticks)));
        tag.putShort("Age", (short) (tag.getShort("Age") + ticks));
        thing.readAdditionalSaveData(tag);
    }

    static ItemEntity reloaded(ItemEntity thing) {
        ItemEntity again = new ItemEntity(EntityType.ITEM, thing.level());
        again.load(thing.saveWithoutId(new CompoundTag()));
        return again;
    }

    /** All that MineColonies asks before a colonist gathers a thing. */
    public static boolean colonistTakes(ItemEntity thing) {
        return !thing.hasPickUpDelay();
    }

    /** What the game asks as a player with room for the thing touches it. */
    public static boolean playerTakes(Player player, ItemEntity thing) {
        var event = new ItemEntityPickupEvent.Pre(player, thing);
        HandOver.pickUp(event);
        return event.canPickup().isTrue() || event.canPickup().isDefault() && !thing.hasPickUpDelay()
                && (thing.getTarget() == null || thing.getTarget().equals(player.getUUID()));
    }
}
