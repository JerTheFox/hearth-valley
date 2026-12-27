package me.bytefox.hearthvalley.book;

import java.util.List;
import java.util.function.BiConsumer;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mayor's book as an item: a right click opens it for the colony it belongs to (see {@link BookBinding}); Shift +
 * right click on a building of one's colony binds it there, as MineColonies' clipboard. A colonist hands over a book of
 * their colony; a lost one is crafted again.
 */
public final class MayorBookItem extends Item {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    public static final DeferredItem<MayorBookItem> BOOK = ITEMS.register("mayor_book", () -> new MayorBookItem(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** Opens the book for a player, on the server; set by the mod at start. */
    private static BiConsumer<ServerPlayer, ItemStack> opener = (player, book) -> { };

    private MayorBookItem(Properties properties) {
        super(properties);
    }

    public static void register(IEventBus modBus, BiConsumer<ServerPlayer, ItemStack> open) {
        opener = open;
        ITEMS.register(modBus);

    }

    /** Puts a book of the colony into the player's inventory, or at their feet if it is full. */
    public static void handTo(ServerPlayer player, IColony colony) {
        ItemStack book = new ItemStack(BOOK.get());
        BookBinding.bind(book, colony);
        HandOver.give(player, book);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) {
            opener.accept(server, player.getItemInHand(hand));
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }

    /** Shift + right click on a hut of one's colony: the book belongs to that colony from now on. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (context.getPlayer() instanceof ServerPlayer player) {
            // As MineColonies' clipboard, on the colony's ground: its huts and buildings.
            IColony colony = com.minecolonies.api.colony.IColonyManager.getInstance().getColonyByPosFromWorld(context.getLevel(),
                    context.getClickedPos());
            if (colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER) {
                player.displayClientMessage(Component.translatable("hearthvalley.book.bound.not_here"), true);
            } else {
                BookBinding.bind(context.getItemInHand(), colony);
                player.displayClientMessage(Component.translatable("hearthvalley.book.bound", colony.getName()), true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    /** Whose colony the book belongs to, as the clipboard says. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(BookBinding.colony(stack).isPresent()
                ? Component.translatable("hearthvalley.book.tooltip.colony", BookBinding.name(stack)).withStyle(ChatFormatting.GRAY)
                : Component.translatable("hearthvalley.book.tooltip.unbound").withStyle(ChatFormatting.GRAY));
    }
}
