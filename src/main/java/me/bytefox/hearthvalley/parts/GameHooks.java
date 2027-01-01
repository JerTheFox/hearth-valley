package me.bytefox.hearthvalley.parts;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenJobChangedModEvent;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.ServerSettings;
import me.bytefox.hearthvalley.advancements.Achievements;
import me.bytefox.hearthvalley.afterlife.AfterlifeHooks;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.calendar.CandleVisits;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.ExchangeDay;
import me.bytefox.hearthvalley.care.CareHooks;
import me.bytefox.hearthvalley.chronicle.Raids;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipHooks;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** When the game starts, ticks and stops, and what MineColonies says: who of {@link Parts} hears of it, and in what order. */
public final class GameHooks {
    private final IEventBus bus;
    private final Game game;
    private final Parts parts;

    public GameHooks(IEventBus bus, Game game, Parts parts) {
        this.bus = bus;
        this.game = game;
        this.parts = parts;
    }

    /** The server's life, the parts' ticks and their saved data. */
    public void register() {
        bus.addListener((ServerStartingEvent event) -> game.started(event.getServer()));
        Guarded last = new Guarded("The colonies' last news");
        bus.addListener((ServerStoppingEvent event) -> last.run(parts.talks.watch::look));
        Guarded written = new Guarded("The chronicles' last look");
        bus.addListener((ServerStoppingEvent event) -> written.run(parts.chronicles.chronicle::look));
        bus.addListener((ServerStoppedEvent event) -> {
            game.stopped();
            parts.clear();
            OldKeys.end();
        });
        // Before the listeners below open the mod's files.
        bus.addListener(EventPriority.HIGHEST, (ServerStartedEvent event) -> OldKeys.begin());
        everyTick("Delayed lines", server -> parts.voices.pacer.tick());
        everyTick("Words in passing", parts.talks.barks::tick);
        everyTick("Handing over the book", parts.care.handover::tick);
        everyTick("The colonies' mood", parts.talks.watch::tick);
        everyTick("The chronicles", server -> {
            if (server.getTickCount() % VillageChronicle.CHECK_TICKS == 0) {
                parts.chronicles.chronicle.look();
            }
        });
        everyTick("Colony life in the work", parts.talks.life::tick);
        everyTick("Growing up", parts.talks.growing::tick);
        everyTick("Requests", parts.requests.days::tick);
        Guarded kills = new Guarded("Kills for a hunt");
        // Last, so that one another mod cancels doesn't count.
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (!event.getEntity().level().isClientSide()) {
                kills.run(() -> parts.requests.hunt.died(event.getEntity(), event.getSource()));
            }
        });
        Guarded struck = new Guarded("Who fell in a raid");
        // Before the mod tells of the death, and one that another mod cancels too: see AfterlifeHooks.
        bus.addListener(EventPriority.HIGH, true, LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof AbstractEntityCitizen citizen && !citizen.level().isClientSide()
                    && AfterlifeHooks.colonist(citizen.getCitizenData())) {
                struck.run(() -> parts.chronicles.chronicle.struck(citizen.getCitizenData(), Raids.of(citizen.getCitizenData(), event.getSource())));
            }
        });
        everyTick("The holidays' evenings", server -> {
            if (server.getTickCount() % Evenings.CHECK == 0) {
                parts.feasts.evenings.check(loaded());
            }
        });
        everyTick("Those who come to the candles", server -> {
            if (server.getTickCount() % CandleVisits.CHECK == 0) {
                parts.feasts.activities.visits().check(loaded(), server.getTickCount());
            }
        });
        everyTick("The presents in their boxes", server -> {
            if (server.getTickCount() % ExchangeDay.CHECK == 0) {
                parts.feasts.activities.exchange().check(loaded());
            }
        });
        everyTick("The calendar", server -> {
            if (ServerSettings.CALENDAR.get()) {
                parts.feasts.calendar.tick(server);
                if (server.getTickCount() % ColonyCalendar.CHECK == 0) {
                    parts.feasts.morning.check(server.getPlayerList().getPlayers());
                }
            }
        });
        everyTick("Advancements", server -> {
            if (server.getTickCount() % Achievements.CHECK == 0) {
                parts.advancements.achievements.check(loaded());
            }
        });
        bus.addListener((ServerStartedEvent event) -> parts.attach(new Parts.Files() {
            @Override
            public <T extends SavedData> T open(SavedData.Factory<T> factory, String name) {
                return DataVersions.open(event.getServer(), factory, name);
            }
        }));
        Guarded first = new Guarded("What the colonies' news begin from");
        bus.addListener((ServerStartedEvent event) -> first.run(parts.talks.watch::begin));
        AfterlifeHooks.register(bus, parts.people.afterlife);
        FriendshipHooks.register(bus, parts.people.friendship, game.days, parts.people.presence, parts.newDay());
        CareHooks.register(bus, parts.care.care);
    }

    /** The talk menu, and what waits for a talk to end. */
    public void talks(TalkMenuHooks menu) {
        everyTick("Talks", menu::tick);
        everyTick("Friends' cheer", server -> parts.care.cheer.tick(server.getTickCount(), server.getPlayerList().getPlayers(),
                player -> menu.talking(player) || parts.feasts.celebrations.underway()));
        bus.addListener((ServerStoppedEvent event) -> menu.clear());
    }

    /** On login, the letters waiting unread in the book, what the book is for who left before they were told, and advancements for what the player did before. */
    public void welcome() {
        Guarded welcome = new Guarded("Letters on login");
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                welcome.run(() -> parts.books.letters.welcome(player));
            }
        });
        Guarded book = new Guarded("What the mayor's book is, on login");
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                book.run(() -> parts.care.handover.welcome(player));
            }
        });
        Guarded past = new Guarded("Advancements on login");
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                past.run(() -> parts.advancements.achievements.welcome(player));
            }
        });
    }

    /** What MineColonies tells of its colonies. */
    public void mineColonies(IEventBus modBus) {
        // A deleted colony's id may go to a new colony: its letters and calendar don't carry over.
        modBus.addListener((FMLCommonSetupEvent event) -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(ColonyDeletedModEvent.class,
                deleted -> ModEvents.BUS.post(new ColonyDeleted(ColonyKey.of(deleted.getColony())))));
        Guarded founded = new Guarded("What a new colony's news begin from");
        modBus.addListener((FMLCommonSetupEvent event) -> founded.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                ColonyCreatedModEvent.class, created -> founded.run(() -> parts.talks.watch.remember(created.getColony())))));
        Guarded begun = new Guarded("A new colony's chronicle");
        modBus.addListener((FMLCommonSetupEvent event) -> begun.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                ColonyCreatedModEvent.class, created -> begun.run(() -> parts.chronicles.chronicle.founded(created.getColony())))));
        // First of all who hear of them: what waits for a dead one is out of a newcomer's place before anybody asks of it.
        Guarded back = new Guarded("Who is and who isn't back from the dead");
        modBus.addListener((FMLCommonSetupEvent event) -> back.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                CitizenAddedModEvent.class, added -> back.run(() -> {
                    if (added.getCitizen() instanceof ICitizenData citizen) {
                        parts.people.afterlife.arrived(citizen, added.getSource());
                    }
                }))));
        Guarded settled = new Guarded("Newcomers in the chronicle");
        modBus.addListener((FMLCommonSetupEvent event) -> settled.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                CitizenAddedModEvent.class, added -> settled.run(() -> {
                    if (added.getCitizen() instanceof ICitizenData citizen) {
                        parts.chronicles.chronicle.arrived(citizen, added.getSource());
                    }
                }))));
        // The builder of a new or upgraded building can be thanked for it.
        Guarded built = new Guarded("Praise for a finished building");
        modBus.addListener((FMLCommonSetupEvent event) -> built.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                BuildingConstructionModEvent.class,
                done -> built.run(() -> parts.people.occasions.finished(done.getColony(), done.getWorkOrder())))));
        Guarded arrived = new Guarded("Newcomers");
        modBus.addListener((FMLCommonSetupEvent event) -> arrived.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                CitizenAddedModEvent.class, added -> arrived.run(() -> {
                    if (added.getCitizen() instanceof ICitizenData citizen) {
                        parts.talks.watch.arrived(citizen, added.getSource());
                    }
                }))));
        // The dying lose their job before the game says they died; a candle in their memory names it.
        Guarded unemployed = new Guarded("The jobs of the dead");
        modBus.addListener((FMLCommonSetupEvent event) -> unemployed.run(() -> IMinecoloniesAPI.getInstance().getEventBus().subscribe(
                CitizenJobChangedModEvent.class, change -> unemployed.run(() -> {
                    if (change.getCitizen() instanceof ICitizenData citizen && citizen.getJob() == null
                            && change.getPreviousJob() != null && citizen.getColony().getWorld() != null) {
                        parts.people.afterlife.lostJob(citizen, change.getPreviousJob().getTranslationKey(),
                                citizen.getColony().getWorld().getGameTime());
                    }
                }))));
    }

    /** Runs a part of the mod every server tick; one that fails is {@link Guarded} and the others go on. */
    private void everyTick(String part, Consumer<MinecraftServer> tick) {
        Guarded guarded = new Guarded(part);
        bus.addListener((ServerTickEvent.Post event) -> guarded.run(() -> tick.accept(event.getServer())));
    }

    private static Collection<IColony> loaded() {
        return Colonies.all().stream().filter(colony -> colony.getWorld() != null).toList();
    }
}
