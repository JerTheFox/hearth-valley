package me.bytefox.hearthvalley.research;

import java.util.HashMap;
import java.util.Map;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.resources.ResourceLocation;

/**
 * How far a colony has researched the mod's own branch of MineColonies' research tree ("Community"): the strength of
 * each of its effects, as MineColonies keeps it ({@code hearthvalley:effects/<effect>}), 0 if not researched. A debug command
 * may set it by hand until the branch is in place. Server thread only.
 */
public final class Research {
    /** The top step of the colony's effects opens; the second level makes it stronger. */
    public static final String STRONG_COMMUNITY = "strong_community";
    /** Colonists who live or work together grow close faster. */
    public static final String GET_TOGETHERS = "get_togethers";
    /** News is remembered longer and a word about a neighbour lets slip what they like more often. */
    public static final String VILLAGE_NEWS = "village_news";

    /** Levels set by hand, by {@code colony:effect}; not saved. */
    private final Map<String, Double> set = new HashMap<>();

    public double level(IColony colony, String effect) {
        Double byHand = set.get(ColonyKey.of(colony).prefix() + effect);
        if (byHand != null) {
            return byHand;
        }
        try {
            return colony.getResearchManager().getResearchEffects()
                    .getEffectStrength(effect(effect));
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
    }

    /** The id MineColonies knows an effect of ours by: {@code hearthvalley:effects/<effect>}. */
    public static ResourceLocation effect(String effect) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "effects/" + effect);
    }

    /** A node of the branch: {@code hearthvalley:community/<node>}. */
    public static ResourceLocation node(String node) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "community/" + node);
    }

    public static final ResourceLocation BRANCH = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "community");

    /** The colony's level of an effect set by hand ({@code /hvdebug research}); a negative one goes back to MineColonies'. */
    public void set(IColony colony, String effect, double level) {
        if (level < 0) {
            set.remove(ColonyKey.of(colony).prefix() + effect);
        } else {
            set.put(ColonyKey.of(colony).prefix() + effect, level);
        }
    }

    public void clear() {
        set.clear();
    }
}
