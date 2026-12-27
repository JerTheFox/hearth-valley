package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.colonyEvents.descriptions.IBuildingEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.colony.permissions.IPermissions;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.network.MayorBookContents;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A month of a colony with everything in it, of sixteen and of a hundred colonists in workshops and houses: a usual
 * owner, an officer who drops in every other day, a guest, births and deaths, buildings, raids, an outbreak, a stretch of low happiness, the
 * research opening as the colony grows; colonists dying for real (a widow mourns, the owner comforts her, a stranger
 * takes the dead husband's id), children growing up, and the owner coming home hurt every day to friends who look
 * after them. Each day the invariants hold (cohesion in range, a mood that makes sense, the book survives the trip to
 * the client, the feed stays bounded, grief ends in time, care keeps its waits, no warnings) and a line goes into
 * {@code build/reports/colony.txt} and {@code colony-100.txt}. Run with {@code ./gradlew test -PwithSlow --tests '*ColonyMonth*'}.
 */
@Tag("slow")
class ColonyMonthSimulation {
    private static final int DAYS = 30;
    /** Looks of the colony watch in a day: one every 1200 ticks here, to keep the run short. */
    private static final int LOOKS = 20;

    private Stage stage;
    private ColonyWatch watch;
    private int size;
    private final List<IColonyEventDescription> log = new ArrayList<>();
    private final UUID officer = new UUID(0, 2);
    private final UUID guest = new UUID(0, 3);
    private final Random random = new Random(11);
    private final StringBuilder out = new StringBuilder();
    /** The biggest the book got on its way to the client. */
    private int bookBytes;
    private static final CareTable CARE = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));
    private Care care;
    /** Who stands near the owner when they come home hurt. */
    private List<Care.Near> near = List.of();
    /** Every care given, in order. */
    private final List<Cared> helped = new ArrayList<>();

    private record Cared(long time, String who, String kind) {
    }

    /**
     * A colony of {@code size} as MineColonies builds it: a hut of their own for each worker, a house for every three,
     * the houses twenty blocks apart along streets of five.
     */
    private void colony(int size) throws Exception {
        this.size = size;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            names.add("Colonist " + (char) ('A' + i));
        }
        stage = new Stage(names.toArray(String[]::new));
        stage.member(officer, IPermissions.OFFICER_RANK_ID);
        stage.member(guest, IPermissions.FRIEND_RANK_ID);
        List<IBuilding> houses = new ArrayList<>();
        for (int i = 0; i < (size + 2) / 3; i++) {
            IBuilding house = mock(IBuilding.class);
            when(house.getPosition()).thenReturn(new net.minecraft.core.BlockPos(20 * (i % 5), 64, 20 * (i / 5)));
            houses.add(house);
        }
        for (int i = 0; i < stage.citizens.size(); i++) {
            IBuilding hut = mock(IBuilding.class);
            when(hut.getPosition()).thenReturn(new net.minecraft.core.BlockPos(i, 64, 0));
            when(stage.citizens.get(i).getWorkBuilding()).thenReturn(hut);
            when(stage.citizens.get(i).getHomeBuilding()).thenReturn(houses.get(i / 3));
        }
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        watch = new ColonyWatch(stage.moods, stage::now, stage.grief::mourners, stage.feed);
        watch.check(stage.colony);
        // A couple (the first two), two children who grow up this month, a healer and a cook among the rest.
        ICitizenData husband = stage.citizens.get(0);
        ICitizenData wife = stage.citizens.get(1);
        when(husband.getPartner()).thenReturn(wife);
        when(wife.getPartner()).thenReturn(husband);
        when(stage.citizens.get(5).isChild()).thenReturn(true);
        when(stage.citizens.get(6).isChild()).thenReturn(true);
        stage.growing.check(stage.colony);
        stage.job(stage.citizens.get(2), "healer");
        stage.job(stage.citizens.get(3), "cook");
        care = new Care(() -> CARE, stage.friendship, stage.feed, stage.speech, stage.events, () -> true, stage::now,
                (colony, player) -> near, (player, helper, help) -> {
                    helped.add(new Cared(stage.now(), helper.getName(), help.kind()));
                    return true;
                });
    }

    @AfterEach
    void tearDown() {
        if (stage != null) {
            stage.close();
        }
    }

    private void died(String name) {
        ICitizenEventDescription event = mock(ICitizenEventDescription.class);
        when(event.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_died"));
        when(event.getCitizenName()).thenReturn(name);
        log.add(event);
    }

    /** A colonist dies for real: MineColonies logs it, the mod hears of it, and they leave the colony. */
    private void dies(ICitizenData citizen) {
        died(citizen.getName());
        stage.afterlife.died(citizen, stage.now());
        stage.citizens.remove(citizen);
    }

    /** A player is looked after once in 15 minutes at most, a colonist helps once in two days at most. */
    private void careKeepsItsWaits() {
        long playerWait = CARE.playerWait();
        for (int i = 1; i < helped.size(); i++) {
            assertTrue(helped.get(i).time() - helped.get(i - 1).time() >= playerWait, "the player waits between cares: " + helped);
        }
        for (int i = 0; i < helped.size(); i++) {
            for (int j = i + 1; j < helped.size(); j++) {
                if (helped.get(i).who().equals(helped.get(j).who())) {
                    assertTrue(helped.get(j).time() - helped.get(i).time() >= CARE.colonistRest(),
                            "a colonist rests between cares: " + helped);
                }
            }
        }
    }

    private void built(String name) {
        IBuildingEventDescription event = mock(IBuildingEventDescription.class);
        when(event.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "building_built"));
        when(event.getBuildingName()).thenReturn(name);
        log.add(event);
    }

    @Test
    void aMonthInAColonyOfSixteen() throws Exception {
        colony(16);
        month("colony.txt", 4);
    }

    /** A big colony: a hundred colonists, two mayors who drop in on ten a day each. */
    @Test
    void aMonthInAColonyOfAHundred() throws Exception {
        colony(100);
        month("colony-100.txt", 10);
    }

    /** {@code visits}: how many colonists the owner and, every other day, the officer drop in on in a day. */
    private void month(String report, int visits) throws Exception {
        UUID alex = stage.player.getUUID();
        long started = System.nanoTime();
        out.append("colony of ").append(size).append(", ").append(visits).append(" visits a day").append(System.lineSeparator());
        out.append("day cohesion trend mood     effect(walk/xp/guards)        friends quarrels lonely  feed  talk-lines"
                + "  grieving comforted cared\n");
        int lines = 0;
        int comforted = 0;
        List<String> grownUp = new ArrayList<>();
        stage.events.on(me.bytefox.hearthvalley.api.event.ColonistGrewUp.class, grew -> grownUp.add(grew.citizen().getName()));
        ICitizenData widow = stage.citizens.get(1);
        ICitizenData stranger = null;
        long firstDeath = -1;
        for (int day = 0; day < DAYS; day++) {
            int alive = stage.citizens.size();
            // The mayors: the owner talks to four a day and praises one; the officer drops in on four every other day.
            for (int i = 0; i < visits; i++) {
                ICitizenData citizen = stage.citizens.get((day * visits + i) % alive);
                stage.talk.open(stage.player, citizen);
                stage.talk.answer(stage.player, citizen, "news");
                stage.talk.answer(stage.player, citizen, "praise");
            }
            // The owner comforts whoever grieves, as the menu offers it.
            for (ICitizenData citizen : List.copyOf(stage.citizens)) {
                if (stage.talk.options(citizen, alex).contains("comfort")
                        && stage.talk.answer(stage.player, citizen, "comfort").occasion().equals("comfort")) {
                    comforted++;
                }
            }
            if (day % 2 == 0) {
                stage.presence.seen(officer);
                for (int i = 0; i < visits; i++) {
                    stage.friendship.talked(stage.citizens.get((day * visits + i + alive / 2) % alive), officer);
                }
            }
            stage.friendship.change(stage.citizens.get(day % alive), guest, 4);
            if (day % 7 == 1 || day % 7 == 4) {
                stage.gifts.gave(stage.citizens.get(random.nextInt(alive)), alex, Map.of(new ItemStack(Items.CAKE), 1));
            }
            // What happens in the colony.
            if (day % 3 == 0) {
                built("House " + day);
            }
            if (day == 10) {
                // The husband dies; two days later a stranger takes his id.
                dies(stage.citizens.get(0));
                firstDeath = stage.day();
                assertTrue(stage.grief.grieving(widow), "the widow grieves");
            }
            if (day == 12) {
                stranger = stage.newcomer(1, "Stranger Vale");
            }
            if (day == 22) {
                died("Old " + day);
            }
            if (day == 25) {
                // An old-timer, a friend of three in ten after years in the colony, dies: how many grieve at once.
                ICitizenData popular = stage.citizens.get(stage.citizens.size() - 1);
                for (int i = 7; i < stage.citizens.size() - 1; i += 3) {
                    stage.bonds.nudge(popular, stage.citizens.get(i), me.bytefox.hearthvalley.bonds.Drift.FRIENDS + 10);
                }
                long friends = stage.bonds.relationsOf(popular).values().stream()
                        .filter(rapport -> rapport >= me.bytefox.hearthvalley.bonds.Drift.FRIENDS).count();
                dies(popular);
                long mourners = stage.citizens.stream().filter(stage.grief::grieving).count();
                Cohesion.Score before = stage.cohesion.score(stage.colony);
                out.append(String.format("day 26: %s dies with %d friends, %d grieve at once; cohesion %d; a mourner's own effect %s%n",
                        popular.getName(), friends, mourners, before.value(),
                        stage.life.colonist(stage.citizens.stream().filter(stage.grief::grieving).findFirst().orElseThrow(),
                                me.bytefox.hearthvalley.bonus.Effect.NONE)));
                assertTrue(mourners <= Grief.CLOSEST_FRIENDS + 2, "the closest friends and the family grieve, not half the village");
            }
            if (day == 6 || day == 18) {
                ICitizenData kid = stage.citizens.stream().filter(ICitizenData::isChild).findFirst().orElseThrow();
                when(kid.isChild()).thenReturn(false);
                ICitizenEventDescription grown = mock(ICitizenEventDescription.class);
                when(grown.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_grown_up"));
                String name = kid.getName();
                when(grown.getCitizenName()).thenReturn(name);
                log.add(grown);
            }
            stage.growing.check(stage.colony);
            stage.sweep();
            // The owner comes home hurt from a fight, with three colonists about; the healer and the cook are their friends.
            ICitizenData healer = stage.citizens.stream().filter(c -> c.getJob() != null
                    && c.getJob().getJobRegistryEntry().getKey().getPath().equals("healer")).findFirst().orElseThrow();
            ICitizenData cook = stage.citizens.stream().filter(c -> c.getJob() != null
                    && c.getJob().getJobRegistryEntry().getKey().getPath().equals("cook")).findFirst().orElseThrow();
            stage.friendship.change(healer, alex, 2);
            stage.friendship.change(cook, alex, 2);
            int others = stage.citizens.size() - 7;
            near = List.of(new Care.Near(healer, 3), new Care.Near(cook, 4), new Care.Near(stage.citizens.get(7 + day % others), 5));
            when(stage.player.getMaxHealth()).thenReturn(20f);
            // One day badly hurt, the next well enough but hungry.
            boolean badly = day % 2 == 0;
            when(stage.player.getHealth()).thenReturn(badly ? 6f : 16f);
            when(stage.player.getFoodData().getFoodLevel()).thenReturn(badly ? 20 : 8);
            care.hurt(stage.player, Care.Blow.MONSTER, 8);
            if (day == 8) {
                stage.research.set(stage.colony, Research.GET_TOGETHERS, 1);
            }
            if (day == 16) {
                stage.research.set(stage.colony, Research.STRONG_COMMUNITY, 1);
            }
            boolean outbreak = day >= 14 && day < 16;
            for (int i = 0; i < 4; i++) {
                when(stage.citizens.get(i).getCitizenDiseaseHandler().isSick()).thenReturn(outbreak);
            }
            when(stage.colony.getOverallHappiness()).thenReturn(day >= 25 && day < 28 ? 4.0 : 7.0);
            for (int look = 0; look < LOOKS; look++) {
                boolean raid = day % 4 == 3 && look >= 14 && look < 17;
                when(stage.colony.getRaiderManager().isRaided()).thenReturn(raid);
                watch.check(stage.colony);
                care.check(stage.player);
                if (look % 5 == 0) {
                    stage.speech.remarkLine(stage.citizens.get(random.nextInt(alive)), List.of(stage.player), Component.literal("Fine day."));
                }
                int before = stage.chat.size();
                stage.runTicks(1200 / LOOKS);
                lines += stage.chat.size() - before;
            }
            stage.nextDay();

            // The invariants of the day.
            Cohesion.Score score = stage.cohesion.score(stage.colony);
            assertTrue(score.value() >= 0 && score.value() <= 100, "cohesion " + score);
            MayorBook.Contents contents = stage.book.contents(stage.player);
            MayorBook.Village village = contents.villages().get(0);
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
            bookBytes = Math.max(bookBytes, buf.writerIndex());
            assertEquals(contents, MayorBookContents.STREAM_CODEC.decode(buf).contents(), "the book on day " + day);
            assertTrue(stage.feed.recent(Stage.COLONY, 100).size() <= 3 * size, "the feed stays bounded");
            assertTrue(Math.abs(village.effect().walk()) <= 0.10 + 1e-9);
            assertEquals(List.of(), stage.warnings, "day " + day);
            long grieving = stage.citizens.stream().filter(stage.grief::grieving).count();
            if (firstDeath >= 0 && stage.day() >= firstDeath + Grief.FAMILY_DAYS && day < 25) {
                assertFalse(stage.grief.grieving(widow), "the widow's grief ends in time");
            }
            if (stranger != null) {
                assertFalse(stage.grief.grieving(stranger), "a stranger doesn't grieve for the dead");
                assertTrue(stage.friendship.rapport(stranger, alex) < 20, "a stranger isn't the dead colonist's friend");
            }
            careKeepsItsWaits();

            var effect = village.effect();
            out.append(String.format("%3d %8d %5d %-8s %+.2f/%+.2f/%+.2f          %7d %8d %6d  %4d  %d%n", day + 1, village.cohesion(),
                    village.trend(), village.mood(), effect.walk(), effect.xp(), effect.guardHealth(),
                    village.friendPairs(), village.quarrelCount(), village.lonelyCount(), stage.feed.recent(Stage.COLONY, 100).size(), lines)
                    .stripTrailing()).append(String.format("  %8d %9d %5d%n", grieving, comforted, helped.size()));
            lines = 0;
        }
        assertEquals(2, grownUp.size(), "both children grew up, once each: " + grownUp);
        assertTrue(comforted >= 1, "the widow was comforted");
        assertTrue(helped.size() >= DAYS / 2, "two friends take turns, each resting two days: " + helped);
        assertTrue(helped.stream().anyMatch(cared -> cared.kind().equals("food")), "the cook fed them while the healer rested");
        assertTrue(helped.stream().anyMatch(cared -> cared.kind().equals("heal")), "the healer healed");
        out.append(String.format("%.1f s for the month, the colony's own work included%n", (System.nanoTime() - started) / 1e9));
        // What the server pays now and then: cohesion every ten seconds (colony life), the book when it's opened.
        long t = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            stage.cohesion.score(stage.colony);
        }
        double cohesionMs = (System.nanoTime() - t) / 50 / 1e6;
        t = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            stage.book.contents(stage.player);
        }
        out.append(String.format("cohesion %.2f ms, the book %.2f ms (a colony of %d, mocks included)%n", cohesionMs,
                (System.nanoTime() - t) / 20 / 1e6, size));
        // What the newer parts cost: everyone's tastes worked out afresh (as after a restart), a day of drift with the
        // streets, the village pages with their "needs you", and how big the book gets on the wire.
        t = System.nanoTime();
        var fresh = me.bytefox.hearthvalley.gifts.GiftTastes.parse(ContentLibrary.bundled(me.bytefox.hearthvalley.gifts.GiftTastes.FILE));
        stage.citizens.forEach(citizen -> {
            var own = fresh.own("optimist", "1:" + citizen.getId());
            me.bytefox.hearthvalley.gifts.GiftTastes.join(own, fresh.work("cook", "1:" + citizen.getId(), own));
        });
        double setsMs = (System.nanoTime() - t) / 1e6;
        t = System.nanoTime();
        for (int i = 0; i < 10; i++) {
            stage.bonds.newDay();
        }
        double driftMs = (System.nanoTime() - t) / 10 / 1e6;
        t = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            stage.village.report(stage.colony, stage.player.getUUID());
        }
        double villageMs = (System.nanoTime() - t) / 20 / 1e6;
        out.append(String.format("tastes of all %d worked out %.2f ms, a day's drift with streets %.2f ms, village pages %.2f ms, "
                + "the book at most %d bytes%n", size, setsMs, driftMs, villageMs, bookBytes));
        Path file = Path.of("build", "reports", report);
        Files.createDirectories(file.getParent());
        Files.writeString(file, out, StandardCharsets.UTF_8);
        System.out.println(out);
    }
}
