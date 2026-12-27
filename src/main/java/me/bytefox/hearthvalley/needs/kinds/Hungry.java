package me.bytefox.hearthvalley.needs.kinds;

import java.util.Comparator;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/** Grown-ups starving, once they are more than the odd case; the hungriest first, each says it themselves. */
public final class Hungry implements Detector {
    /** Below this MineColonies saturation a colonist is starving, not just ready for a meal. */
    private static final double STARVING = 1;
    /** The share of grown-ups starving that needs the mayor. */
    private static final double SHARE = 0.25;

    @Override
    public List<Need> detect(NeedInput input) {
        List<ICitizenData> grownUps = input.colony().getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).toList();
        List<ICitizenData> starving = grownUps.stream().filter(citizen -> citizen.getSaturation() < STARVING)
                .sorted(Comparator.comparingDouble(ICitizenData::getSaturation).thenComparingInt(ICitizenData::getId)).toList();
        return starving.size() < SHARE * grownUps.size() ? List.of()
                : starving.stream().map(citizen -> Need.own(NeedKind.HUNGRY, citizen.getId())).toList();
    }
}
