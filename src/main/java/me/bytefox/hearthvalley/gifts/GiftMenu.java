package me.bytefox.hearthvalley.gifts;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.talk.TalkClick;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The gift window from the talk menu: one slot for one gift above the player's inventory, Give and Cancel. Whatever is
 * in the slot when Give is pressed is a gift; Cancel or closing the window gives it back. MineColonies' own inventory
 * window stays for work: what goes in there is never taken for a gift.
 */
public final class GiftMenu extends AbstractContainerMenu {
    public static final int GIVE = 0;
    public static final int CANCEL = 1;
    /** Where the gift slot and the player's inventory sit in the window, in pixels. */
    public static final int GIFT_X = 26;
    public static final int GIFT_Y = 42;
    public static final int INVENTORY_Y = 72;

    /** Gives the gift on the server, set by the mod when it starts: whether the colonist took it. */
    @FunctionalInterface
    public interface Giver {
        boolean give(ServerPlayer player, ICitizenData citizen, ItemStack gift);
    }

    /**
     * The window's header: the colonist's job, friendship in half hearts, this week's gifts so far of how many, and how
     * many more colonists the player can bring one of today's holiday's treats, -1 when the day has none.
     */
    public record Header(String jobKey, int halfHearts, int given, int perWeek, boolean birthday, int treats) {
        static final Header NONE = new Header("", 0, 0, 0, false, -1);
    }

    /** The header for the player and the colonist: set by the mod when it starts. */
    @FunctionalInterface
    public interface Headers {
        Header of(ServerPlayer player, ICitizenData citizen);
    }

    static volatile Headers headers = (player, citizen) -> Header.NONE;

    /** What the player knows of an item for the colonist, as {@link GiftService.Hint}: set by the mod when it starts. */
    @FunctionalInterface
    public interface Hinter {
        GiftService.Hint hint(ServerPlayer player, ICitizenData citizen, ItemStack item);
    }

    static volatile Giver giver = (player, citizen, gift) -> false;
    static volatile Hinter hinter = (player, citizen, item) -> GiftService.Hint.UNKNOWN;
    /** The window closed: the colonist the player talked to is let go. */
    static volatile java.util.function.Consumer<ServerPlayer> closed = player -> {
    };
    /** Cancel: back to the talk menu with the colonist. */
    static volatile java.util.function.BiConsumer<ServerPlayer, ICitizenData> back = (player, citizen) -> {
    };
    /** Whether a gift from the player counts with the colonist now. */
    static volatile java.util.function.BiPredicate<ServerPlayer, ICitizenData> counts = (player, citizen) -> false;

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, HearthValley.MODID);
    public static final DeferredHolder<MenuType<?>, MenuType<GiftMenu>> TYPE = MENUS.register("gift",
            () -> IMenuTypeExtension.create((id, inventory, buf) -> new GiftMenu(id, inventory, buf.readVarInt(), buf.readVarInt(),
                    new Header(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readVarInt()))));

    private final SimpleContainer gift = new SimpleContainer(1);
    private final int colonyId;
    private final int citizenId;
    /** What the player knows of the item in the slot, a {@link GiftService.Hint} ordinal: kept by the server, shown by the client. */
    private final net.minecraft.world.inventory.DataSlot hint = net.minecraft.world.inventory.DataSlot.standalone();

    /** For the client's screen; the server's own window doesn't need it. */
    private final Header header;

    private GiftMenu(int id, Inventory inventory, int colonyId, int citizenId, Header header) {
        super(TYPE.get(), id);
        this.colonyId = colonyId;
        this.citizenId = citizenId;
        this.header = header;
        addDataSlot(hint);
        if (inventory.player instanceof ServerPlayer server) {
            gift.addListener(container -> hint.set(hintFor(server).ordinal()));
        }
        // One thing at a time: a shift click or an inventory mod moves one from a stack, the rest stays with the player.
        addSlot(new Slot(gift, 0, GIFT_X, GIFT_Y) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return giftable(stack, inventory.player.registryAccess());
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, INVENTORY_Y + 58));
        }
    }

    public static void register(IEventBus modBus, Giver give, java.util.function.BiPredicate<ServerPlayer, ICitizenData> count,
                                java.util.function.Consumer<ServerPlayer> close, Hinter hint,
                                java.util.function.BiConsumer<ServerPlayer, ICitizenData> talk, Headers header) {
        MENUS.register(modBus);
        headers = header;
        giver = give;
        counts = count;
        closed = close;
        hinter = hint;
        back = talk;
    }

    /** Whether the player has the gift window open for this colonist: the talk menu closing under it keeps them waiting. */
    public static boolean openFor(Player player, int colonyId, int citizenId) {
        return player.containerMenu instanceof GiftMenu menu && menu.colonyId == colonyId && menu.citizenId == citizenId;
    }

    /**
     * Whether the item can be a gift: not a container with things inside (a filled shulker box, a bundle, a chest picked
     * up with its contents, another mod's basket or jar), or all of it would go with the one gift;
     * and not what a holiday handed the player, which has its own use and their name on it.
     */
    public static boolean giftable(ItemStack stack, net.minecraft.core.HolderLookup.Provider registries) {
        var container = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        var bundle = stack.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
        return !me.bytefox.hearthvalley.calendar.HolidayItem.is(stack) && (container == null || container.nonEmptyStream().findAny().isEmpty()) && (bundle == null || bundle.isEmpty())
                && !stack.has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA) && !Contents.inside(stack, registries);
    }

    /** Opens the gift window for a colonist the player is talking to. */
    public static void open(ServerPlayer player, ICitizenData citizen) {
        int colony = citizen.getColony().getID();
        int id = citizen.getId();
        Header header = headers.of(player, citizen);
        player.openMenu(new SimpleMenuProvider((window, inventory, who) -> new GiftMenu(window, inventory, colony, id, header),
                Component.literal(citizen.getName())), buf -> {
            buf.writeVarInt(colony);
            buf.writeVarInt(id);
            buf.writeUtf(header.jobKey());
            buf.writeVarInt(header.halfHearts());
            buf.writeVarInt(header.given());
            buf.writeVarInt(header.perWeek());
            buf.writeBoolean(header.birthday());
            buf.writeVarInt(header.treats());
        });
    }

    public Header header() {
        return header;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer server)) {
            return button == GIVE || button == CANCEL;
        }
        if (button == GIVE) {
            ICitizenData citizen = colonist(server);
            ItemStack stack = gift.getItem(0);
            if (citizen == null || stack.isEmpty() || !counts.test(server, citizen) || !useful(hintFor(server))) {
                return false;
            }
            // Not taken (it means nothing to them): it stays in the slot, and closing gives it back.
            if (giver.give(server, citizen, stack.copy())) {
                gift.setItem(0, ItemStack.EMPTY);
            }
            server.closeContainer();
            return true;
        }
        if (button == CANCEL) {
            // Not now: the gift goes back to the player and the talk with the colonist goes on.
            ICitizenData citizen = colonist(server);
            server.closeContainer();
            if (citizen != null) {
                back.accept(server, citizen);
            }
            return true;
        }
        return false;
    }

    /** Shift click moves a stack between the gift slot and the player's inventory. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index == 0 ? moveItemStackTo(stack, 1, slots.size(), true) : moveItemStackTo(stack, 0, 1, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        // Not given: back to the player, or at their feet.
        clearContainer(player, gift);
        if (player instanceof ServerPlayer server) {
            closed.accept(server);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return !(player instanceof ServerPlayer server) || colonist(server) != null;
    }

    /** What the player knows of the item in the slot. */
    public GiftService.Hint hint() {
        GiftService.Hint[] hints = GiftService.Hint.values();
        return hints[Math.max(0, Math.min(hints.length - 1, hint.get()))];
    }

    private GiftService.Hint hintFor(ServerPlayer player) {
        ItemStack stack = gift.getItem(0);
        ICitizenData citizen = stack.isEmpty() ? null : colonist(player);
        return citizen == null ? GiftService.Hint.UNKNOWN : hinter.hint(player, citizen, stack);
    }

    /** Whether there is any use giving it: not a miss, nor what they were given this week already. */
    public static boolean useful(GiftService.Hint hint) {
        return hint != GiftService.Hint.MISSED && hint != GiftService.Hint.AGAIN;
    }

    /** The colonist, if they are still there and within reach. */
    private ICitizenData colonist(ServerPlayer player) {
        try {
            IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, player.level().dimension());
            ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(citizenId);
            return citizen != null && !Colonies.hostile(player, colony) && citizen.getEntity().map(body -> body.isAlive() && TalkClick.inReach(body.distanceTo(player), true))
                    .orElse(false) ? citizen : null;
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.warn("Couldn't find colonist {} of colony {} for a gift", citizenId, colonyId, e);
            return null;
        }
    }
}
