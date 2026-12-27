package me.bytefox.hearthvalley.needs.kinds;

import java.util.List;

import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/** A colonist in mourning: someone close asks the mayor to comfort them. */
public final class NeighborGrief implements Detector {
    private final Grief grief;
    private final Neighbours neighbours;

    public NeighborGrief(Grief grief, ColonistBonds bonds) {
        this.grief = grief;
        this.neighbours = new Neighbours(bonds);
    }

    @Override
    public List<Need> detect(NeedInput input) {
        return input.colony().getCitizenManager().getCitizens().stream().filter(grief::grieving)
                .map(mourner -> neighbours.tell(input, NeedKind.NEIGHBOR_GRIEF, List.of(mourner))).toList();
    }
}
