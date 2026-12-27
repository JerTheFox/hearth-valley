package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.HuntErrand;
import me.bytefox.hearthvalley.requests.HuntTargets;
import me.bytefox.hearthvalley.requests.Need;
import me.bytefox.hearthvalley.requests.Progress;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTalk.Reply;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** "Thin out the zombies" and "bring me some bones": whose kills count, what stops a hunt, and what outlives a restart (HV-80). */
class HuntScenariosTest {
    private static final String ZOMBIES = "\"minecraft:zombie\": {\"count\": 3, \"also\": [\"minecraft:husk\"]}";
    private static final String ANYBODY = "\"hostile\": {\"count\": 3}";
    /** Nobody has a taste for these. */
    private static final String SPOILS = "\"minecraft:phantom_membrane\": {\"count\": 4}";

    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ServerPlayer sam;
    private Inventory bag;
    private RequestData data;
    private final List<RequestClosed> closed = new ArrayList<>();
    private final List<RequestFailed> failed = new ArrayList<>();
    private final List<RequestDone> done = new ArrayList<>();

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        stage.citizens.forEach(citizen -> {
            stage.personalities.setArchetype(citizen, "optimist");
            stage.job(citizen, null);
        });
        stage.events.on(RequestClosed.class, closed::add);
        stage.events.on(RequestFailed.class, failed::add);
        stage.events.on(RequestDone.class, done::add);
        data = stage.requestData;
        bag = new Inventory(stage.player);
        when(stage.player.getInventory()).thenReturn(bag);
        when(stage.player.hasInfiniteMaterials()).thenReturn(false);
        sam = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, 2);
        when(sam.getUUID()).thenReturn(id);
        when(sam.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        ServerLevel level = stage.level();
        when(sam.level()).thenReturn(level);
        when(sam.serverLevel()).thenReturn(level);
        when(stage.colony.getPermissions().getRank(sam)).thenReturn(new Rank(IPermissions.FRIEND_RANK_ID, "Friend", false));
        stage.member(id, IPermissions.FRIEND_RANK_ID);
        stage.others.add(sam);
        apart(10);
    }

    @AfterEach
    void close() {
        Dice.use(null);
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    // The hunt

    private HuntErrand hunt() {
        return (HuntErrand) stage.requests.errands.get("hunt");
    }

    /** The lists have only these, both medium and hard. */
    private void only(String kill, String loot) {
        stage.huntTargets = HuntTargets.parse("""
                {"format": 1, "restDays": 14, "helperBlocks": 32, "eager": {"times": 2, "jobs": ["knight"], "characters": ["worrier"]},
                "nether": ["minecraft:blaze", "minecraft:blaze_rod"],
                "kill": {"medium": {%1$s}, "hard": {%1$s}}, "loot": {"medium": {%2$s}, "hard": {%2$s}}}""".formatted(kill, loot));
    }

    private Request ask(ICitizenData author) {
        return stage.requests.requests.ask(author, hunt(), Difficulty.MEDIUM).orElseThrow();
    }

    private Request taken(String kill, String loot) {
        only(kill, loot);
        Request request = ask(anna);
        answer(request, Answer.TAKE);
        assertEquals(RequestState.TAKEN, request.state());
        return request;
    }

    private Reply answer(Request request, Answer answer) {
        return stage.requests.talk.answer(stage.player, request.id(), answer);
    }

    private WindowEntry sees(ServerPlayer player) {
        return WindowEntry.of(stage.requests.talk.entries(anna), player.getUUID());
    }

    private static String said(Component words) {
        return ((TranslatableContents) words.getContents()).getKey().replace("hearthvalley.line.request.", "")
                .replaceAll("(\\.(cheerful|optimist))?\\.\\d+(\\.f)?$", "");
    }

    private int killed(Request request) {
        return hunt().progress(request).kills().orElseThrow().done();
    }

    private Request restart(Request request) {
        data = RequestData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        stage.requests.requests.attach(data);
        return stage.requests.requests.get(request.id());
    }

    private void apart(double blocks) {
        when(stage.player.distanceToSqr(any(Entity.class))).thenReturn(blocks * blocks);
        when(sam.distanceToSqr(any(Entity.class))).thenReturn(blocks * blocks);
    }

    private static LivingEntity monster(EntityType<?> type) {
        LivingEntity monster = mock(LivingEntity.class, withSettings().extraInterfaces(Enemy.class));
        when(monster.getType()).thenAnswer(invocation -> type);
        return monster;
    }

    private static DamageSource source(Entity direct, Entity from) {
        return new DamageSource(Holder.direct(new DamageType("test", 0)), direct, from);
    }

    private void kill(ServerPlayer hunter, EntityType<?> type) {
        hunt().died(monster(type), source(hunter, hunter));
    }

    private void kill(EntityType<?> type, int times) {
        for (int i = 0; i < times; i++) {
            kill(stage.player, type);
        }
    }

    // From the offer to the thanks

    @Test
    void theMonstersAreThinnedOutAndTheAuthorThanks() {
        only(ZOMBIES, "");
        Request request = ask(anna);
        WindowEntry offer = sees(stage.player);
        assertTrue(said(offer.words()).startsWith("offer.hunt"));
        Need need = offer.need().orElseThrow();
        assertEquals(Need.TARGET, need.key());
        assertEquals("entity.minecraft.zombie", ((TranslatableContents) need.what().getContents()).getKey());
        assertEquals(3, need.count());
        assertTrue(need.icon().isEmpty());
        kill(EntityType.ZOMBIE, 5);
        assertEquals("agreed.hunt", said(answer(request, Answer.TAKE).words()));
        assertEquals(0, killed(request), "those before the promise don't count");
        kill(EntityType.ZOMBIE, 2);
        assertEquals(new Progress.Kills(2, 3), hunt().progress(request).kills().orElseThrow());
        assertEquals("remind.hunt", said(sees(stage.player).words()));
        assertEquals(List.of(Answer.STILL, Answer.GIVE_UP), sees(stage.player).answers());
        kill(EntityType.ZOMBIE, 1);
        assertEquals(RequestState.DONE, request.state());
        kill(EntityType.ZOMBIE, 5);
        assertEquals(3, killed(request), "no more than asked");
        assertEquals(1, done.size());
        assertEquals(Mark.READY, sees(stage.player).mark());
        assertEquals("thanks.hunt", said(sees(stage.player).words()));
        answer(request, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(8, stage.friendship.rapport(anna, stage.player.getUUID()));
    }

    @Test
    void theSpoilsAreHandedOverWhereverTheyAreFrom() {
        Request request = taken("", SPOILS);
        assertEquals(Need.THING, hunt().need(request).orElseThrow().key());
        assertEquals(Set.of(Items.PHANTOM_MEMBRANE), hunt().things(request), "the reward isn't made of them");
        assertTrue(hunt().progress(request).kills().isEmpty());
        kill(EntityType.SKELETON, 20);
        assertEquals(RequestState.TAKEN, request.state());
        put(Items.PHANTOM_MEMBRANE, 3);
        assertEquals(new Progress.Goods(Items.PHANTOM_MEMBRANE, 3, 4), hunt().progress(request).goods().orElseThrow());
        answer(request, Answer.HAND_OVER);
        assertEquals(3, bag.countItem(Items.PHANTOM_MEMBRANE), "all or nothing");
        put(Items.PHANTOM_MEMBRANE, 2);
        assertEquals("ready.hunt", said(sees(stage.player).words()));
        assertEquals(List.of(Answer.HAND_OVER, Answer.STILL), sees(stage.player).answers());
        assertEquals("thanks.hunt", said(answer(request, Answer.HAND_OVER).words()));
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(1, bag.countItem(Items.PHANTOM_MEMBRANE));
    }

    private void put(Item item, int count) {
        bag.add(new ItemStack(item, count));
        stage.requests.days.refresh();
    }

    @Test
    void bothComeInTheMorningByThemselves() {
        Set<String> expected = Set.of("kill medium", "kill hard", "loot medium");
        Set<String> kinds = new HashSet<>();
        // The dice are real: long enough for the rarest.
        for (int i = 0; i < 60 || i < 1000 && !kinds.containsAll(expected); i++) {
            stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
            stage.nextDay();
            stage.requests.days.check();
            stage.requests.requests.in(Stage.COLONY).stream().filter(request -> request.kind().equals("hunt"))
                    .forEach(request -> kinds.add((hunt().things(request).isEmpty() ? "kill " : "loot ") + request.difficulty().id()));
        }
        assertTrue(kinds.containsAll(expected), "" + kinds);
        assertTrue(kinds.stream().noneMatch(kind -> kind.endsWith("easy")), "" + kinds);
        assertFalse(hunt().possible(anna, Difficulty.EASY));
    }

    // Whose kills count

    @Test
    void theHandAndTheArrowCountAndNothingElse() {
        Request request = taken(ZOMBIES, "");
        LivingEntity zombie = monster(EntityType.ZOMBIE);
        LivingEntity guard = mock(LivingEntity.class);
        hunt().died(zombie, source(null, null));
        hunt().died(zombie, source(guard, guard));
        hunt().died(zombie, source(mock(Arrow.class), guard));
        hunt().died(zombie, source(mock(Arrow.class), null));
        hunt().died(zombie, source(mock(PrimedTnt.class), stage.player));
        hunt().died(zombie, source(mock(Wolf.class), mock(Wolf.class)));
        assertEquals(0, killed(request), "lava, guards, dispensers, charges and dogs");
        FakePlayer machine = mock(FakePlayer.class, RETURNS_DEEP_STUBS);
        UUID owner = stage.player.getUUID();
        when(machine.getUUID()).thenReturn(owner);
        hunt().died(zombie, source(machine, machine));
        assertEquals(0, killed(request), "a machine under its owner's name");
        hunt().died(zombie, source(mock(Arrow.class), stage.player));
        assertEquals(1, killed(request));
        hunt().died(zombie, source(stage.player, stage.player));
        assertEquals(2, killed(request));
    }

    /** Whoever strikes the player dies of it, as of a blow (decision-84). */
    @Test
    void theThornsOnThePlayersArmorCount() {
        Request request = taken(ZOMBIES, "");
        hunt().died(monster(EntityType.ZOMBIE), thorns(stage.player));
        assertEquals(1, killed(request));
        hunt().died(monster(EntityType.ZOMBIE), thorns(sam));
        assertEquals(2, killed(request), "a helper's too");
        hunt().died(monster(EntityType.ZOMBIE), thorns(mock(LivingEntity.class)));
        assertEquals(2, killed(request), "a guard's don't");
    }

    @SuppressWarnings("unchecked")
    private static DamageSource thorns(Entity wearer) {
        Holder<DamageType> type = mock(Holder.class);
        when(type.is(DamageTypes.THORNS)).thenReturn(true);
        return new DamageSource(type, wearer);
    }

    /** The game keeps who struck them last for five seconds; it is all there is to go by when nobody finishes them off. */
    @Test
    void whoBurnsDownSoonAfterTheBlowCounts() {
        Request request = taken(ZOMBIES, "");
        LivingEntity zombie = monster(EntityType.ZOMBIE);
        DamageSource burning = burning(DamageTypes.ON_FIRE);
        hunt().died(zombie, burning);
        assertEquals(0, killed(request), "the sun alone, or too long after the blow");
        when(zombie.getLastHurtByMob()).thenReturn(stage.player);
        for (ResourceKey<DamageType> other : List.of(DamageTypes.LAVA, DamageTypes.IN_FIRE, DamageTypes.CAMPFIRE, DamageTypes.FALL)) {
            hunt().died(zombie, burning(other));
            assertEquals(0, killed(request), other.location().getPath());
        }
        hunt().died(zombie, burning);
        assertEquals(1, killed(request));
        when(zombie.getLastHurtByMob()).thenReturn(sam);
        hunt().died(zombie, burning);
        assertEquals(2, killed(request), "a helper's fire");
        for (LivingEntity other : List.of(mock(LivingEntity.class), mock(Wolf.class), mock(FakePlayer.class))) {
            when(zombie.getLastHurtByMob()).thenReturn(other);
            when(zombie.getKillCredit()).thenReturn(stage.player);
            hunt().died(zombie, burning);
        }
        assertEquals(2, killed(request), "a guard, a dog or a machine struck them after the player");
    }

    @SuppressWarnings("unchecked")
    private static DamageSource burning(ResourceKey<DamageType> key) {
        Holder<DamageType> type = mock(Holder.class);
        when(type.is(key)).thenReturn(true);
        return new DamageSource(type);
    }

    @Test
    void onlyTheTargetAndItsKinCount() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.SKELETON, 1);
        kill(EntityType.ZOMBIFIED_PIGLIN, 1);
        kill(EntityType.GIANT, 1);
        EntityType<?> modded = mock(EntityType.class);
        kill(stage.player, modded);
        assertEquals(0, killed(request), "a mod's zombie isn't the game's");
        kill(EntityType.HUSK, 1);
        assertEquals(1, killed(request));
    }

    @Test
    void anyMonsterIsAMonsterOfAModToo() {
        Request request = taken(ANYBODY, "");
        assertEquals("hearthvalley.request.hunt.hostile", ((TranslatableContents) hunt().need(request).orElseThrow().what().getContents()).getKey());
        LivingEntity cow = mock(LivingEntity.class);
        when(cow.getType()).thenAnswer(invocation -> EntityType.COW);
        hunt().died(cow, source(stage.player, stage.player));
        assertEquals(0, killed(request));
        EntityType<?> modded = mock(EntityType.class);
        kill(stage.player, modded);
        kill(EntityType.GHAST, 1);
        assertEquals(2, killed(request));
    }

    @Test
    void aHelperCountsWhileTheTakerIsNear() {
        Request request = taken(ZOMBIES, "");
        kill(sam, EntityType.ZOMBIE);
        assertEquals(1, killed(request));
        apart(33);
        kill(sam, EntityType.ZOMBIE);
        assertEquals(1, killed(request), "on their own");
        apart(32);
        kill(sam, EntityType.ZOMBIE);
        assertEquals(2, killed(request));
        ServerLevel nether = mock(ServerLevel.class);
        when(sam.level()).thenReturn(nether);
        kill(sam, EntityType.ZOMBIE);
        assertEquals(2, killed(request), "in another dimension");
    }

    @Test
    void aStrangerIsNoHelperNorIsAnyoneWithoutTheTaker() {
        Request request = taken(ZOMBIES, "");
        stage.member(sam.getUUID(), IPermissions.NEUTRAL_RANK_ID);
        kill(sam, EntityType.ZOMBIE);
        assertEquals(0, killed(request));
        stage.member(sam.getUUID(), IPermissions.FRIEND_RANK_ID);
        stage.offline = true;
        kill(sam, EntityType.ZOMBIE);
        assertEquals(0, killed(request));
    }

    @Test
    void theCountOutlivesARestart() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.ZOMBIE, 2);
        request = restart(request);
        assertEquals(2, killed(request));
        kill(EntityType.ZOMBIE, 1);
        assertEquals(RequestState.DONE, restart(request).state());
    }

    /** The list may change under a request: what was promised stays. */
    @Test
    void aNewListDoesNotChangeWhatWasAsked() {
        Request request = taken(ZOMBIES, "");
        only("\"minecraft:creeper\": {\"count\": 1}", "");
        kill(EntityType.CREEPER, 1);
        assertEquals(0, killed(request));
        kill(EntityType.HUSK, 1);
        assertEquals(1, killed(request));
        assertEquals(3, hunt().need(request).orElseThrow().count());
    }

    // What stops it

    @Test
    void withoutMonstersNobodyAsksAndATakenOneIsOffForGood() {
        Request kills = taken(ZOMBIES, "");
        only("", SPOILS);
        Request loot = ask(bert);
        answer(loot, Answer.TAKE);
        stage.monsters = false;
        assertFalse(hunt().possible(stage.citizens.get(2), Difficulty.MEDIUM));
        stage.requests.days.check();
        for (Request request : List.of(kills, loot)) {
            assertEquals(RequestState.CLOSED, request.state());
            assertEquals("no_monsters", request.ending());
        }
        assertEquals(2, closed.size());
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));
        assertTrue(stage.requests.requests.asks(anna, stage.player.getUUID()));
        stage.monsters = true;
        stage.requests.days.check();
        kill(EntityType.ZOMBIE, 5);
        assertEquals(RequestState.CLOSED, kills.state());
        assertTrue(hunt().possible(anna, Difficulty.MEDIUM), "and it can be asked for anew at once");
        assertEquals(List.of(), failed);
    }

    /** The world turned peaceful a moment ago and nobody has looked at the requests yet. */
    @Test
    void theMomentTheMonstersAreGoneNothingIsTakenKilledOrHandedOver() {
        only(ZOMBIES, "");
        Request free = ask(anna);
        stage.monsters = false;
        assertTrue(answer(free, Answer.TAKE).closes());
        assertEquals("no_monsters", free.ending());
        stage.monsters = true;
        Request kills = taken(ZOMBIES, "");
        kill(stage.player, EntityType.ZOMBIE);
        kill(stage.player, EntityType.ZOMBIE);
        stage.monsters = false;
        kill(stage.player, EntityType.ZOMBIE);
        assertEquals("no_monsters", kills.ending());
        stage.monsters = true;
        Request spoils = taken("", SPOILS);
        put(Items.PHANTOM_MEMBRANE, 4);
        stage.monsters = false;
        assertTrue(answer(spoils, Answer.HAND_OVER).closes());
        assertEquals("no_monsters", spoils.ending());
        assertEquals(4, bag.countItem(Items.PHANTOM_MEMBRANE));
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));
    }

    @Test
    void aDoneHuntWaitsForItsRewardWhateverHappensToTheMonsters() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.ZOMBIE, 3);
        stage.monsters = false;
        stage.requests.days.check();
        answer(request, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
    }

    @Test
    void theTimeUpIsAFailure() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.ZOMBIE, 2);
        for (int i = 0; i < 30 && request.state() == RequestState.TAKEN; i++) {
            stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
            stage.nextDay();
        }
        assertEquals(RequestState.FAILED, request.state());
        kill(EntityType.ZOMBIE, 2);
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(1, failed.size());
        assertEquals(-4, stage.friendship.rapport(anna, stage.player.getUUID()));
        assertFalse(hunt().possible(bert, Difficulty.MEDIUM), "nobody asks for the same for two weeks");
        for (int i = 0; i < 14; i++) {
            stage.nextDay();
        }
        assertTrue(hunt().possible(bert, Difficulty.MEDIUM));
    }

    @Test
    void whatNobodyTookIsntAskedForTwoWeeks() {
        only(ZOMBIES, "");
        Request request = ask(anna);
        stage.nextDay();
        stage.nextDay();
        assertEquals("untaken", request.ending());
        assertFalse(hunt().possible(bert, Difficulty.MEDIUM));
        only(ZOMBIES + ", \"minecraft:creeper\": {\"count\": 1}", "");
        assertTrue(hunt().possible(bert, Difficulty.MEDIUM), "but for something else");
    }

    @Test
    void theAuthorsDeathClosesIt() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.ZOMBIE, 2);
        stage.afterlife.died(anna, stage.now());
        assertEquals("author_gone", request.ending());
        kill(EntityType.ZOMBIE, 2);
        assertEquals(RequestState.CLOSED, request.state());
        assertNull(sees(stage.player));
        assertEquals(List.of(), done);
    }

    // What is asked

    @Test
    void theNethersAreAskedOnlyOfWhoHasBeenThere() {
        for (String[] lists : new String[][] {{"\"minecraft:blaze\": {\"count\": 6}", ""}, {"", "\"minecraft:blaze_rod\": {\"count\": 3}"}}) {
            only(lists[0], lists[1]);
            stage.beenToNether.clear();
            stage.member(sam.getUUID(), IPermissions.FRIEND_RANK_ID);
            assertFalse(hunt().possible(anna, Difficulty.HARD));
            stage.beenToNether.add(new UUID(0, 5));
            assertFalse(hunt().possible(anna, Difficulty.HARD));
            stage.beenToNether.add(sam.getUUID());
            assertTrue(hunt().possible(anna, Difficulty.HARD));
            stage.member(sam.getUUID(), IPermissions.NEUTRAL_RANK_ID);
            assertFalse(hunt().possible(anna, Difficulty.HARD));
        }
    }

    @Test
    void nobodyAsksForSpoilsTheyDislikeNorForWhatNoModHas() {
        for (Taste taste : List.of(Taste.DISLIKE, Taste.HATE)) {
            String item = stage.gifts.set(anna).items().get(taste).getFirst();
            only("", "\"" + item + "\": {\"count\": 1}");
            assertFalse(hunt().possible(anna, Difficulty.MEDIUM), item);
        }
        only("\"nosuchmod:ogre\": {\"count\": 1}", "\"nosuchmod:claw\": {\"count\": 1}");
        assertFalse(hunt().possible(anna, Difficulty.MEDIUM));
    }

    @Test
    void theGuardsAndTheWorriedAskMoreOften() {
        only(ZOMBIES, "");
        assertEquals(1, hunt().eagerness(anna));
        stage.job(anna, "knight");
        assertEquals(2, hunt().eagerness(anna));
        stage.personalities.setArchetype(anna, "worrier");
        assertEquals(2, hunt().eagerness(anna), "once is enough");
        stage.personalities.setArchetype(bert, "worrier");
        assertEquals(2, hunt().eagerness(bert));
    }

    /** The commands' way: the very target, counted by hand. */
    @Test
    void aChosenTargetCanBeAskedForAndCounted() {
        only(ZOMBIES, SPOILS);
        assertEquals(List.of("minecraft:zombie", "minecraft:phantom_membrane"), hunt().targets());
        assertEquals(Optional.empty(), hunt().asking("minecraft:cow"));
        HuntErrand.Chosen chosen = hunt().asking("phantom_membrane").orElseThrow();
        Request request = stage.requests.requests.ask(anna, chosen.errand(), chosen.difficulty()).orElseThrow();
        assertEquals(Set.of(Items.PHANTOM_MEMBRANE), hunt().things(request));
        assertEquals("hunt", request.kind());
        chosen = hunt().asking("minecraft:zombie").orElseThrow();
        request = stage.requests.requests.ask(bert, chosen.errand(), chosen.difficulty()).orElseThrow();
        hunt().count(request, 2);
        assertEquals(0, killed(request), "nobody has taken it");
        answer(request, Answer.TAKE);
        hunt().count(request, 2);
        assertEquals(2, killed(request));
        hunt().count(request, 50);
        assertEquals(3, killed(request));
        assertEquals(RequestState.DONE, request.state());
    }

    @Test
    void killsAreNothingToAnyOtherRequest() {
        Request request = stage.requests.requests.ask(anna, stage.requests.errands.get("practice"), Difficulty.EASY).orElseThrow();
        answer(request, Answer.TAKE);
        CompoundTag before = request.data().copy();
        hunt().count(request, 1);
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(before, request.data());
    }

    @Test
    void theBookSaysHowManyThereWere() {
        Request request = taken(ZOMBIES, "");
        kill(EntityType.ZOMBIE, 2);
        MayorBook.Asked asked = stage.book.contents(stage.player, stage.colony).requests().all().getFirst();
        assertEquals(MayorBook.Standing.MINE, asked.standing());
        assertEquals("hunt", asked.kind());
        assertEquals(3, asked.count());
        assertEquals(2, asked.have());
        assertTrue(asked.icon().isEmpty());
        stage.requests.requests.close(request, "test");
        request = taken("", SPOILS);
        put(Items.PHANTOM_MEMBRANE, 3);
        asked = stage.book.contents(stage.player, stage.colony).requests().all().getLast();
        assertEquals(3, asked.have());
        assertEquals(Items.PHANTOM_MEMBRANE, asked.icon().getItem());
    }
}
