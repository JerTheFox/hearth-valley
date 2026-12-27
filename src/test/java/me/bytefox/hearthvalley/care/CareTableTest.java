package me.bytefox.hearthvalley.care;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.minecolonies.api.colony.jobs.ModJobs;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectCategory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CareTableTest {
    private static CareTable table;

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        table = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));
    }

    @Test
    void theBundledTableIsRead() {
        assertEquals(new CareTable.Job("heal", 4, CareTable.Cures.ALL, false, false, new CareTable.Effect("minecraft:absorption", 1),
                new CareTable.Effect("minecraft:absorption", 1)), table.job("healer"));
        assertEquals(2, table.job("alchemist").hearts());
        assertEquals("potion", table.job("alchemist").heals());
        assertEquals(new CareTable.Effect("minecraft:jump_boost", 2), table.job("builder").afterFight());
        assertTrue(table.job("blacksmith").mends());
        assertEquals(null, table.job("farmer").afterFight());
        assertEquals("minecraft:absorption", table.job("farmer").cheer().id());
        assertEquals(new CareTable.Cheer(60, 3, 3, 8), table.cheer());
        assertEquals(18000, table.playerWait());
        assertEquals(48000, table.colonistRest());
    }

    @Test
    void aGrownUpOfAnyJobOrNoneCanBandage() {
        assertEquals(CareTable.Job.ANYONE, table.job(""));
        assertEquals(CareTable.Job.ANYONE, table.job("florist"));
        assertEquals(1, table.job("sawmill").hearts());
        assertEquals("bandage", table.job("sawmill").heals());
    }

    /** A job MineColonies adds has to be thought about: with no line in the table this fails. */
    @Test
    void everyJobOfMineColoniesIsInTheTableAndNoOther() {
        Set<String> theirs = Stream.of(ModJobs.class.getFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()) && field.getType() == ResourceLocation.class)
                .map(field -> {
                    try {
                        return ((ResourceLocation) field.get(null)).getPath();
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                }).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(theirs, new TreeSet<>(table.jobs().keySet()));
    }

    @Test
    void everyEffectIsOneOfTheGamesAndAGoodOne() {
        List<CareTable.Effect> effects = table.jobs().values().stream().flatMap(job -> Stream.of(job.afterFight(), job.cheer()))
                .filter(java.util.Objects::nonNull).distinct().toList();
        assertEquals(9, effects.size(), effects.toString());
        for (CareTable.Effect effect : effects) {
            var known = BuiltInRegistries.MOB_EFFECT.getOptional(ResourceLocation.parse(effect.id()));
            assertTrue(known.isPresent(), effect.id());
            assertEquals(MobEffectCategory.BENEFICIAL, known.get().getCategory(), effect.id());
        }
    }

    @Test
    void asManyJobsGiveAnEffectAsAgreed() {
        assertEquals(23, table.jobs().values().stream().filter(job -> job.afterFight() != null).count());
        assertEquals(30, table.jobs().values().stream().filter(job -> job.cheer() != null).count());
        assertEquals(12, table.jobs().values().stream().filter(CareTable.Job::feeds).count());
        assertEquals(Set.of("healer", "alchemist", "druid", "beekeeper", "cowboy"), table.jobs().entrySet().stream()
                .filter(job -> job.getValue().cures() != CareTable.Cures.NOTHING).map(java.util.Map.Entry::getKey).collect(Collectors.toSet()));
    }

    @Test
    void aTableOfTheOldRulesGivesWayToTheModsOwn() {
        assertEquals(table, CareTable.parse("""
                {"healthShare": 0.9, "radius": 6, "guardRadius": 24, "calmSeconds": 1, "playerCooldownMinutes": 1,
                 "colonistCooldownDays": 1, "jobs": {"cook": {"do": "food", "items": ["minecraft:bread"]}}}"""));
    }

    @Test
    void withABrokenFileAnyFriendStillBandages() {
        assertEquals(CareTable.DEFAULT, CareTable.parse("{not json"));
        assertEquals(CareTable.Job.ANYONE, CareTable.DEFAULT.job("healer"));
    }
}
