package me.bytefox.hearthvalley.needs.kinds;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/** Two colonists at odds (as the village tab counts quarrels), worst first: a third asks the mayor to make peace. */
public final class NeighborQuarrel implements Detector {
    private final ColonistBonds bonds;
    private final Neighbours neighbours;

    public NeighborQuarrel(ColonistBonds bonds) {
        this.bonds = bonds;
        this.neighbours = new Neighbours(bonds);
    }

    private record Pair(ICitizenData first, ICitizenData second, int rapport) {
    }

    @Override
    public List<Need> detect(NeedInput input) {
        List<Pair> pairs = new ArrayList<>();
        for (ICitizenData citizen : input.colony().getCitizenManager().getCitizens()) {
            bonds.relationsOf(citizen).forEach((other, rapport) -> {
                ICitizenData them = input.colony().getCitizenManager().getCivilian(other);
                if (them != null && citizen.getId() < other && rapport <= -Drift.FRIENDS) {
                    pairs.add(new Pair(citizen, them, rapport));
                }
            });
        }
        pairs.sort(java.util.Comparator.comparingInt(Pair::rapport));
        return pairs.stream().map(pair -> neighbours.tell(input, NeedKind.NEIGHBOR_QUARREL, List.of(pair.first(), pair.second()))).toList();
    }
}
