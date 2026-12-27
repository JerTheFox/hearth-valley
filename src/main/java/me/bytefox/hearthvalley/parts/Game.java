package me.bytefox.hearthvalley.parts;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.ServerSettings;
import me.bytefox.hearthvalley.advancements.Awards;
import me.bytefox.hearthvalley.advancements.GameAwards;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.calendar.Celebrations;
import me.bytefox.hearthvalley.calendar.HolidayWorld;
import me.bytefox.hearthvalley.calendar.WorldSights;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareHands;
import me.bytefox.hearthvalley.colony.GameDays;
import me.bytefox.hearthvalley.letters.LootPresents;
import me.bytefox.hearthvalley.letters.PresentLists;
import me.bytefox.hearthvalley.requests.Payment;
import me.bytefox.hearthvalley.requests.RecipeKin;
import me.bytefox.hearthvalley.requests.RequestWorld;
import me.bytefox.hearthvalley.requests.RewardWorld;
import me.bytefox.hearthvalley.requests.window.RequestWindow;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.PacketSpeechOutput;
import me.bytefox.hearthvalley.voice.Pacer;
import me.bytefox.hearthvalley.voice.SpeechOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.fml.loading.FMLPaths;

/** The real game, while a server runs; between servers there is nobody in it and its clocks stand at 0. */
public final class Game implements Outside {
    private final ContentTables tables = new ContentTables(FMLPaths.CONFIGDIR.get());
    final GameDays days = new GameDays();
    private volatile MinecraftServer server;

    void started(MinecraftServer server) {
        this.server = server;
        tables.reload();
    }

    void stopped() {
        server = null;
    }

    @Override
    public ContentTables tables() {
        return tables;
    }

    @Override
    public long today() {
        return days.today();
    }

    @Override
    public int tick() {
        return server == null ? 0 : server.getTickCount();
    }

    @Override
    public long gameTime() {
        return server == null ? 0 : server.overworld().getGameTime();
    }

    @Override
    public List<ServerPlayer> players() {
        return server == null ? List.of() : List.copyOf(server.getPlayerList().getPlayers());
    }

    @Override
    public HolderLookup.Provider registries() {
        return server == null ? RegistryAccess.EMPTY : server.registryAccess();
    }

    @Override
    public SpeechOutput speech() {
        return new PacketSpeechOutput();
    }

    @Override
    public Celebrations.Sights sights(Pacer pacer) {
        return new WorldSights(pacer);
    }

    @Override
    public HolidayWorld holidays() {
        return HolidayWorld.real(id -> {
            var player = server == null ? null : server.getPlayerList().getPlayer(id);
            return player == null ? null : player.getInventory();
        });
    }

    @Override
    public PresentLists presents() {
        return new LootPresents(() -> server);
    }

    @Override
    public List<Care.Near> nearby(IColony colony, ServerPlayer player) {
        return CareHands.nearby(colony, player);
    }

    @Override
    public Care.Hands hands() {
        return new CareHands();
    }

    @Override
    public void handBook(ServerPlayer player, IColony colony) {
        MayorBookItem.handTo(player, colony);
    }

    @Override
    public RequestWorld requestWorld() {
        return new RequestWindow();
    }

    @Override
    public RewardWorld rewardWorld() {
        return new RewardWorld() {
            @Override
            public Payment.Settings payment() {
                return new Payment.Settings(ServerSettings.CURRENCY.get(), ServerSettings.EMERALD_IN_SPURS.get());
            }

            @Override
            public Optional<Item> item(ResourceLocation id) {
                return BuiltInRegistries.ITEM.getOptional(id);
            }

            @Override
            public Set<Item> kin(Set<Item> things) {
                return server == null ? Set.of() : RecipeKin.of(server.getRecipeManager().getRecipes(), server.registryAccess(), things);
            }
        };
    }

    @Override
    public Awards awards() {
        return new GameAwards();
    }

    @Override
    public boolean holidaysOn() {
        return ServerSettings.HOLIDAYS.get();
    }

    @Override
    public boolean lettersOn() {
        return ServerSettings.LETTERS.get();
    }

    @Override
    public boolean careOn() {
        return ServerSettings.CARE.get();
    }

    @Override
    public Barks.Frequency barks() {
        return ServerSettings.BARKS.get();
    }

    @Override
    public ColonyLife.Settings life() {
        return ColonyLife.Settings.fromServer();
    }
}
