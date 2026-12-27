package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.HearthValleyApi;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Gifts on real MineColonies: what goes into a colonist's inventory through MineColonies' window stays there (carrots
 * for a cure are not a gift); the gift window from the talk menu takes a cake as a gift and gives back bread on
 * Cancel. The window stays open a moment first for the client's screenshot {@code live-gift-window.png}.
 */
final class GiftCheck {
    /** Ticks the window stays open before Give, for the screenshot. */
    private static final int SHOW_TICKS = 60;
    private static final List<GiftGiven> GIVEN = new ArrayList<>();

    private final ServerPlayer player;
    private final ICitizenData colonist;
    private int ticks;

    private GiftCheck(ServerPlayer player, ICitizenData colonist) {
        this.player = player;
        this.colonist = colonist;
    }

    static void run(ServerPlayer player, IColony colony) {
        HearthValleyApi.events().on(GiftGiven.class, GIVEN::add);
        LiveRuns.placeColonist(player, colony);
        ICitizenData colonist = colony.getCitizenManager().getCivilian(LiveRuns.placed);
        if (colonist == null) {
            LiveRuns.report("FAIL, no colonist in front of the player");
            return;
        }
        // Other runs in this world may have given this week's gifts already: the check starts from an empty week.
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug gifts reset " + colonist.getId());
        GiftCheck check = new GiftCheck(player, colonist);
        LiveRuns.ongoing = check::tick;
    }

    private void tick() {
        if (ticks++ == 0) {
            // MineColonies' own window: carrots put in stay for the colonist, nothing is taken for a gift.
            ItemStack left = new ItemStack(Items.CARROT, 2);
            for (int slot = 0; slot < colonist.getInventory().getSlots() && !left.isEmpty(); slot++) {
                left = colonist.getInventory().insertItem(slot, left, false);
            }
            GiftMenu.open(player, colonist);
            player.containerMenu.getSlot(0).set(new ItemStack(Items.CAKE));
            LiveRuns.report("gift window open: {}", player.containerMenu instanceof GiftMenu);
            return;
        }
        if (ticks < SHOW_TICKS) {
            return;
        }
        LiveRuns.done();
        int before = GIVEN.size();
        boolean given = player.containerMenu instanceof GiftMenu menu && menu.clickMenuButton(player, GiftMenu.GIVE);
        boolean cake = GIVEN.size() > before && count(Items.CAKE) == 0 && !(player.containerMenu instanceof GiftMenu);
        LiveRuns.report("cake given to {}: {}, {}", colonist.getName(), given && cake,
                cake ? GIVEN.get(GIVEN.size() - 1).taste() + ", counted " + GIVEN.get(GIVEN.size() - 1).counted() : "not taken");

        // The same thing again this week: the window says it won't count, doesn't take it and gives it back.
        GiftMenu.open(player, colonist);
        player.containerMenu.getSlot(0).set(new ItemStack(Items.CAKE));
        GiftService.Hint hint = ((GiftMenu) player.containerMenu).hint();
        boolean again = player.containerMenu.clickMenuButton(player, GiftMenu.GIVE);
        player.containerMenu.clickMenuButton(player, GiftMenu.CANCEL);
        boolean hinted = hint == GiftService.Hint.AGAIN && !again && player.getInventory().countItem(Items.CAKE) == 1;
        LiveRuns.report("a cake again: the window knows {}, taken {}, cakes back with the player {}", hint, again,
                player.getInventory().countItem(Items.CAKE));

        // A shift click on a stack of bread moves one loaf; Cancel gives it back.
        player.getInventory().add(new ItemStack(Items.BREAD, 16));
        GiftMenu.open(player, colonist);
        int breadSlot = -1;
        for (int i = 1; i < player.containerMenu.slots.size(); i++) {
            if (player.containerMenu.getSlot(i).getItem().is(Items.BREAD)) {
                breadSlot = i;
            }
        }
        player.containerMenu.quickMoveStack(player, breadSlot);
        int inSlot = player.containerMenu.getSlot(0).getItem().getCount();
        LiveRuns.report("shift click on 16 bread: {} in the gift slot, {} left", inSlot, player.getInventory().countItem(Items.BREAD));
        before = GIVEN.size();
        player.containerMenu.clickMenuButton(player, GiftMenu.CANCEL);
        boolean back = inSlot == 1 && GIVEN.size() == before && player.getInventory().countItem(Items.BREAD) == 16;
        LiveRuns.report("bread on Cancel back with the player: {}", back);

        // Something else the same day: one gift a day, the window doesn't take it and gives it back.
        GiftMenu.open(player, colonist);
        player.containerMenu.getSlot(0).set(new ItemStack(Items.DIAMOND));
        boolean second = player.containerMenu.clickMenuButton(player, GiftMenu.GIVE);
        player.containerMenu.clickMenuButton(player, GiftMenu.CANCEL);
        boolean refused = !second && player.getInventory().countItem(Items.DIAMOND) == 1;
        LiveRuns.report("a second gift the same day refused and the diamond back: {}", refused);

        int carrots = 0;
        for (int slot = 0; slot < colonist.getInventory().getSlots(); slot++) {
            ItemStack stack = colonist.getInventory().getStackInSlot(slot);
            carrots += stack.is(Items.CARROT) ? stack.getCount() : 0;
        }
        LiveRuns.report("carrots in the colonist's own inventory: {}", carrots);
        LiveRuns.report(given && cake && back && refused && hinted && carrots >= 2
                ? "PASS, the gift window gives and gives back; MineColonies' inventory is the colonist's own"
                : "FAIL, see above");
    }

    private int count(Item item) {
        int count = player.getInventory().countItem(item);
        for (int slot = 0; slot < colonist.getInventory().getSlots(); slot++) {
            ItemStack stack = colonist.getInventory().getStackInSlot(slot);
            count += stack.is(item) ? stack.getCount() : 0;
        }
        return count;
    }

    /** A gift through the gift window at once, for runs that only need one given; whether it was taken. */
    static boolean give(ServerPlayer player, ICitizenData citizen, ItemStack item) {
        int before = GIVEN.size();
        HearthValleyApi.events().on(GiftGiven.class, GIVEN::add);
        GiftMenu.open(player, citizen);
        if (!(player.containerMenu instanceof GiftMenu menu)) {
            return false;
        }
        menu.getSlot(0).set(item);
        if (!menu.clickMenuButton(player, GiftMenu.GIVE)) {
            // Left open on the server, it would later close whatever screen the client has by then.
            player.closeContainer();
        }
        return GIVEN.size() > before;
    }
}
