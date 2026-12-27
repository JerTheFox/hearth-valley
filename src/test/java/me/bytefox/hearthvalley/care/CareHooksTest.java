package me.bytefox.hearthvalley.care;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.google.common.collect.ImmutableSet;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.ai.combat.threat.ThreatTable;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * A guard who is the player's friend and whoever hurt the player, on MineColonies' own threat table: the guard is sent
 * only at what MineColonies lets them fight, once a fight, and is thanked only if they took it on.
 */
class CareHooksTest {
    private final CareTable table = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));
    private final IEventBus bus = BusBuilder.builder().build();
    private final ModEvents events = new ModEvents();
    private final List<String> defended = new ArrayList<>();
    private final List<Care.Near> near = new ArrayList<>();
    private final UUID alex = UUID.randomUUID();
    private MockedStatic<IColonyManager> manager;
    private ServerLevel level;
    private MinecraftServer server;
    private ServerPlayer player;
    private IColony colony;
    private Care care;
    private long time = 1000;

    @BeforeEach
    void setUp() {
        level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
        when(level.getGameTime()).thenAnswer(call -> time);
        colony = mock(IColony.class, RETURNS_DEEP_STUBS);
        when(colony.getID()).thenReturn(1);
        when(colony.getDimension()).thenReturn(Level.OVERWORLD);
        when(colony.getWorld()).thenReturn(level);
        when(colony.getCitizenManager().getCivilian(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(call -> near.stream().map(Care.Near::citizen)
                .filter(citizen -> citizen.getId() == call.<Integer>getArgument(0)).findFirst().orElse(null));
        IColonyManager colonies = mock(IColonyManager.class, RETURNS_DEEP_STUBS);
        when(colonies.getColonyByPosFromWorld(any(), any())).thenReturn(colony);
        when(colonies.getAllColonies()).thenReturn(List.of(colony));
        // As CompatibilityManager reads them: the MONSTER category and the tag minecolonies:hostile.
        when(colonies.getCompatibilityManager().getAllMonsters()).thenReturn(ImmutableSet.of(ResourceLocation.withDefaultNamespace("zombie")));
        manager = mockStatic(IColonyManager.class);
        manager.when(IColonyManager::getInstance).thenReturn(colonies);

        player = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        when(player.getUUID()).thenReturn(alex);
        when(player.level()).thenReturn(level);
        when(player.serverLevel()).thenReturn(level);
        when(player.blockPosition()).thenReturn(BlockPos.ZERO);
        when(player.getHealth()).thenReturn(20f);
        when(player.getMaxHealth()).thenReturn(20f);
        server = mock(MinecraftServer.class, RETURNS_DEEP_STUBS);
        when(server.getTickCount()).thenAnswer(call -> (int) time);
        when(server.getPlayerList().getPlayers()).thenReturn(List.of(player));
        when(server.getPlayerList().getPlayer(alex)).thenReturn(player);

        FriendshipService friendship = mock(FriendshipService.class);
        when(friendship.rapport(any(), any(UUID.class))).thenReturn(50);
        events.on(ColonistCared.class, cared -> {
            if (cared.kind().equals(ColonistCared.DEFEND)) {
                defended.add(cared.citizen().getName());
            }
        });
        when(player.getFoodData().getFoodLevel()).thenReturn(20);
        care = new Care(() -> table, friendship, null, null, events, () -> true, () -> time,
                (home, hurt) -> List.copyOf(near), (hurt, helper, help) -> false);
        CareHooks.register(bus, care);
    }

    @AfterEach
    void tearDown() {
        manager.close();
    }

    private EntityCitizen guard(int id, String name) {
        ICitizenData citizen = mock(ICitizenData.class, RETURNS_DEEP_STUBS);
        when(citizen.getId()).thenReturn(id);
        when(citizen.getName()).thenReturn(name);
        when(citizen.getColony()).thenReturn(colony);
        when(citizen.getJob().isGuard()).thenReturn(true);
        when(citizen.isAsleep()).thenReturn(false);
        // The mayor's list of what the tower's guards leave alone is empty.
        when(citizen.getWorkBuilding().getModuleMatching(any(), any())).thenReturn(
                mock(com.minecolonies.core.colony.buildings.modules.EntityListModule.class));
        EntityCitizen body = mock(EntityCitizen.class, RETURNS_DEEP_STUBS);
        when(body.getCitizenData()).thenReturn(citizen);
        when(body.getCitizenColonyHandler().getColonyOrRegister()).thenReturn(colony);
        when(body.blockPosition()).thenReturn(BlockPos.ZERO);
        when(body.level()).thenReturn(level);
        ThreatTable<?> threats = new ThreatTable<>(body);
        doReturn(threats).when(body).getThreatTable();
        when(body.getTarget()).thenReturn(null);
        doReturn(Optional.of(body)).when(citizen).getEntity();
        near.add(new Care.Near(citizen, 5));
        return body;
    }

    private <T extends Mob> T mob(Class<T> kind, EntityType<?> type) {
        T mob = mock(kind, RETURNS_DEEP_STUBS);
        doReturn(type).when(mob).getType();
        UUID id = UUID.randomUUID();
        when(mob.getUUID()).thenReturn(id);
        when(mob.blockPosition()).thenReturn(BlockPos.ZERO);
        when(mob.level()).thenReturn(level);
        when(mob.getHealth()).thenReturn(20f);
        when(mob.getMaxHealth()).thenReturn(20f);
        when(mob.isAlive()).thenReturn(true);
        when(mob.canBeSeenAsEnemy()).thenReturn(true);
        return mob;
    }

    private void hits(LivingEntity attacker) {
        DamageContainer blow = mock(DamageContainer.class, RETURNS_DEEP_STUBS);
        when(blow.getSource().getEntity()).thenReturn(attacker);
        bus.post(new LivingDamageEvent.Post(player, blow));
    }

    /** The server goes on for this many ticks. */
    private void goOn(int ticks) {
        for (int i = 0; i < ticks; i++) {
            time++;
            bus.post(new ServerTickEvent.Post(() -> true, server));
        }
    }

    @Test
    void aGuardIsNotSentAtWhatTheyMayNotFight() {
        EntityCitizen rob = guard(1, "Rob");
        Wolf wolf = mob(Wolf.class, EntityType.WOLF);
        Goat goat = mob(Goat.class, EntityType.GOAT);
        Zombie zombie = mob(Zombie.class, EntityType.ZOMBIE);
        rob.getThreatTable().addThreat(zombie, 10);
        hits(wolf);
        hits(goat);
        goOn(40);
        assertEquals(-1, rob.getThreatTable().getThreatFor(wolf), "a wolf would hold the place of a real enemy");
        assertEquals(-1, rob.getThreatTable().getThreatFor(goat));
        assertEquals(zombie, rob.getThreatTable().getTargetMob(), "the guard goes on with the zombie");
        assertTrue(defended.isEmpty(), "nobody stepped in: " + defended);
    }

    @Test
    void aGuardGoesForAMonsterAndBlowsDontAddUp() {
        EntityCitizen rob = guard(1, "Rob");
        Zombie zombie = mob(Zombie.class, EntityType.ZOMBIE);
        hits(zombie);
        int threat = rob.getThreatTable().getThreatFor(zombie);
        assertTrue(threat >= 100, "well above a passing mob: " + threat);
        for (int blow = 0; blow < 10; blow++) {
            hits(zombie);
        }
        assertEquals(threat, rob.getThreatTable().getThreatFor(zombie), "ten more blows");
    }

    @Test
    void onlyTheGuardWhoTookItOnIsThanked() {
        EntityCitizen rob = guard(1, "Rob");
        guard(2, "Kim");
        Zombie zombie = mob(Zombie.class, EntityType.ZOMBIE);
        hits(zombie);
        assertTrue(defended.isEmpty(), "nobody has stepped in yet");
        when(rob.getTarget()).thenReturn(zombie);
        goOn(40);
        hits(zombie);
        goOn(40);
        assertEquals(List.of("Rob"), defended, "once a fight, Kim stayed out of it");
    }

    @Test
    void thePlayerReadsOnceAFightWhoSteppedIn() {
        EntityCitizen rob = guard(1, "Rob");
        Zombie one = mob(Zombie.class, EntityType.ZOMBIE);
        Zombie other = mob(Zombie.class, EntityType.ZOMBIE);
        hits(one);
        when(rob.getTarget()).thenReturn(one);
        goOn(20);
        hits(other);
        when(rob.getTarget()).thenReturn(other);
        goOn(20);
        assertEquals(2, defended.size());
        told(1);
        goOn(400);
        hits(one);
        when(rob.getTarget()).thenReturn(one);
        goOn(20);
        told(2);
    }

    private void told(int times) {
        var line = org.mockito.ArgumentCaptor.forClass(net.minecraft.network.chat.Component.class);
        org.mockito.Mockito.verify(player, org.mockito.Mockito.times(times)).displayClientMessage(line.capture(), org.mockito.ArgumentMatchers.eq(true));
        var words = (net.minecraft.network.chat.contents.TranslatableContents) line.getValue().getContents();
        assertEquals("hearthvalley.care.defend", words.getKey());
        assertEquals("Rob", words.getArgs()[0]);
    }

    @Test
    void anEnemyTheGuardDidNotTakeIsTakenBack() {
        EntityCitizen rob = guard(1, "Rob");
        Zombie far = mob(Zombie.class, EntityType.ZOMBIE);
        Zombie close = mob(Zombie.class, EntityType.ZOMBIE);
        hits(far);
        goOn(60);
        rob.getThreatTable().addThreat(close, 0);
        hits(far);
        assertEquals(close, rob.getThreatTable().getTargetMob(), "too far for their post, it doesn't stand before the others");
        assertTrue(defended.isEmpty());
    }

    /** The player loses this much health to a source of this kind, somebody behind it or nobody. */
    private void loses(float health, LivingEntity attacker, Object kind) {
        DamageContainer blow = mock(DamageContainer.class, RETURNS_DEEP_STUBS);
        when(blow.getSource().getEntity()).thenReturn(attacker);
        when(blow.getNewDamage()).thenReturn(health);
        if (kind instanceof net.minecraft.tags.TagKey<?>) {
            when(blow.getSource().is(net.neoforged.neoforge.common.Tags.DamageTypes.IS_POISON)).thenReturn(true);
        } else if (kind == net.minecraft.world.damagesource.DamageTypes.WITHER) {
            when(blow.getSource().is(net.minecraft.world.damagesource.DamageTypes.WITHER)).thenReturn(true);
        } else if (kind == net.minecraft.world.damagesource.DamageTypes.STARVE) {
            when(blow.getSource().is(net.minecraft.world.damagesource.DamageTypes.STARVE)).thenReturn(true);
        }
        bus.post(new LivingDamageEvent.Post(player, blow));
    }

    @Test
    void onlyMonstersMakeAFight() {
        loses(8, null, null);
        loses(8, mob(Wolf.class, EntityType.WOLF), null);
        loses(8, mock(ServerPlayer.class, RETURNS_DEEP_STUBS), null);
        assertTrue(care.status(player).contains("fight none, 0.0 health lost"), care.status(player));
        Zombie zombie = mob(Zombie.class, EntityType.ZOMBIE);
        loses(5, zombie, null);
        assertTrue(care.status(player).contains("fight none, 5.0"), care.status(player));
        loses(1, zombie, null);
        assertTrue(care.status(player).contains("fight remembered, 6.0"), care.status(player));
    }

    @Test
    void poisonWitherAndHungerAreNoBlows() {
        loses(8, null, net.neoforged.neoforge.common.Tags.DamageTypes.IS_POISON);
        loses(8, null, net.minecraft.world.damagesource.DamageTypes.WITHER);
        loses(8, null, net.minecraft.world.damagesource.DamageTypes.STARVE);
        assertTrue(care.status(player).contains("last blow none"), care.status(player));
        loses(1, null, null);
        assertTrue(care.status(player).contains("last blow 0 s ago"), care.status(player));
    }

    @Test
    void leavingOrDyingClosesIt() {
        Zombie zombie = mob(Zombie.class, EntityType.ZOMBIE);
        loses(8, zombie, null);
        bus.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
        assertTrue(care.status(player).contains("fight none"), care.status(player));
        loses(8, zombie, null);
        bus.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(player, true));
        assertTrue(care.status(player).contains("fight remembered"), "back from the End alive");
        bus.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(player, false));
        assertTrue(care.status(player).contains("fight none"), care.status(player));
    }
}
