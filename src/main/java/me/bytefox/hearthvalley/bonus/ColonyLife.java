package me.bytefox.hearthvalley.bonus;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.ServerSettings;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Colony life in the work, without a mixin: every ten seconds each colony's effect ({@link ColonyEffects}, from its
 * cohesion and research) and each colonist's own share from friendship with the mayors still playing ({@link Bonuses})
 * go on as transient attribute modifiers (walking speed, guards' health) and extra experience in the main skill as
 * MineColonies' own comes in. All of it goes with the mod. Ported in part from Living Colonists ({@code WorkBoost}).
 * Server thread only.
 */
public final class ColonyLife {
    /** How often colonies are looked at, in server ticks: ten seconds. */
    static final int CHECK = 200;
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "colony_life");

    private final Cohesion cohesion;
    private final Research research;
    private final FriendshipService friendship;
    private final Supplier<Settings> settings;
    /** The main skill and its experience as last seen, by colonist; not saved. */
    private final Map<String, Seen> seen = new HashMap<>();
    private final Guarded guarded = new Guarded("Colony life in the work");

    /** How much faster a colonist learns by a holiday's title, over the cap. */
    private ToDoubleFunction<ICitizenData> titles = citizen -> 0;
    /** How much more health a guard has by a holiday's title, over the colony's share. */
    private ToDoubleFunction<ICitizenData> health = citizen -> 0;

    private record Seen(Skill skill, String name, double experience) {
    }

    /** The server's say: whether colony life shows in the work, and how strongly (1 as is). */
    public record Settings(boolean on, double strength) {
        public static final Settings DEFAULT = new Settings(true, 1);

        public static Settings fromServer() {
            return new Settings(ServerSettings.BONUSES.get(), ServerSettings.BONUS_STRENGTH.get());
        }
    }

    /** What the first step and the top one give, and whether the top one is open: it takes the Strong community research. */
    public record Steps(Effect good, Effect top, boolean open) {
    }

    public ColonyLife(Cohesion cohesion, Research research, FriendshipService friendship, Supplier<Settings> settings) {
        this.settings = settings;
        this.cohesion = cohesion;
        this.research = research;
        this.friendship = friendship;
    }

    /** What the holidays' titles give: how much faster one learns, and how much more health a guard has. */
    public void titles(ToDoubleFunction<ICitizenData> titles, ToDoubleFunction<ICitizenData> health) {
        this.titles = titles;
        this.health = health;
    }

    /** What a title's share comes to on this server, in per cent. */
    public int percent(double share) {
        Settings now = settings.get();
        return now.on() ? (int) Math.round(share * now.strength() * 100) : 0;
    }

    /** The colony's effect now; none when the server turned it off. */
    public Effect effect(IColony colony) {
        return effect(colony, cohesion.score(colony));
    }

    /** The same, with the colony's cohesion already worked out. */
    public Effect effect(IColony colony, Cohesion.Score score) {
        Settings now = settings.get();
        if (!now.on()) {
            return Effect.NONE;
        }
        return ColonyEffects.of(score.value(), research.level(colony, Research.STRONG_COMMUNITY), now.strength());
    }

    /** What each step of cohesion gives the colony, whether or not it has reached it. */
    public Steps steps(IColony colony) {
        Settings now = settings.get();
        if (!now.on()) {
            return new Steps(Effect.NONE, Effect.NONE, true);
        }
        double level = research.level(colony, Research.STRONG_COMMUNITY);
        return new Steps(ColonyEffects.of(ColonyEffects.GOOD, level, now.strength()),
                ColonyEffects.of(ColonyEffects.TOP, Math.max(1, level), now.strength()), level >= 1);
    }

    /** What the colonist gets: the colony's effect with their own friendship with the mayors. */
    public Effect colonist(ICitizenData citizen, Effect colony) {
        return colonist(citizen, colony, cohesion.active(Colonies.mayors(citizen.getColony())));
    }

    /** The same, with the colony's active mayors already found. */
    public Effect colonist(ICitizenData citizen, Effect colony, Set<UUID> active) {
        Settings now = settings.get();
        // By the mayor they're closest to: a quarrel with another takes nothing away.
        double share = citizen.isChild() || !now.on() ? 0 : Bonuses.friendship(friendship.warmest(citizen, active));
        Effect own = Bonuses.colonist(colony, share, now.strength());
        return now.on() && citizen.getJob() != null ? Bonuses.titled(own, titles.applyAsDouble(citizen),
                citizen.getJob().isGuard() ? health.applyAsDouble(citizen) : 0, now.strength()) : own;
    }

    public void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK != 0) {
            return;
        }
        for (IColony colony : Colonies.all()) {
            guarded.run(() -> {
                Effect effect = effect(colony);
                Set<UUID> active = cohesion.active(Colonies.mayors(colony));
                for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
                    apply(citizen, colonist(citizen, effect, active));
                }
            });
        }
    }

    void apply(ICitizenData citizen, Effect effect) {
        citizen.getEntity().ifPresent(entity -> {
            modifier(entity, Attributes.MOVEMENT_SPEED, effect.walk(), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
            boolean guard = citizen.getJob() != null && citizen.getJob().isGuard();
            modifier(entity, Attributes.MAX_HEALTH, guard ? effect.guardHealth() : 0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        });
        experience(citizen, effect.xp());
    }

    private static void modifier(LivingEntity entity, Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier now = instance.getModifier(ID);
        if (now != null && now.amount() == amount) {
            return;
        }
        instance.removeModifier(ID);
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(ID, amount, operation));
        }
        if (attribute == Attributes.MAX_HEALTH && entity.getHealth() > entity.getMaxHealth()) {
            entity.setHealth(entity.getMaxHealth());
        }
    }

    /** The main skill of the colonist's job, or null without one. */
    public static Skill mainSkill(ICitizenData citizen) {
        return citizen.getJob() != null && citizen.getJob().getWorkModule() instanceof WorkerBuildingModule module
                ? module.getPrimarySkill() : null;
    }

    /** Adds a share of the experience the colonist earned in their main skill since the last look. */
    void experience(ICitizenData citizen, double share) {
        Skill skill = mainSkill(citizen);
        String key = Citizens.key(citizen);
        if (skill == null) {
            seen.remove(key);
            return;
        }
        var data = citizen.getCitizenSkillHandler().getSkills().get(skill);
        if (data == null) {
            return;
        }
        double now = data.getExperience();
        Seen before = seen.put(key, new Seen(skill, citizen.getName(), now));
        // A level-up starts the count again: nothing to add this time. So does other work, or somebody else under the number.
        if (before == null || before.skill() != skill || !before.name().equals(citizen.getName()) || now <= before.experience() || share == 0) {
            return;
        }
        citizen.getCitizenSkillHandler().addXpToSkill(skill, (now - before.experience()) * share, citizen);
        seen.put(key, new Seen(skill, citizen.getName(), citizen.getCitizenSkillHandler().getSkills().get(skill).getExperience()));
    }

    /** A deleted colony: its colonists' experience as last seen goes. */
    public void forget(ColonyKey colony) {
        seen.keySet().removeIf(key -> Citizens.isIn(key, colony));
    }

    /** The server stopped. */
    public void clear() {
        seen.clear();
    }
}
