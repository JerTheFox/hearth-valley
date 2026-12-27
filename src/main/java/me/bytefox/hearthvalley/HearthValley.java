package me.bytefox.hearthvalley;

import java.util.Map;

import com.mojang.logging.LogUtils;
import me.bytefox.hearthvalley.book.BookBinding;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.box.GiftBoxes;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import me.bytefox.hearthvalley.client.ClientSettings;
import me.bytefox.hearthvalley.client.ClientSetup;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.network.MayorBookContents;
import me.bytefox.hearthvalley.parts.Game;
import me.bytefox.hearthvalley.parts.GameHooks;
import me.bytefox.hearthvalley.parts.Packets;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.requests.window.RequestWindow;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Hearth Valley: social life for MineColonies colonists. The systems are made and joined in {@link Parts}, the game calls
 * them through {@link GameHooks} and {@link Packets}; here is what the mod registers of its own, in order.
 */
@Mod(HearthValley.MODID)
public final class HearthValley {
    public static final String MODID = "hearthvalley";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static Running running;

    /** The mod at work. */
    public record Running(Game game, Parts parts, TalkMenuHooks menu) {
    }

    public HearthValley(IEventBus modBus, ModContainer container) {
        Game game = new Game();
        Parts parts = new Parts(game, ModEvents.BUS);
        GameHooks hooks = new GameHooks(NeoForge.EVENT_BUS, game, parts);
        hooks.register();
        TalkMenuHooks menu = TalkMenuHooks.create(parts.talks.talk, parts.voices.voice, parts.voices.pacer);
        parts.feasts.celebrations.busy(menu::talking);
        giftMenu(modBus, parts, menu);
        hooks.talks(menu);
        running = new Running(game, parts, menu);
        items(modBus, parts);
        container.registerConfig(ModConfig.Type.SERVER, ServerSettings.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientSettings.SPEC);
        if (FMLEnvironment.dist.isClient()) {
            ClientSetup.init(container);
        }
        RequestWindow.register(modBus, parts.requests.talk::entries);
        hooks.welcome();
        hooks.mineColonies(modBus);
        modBus.addListener(new Packets(parts, menu)::register);
        LOGGER.info("Hearth Valley {} loaded", container.getModInfo().getVersion());
    }

    /** For {@code debug}, which hooks itself up: the public jar goes without that package, so nothing here may name it. */
    public static Running running() {
        return running;
    }

    private static void giftMenu(IEventBus modBus, Parts parts, TalkMenuHooks menu) {
        GiftService gifts = parts.people.gifts;
        GiftMenu.register(modBus, (player, citizen, gift) -> !gifts.gave(citizen, player.getUUID(), Map.of(gift, gift.getCount())).isEmpty(),
                (player, citizen) -> gifts.nextGiftIn(citizen, player.getUUID()) == 0,
                menu::giftClosed, (player, citizen, item) -> gifts.hint(citizen, player.getUUID(), item),
                menu::openFor, (player, citizen) -> new GiftMenu.Header(
                        citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getTranslationKey(),
                        FriendshipService.halfHearts(parts.people.friendship.rapport(citizen, player.getUUID())),
                        gifts.countedThisWeek(citizen, player.getUUID()), GiftService.COUNTED_A_WEEK,
                        gifts.birthdayGiftWaits(citizen, player.getUUID()),
                        parts.feasts.holidays.treatsLeft(citizen.getColony(), player.getUUID())));
    }

    private static void items(IEventBus modBus, Parts parts) {
        // The book of the colony it belongs to; a book with none binds first, or says how.
        MayorBookItem.register(modBus, (player, stack) -> BookBinding.open(player, stack).ifPresent(colony -> {
            parts.books.open.opened(player, colony);
            PacketDistributor.sendToPlayer(player, new MayorBookContents(parts.books.book.contents(player, colony)));
        }));
        HandOver.register(NeoForge.EVENT_BUS);
        GiftBoxes.register(parts.voices.pacer);
        PresentBoxBlock.register(modBus, NeoForge.EVENT_BUS);
        parts.feasts.activities.register(modBus, NeoForge.EVENT_BUS);
        ModTab.register(modBus);
    }
}
