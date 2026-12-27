package me.bytefox.hearthvalley.requests;

import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A request to try the rest out with, some lanterns to bring: no colonist asks for it by themselves, only {@code /hvdebug request give} does. */
public final class PracticeErrand implements Errand {
    private static final String COUNT = "count";

    @Override
    public String id() {
        return "practice";
    }

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return true;
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        request.data().putInt(COUNT, 2 * (request.difficulty().ordinal() + 1));
    }

    @Override
    public Optional<Need> need(Request request) {
        return Optional.of(Need.thing(new ItemStack(Items.LANTERN, count(request))));
    }

    @Override
    public Set<Item> things(Request request) {
        return Set.of(Items.LANTERN);
    }

    @Override
    public boolean ready(Request request, ServerPlayer player) {
        return player.getInventory().countItem(Items.LANTERN) >= count(request);
    }

    @Override
    public boolean handOver(Request request, ServerPlayer player) {
        if (!ready(request, player)) {
            return false;
        }
        Inventory inventory = player.getInventory();
        int left = count(request);
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            if (inventory.getItem(slot).is(Items.LANTERN)) {
                left -= inventory.removeItem(slot, left).getCount();
            }
        }
        return true;
    }

    private static int count(Request request) {
        return request.data().getInt(COUNT);
    }
}
