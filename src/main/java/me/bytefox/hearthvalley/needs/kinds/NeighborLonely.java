package me.bytefox.hearthvalley.needs.kinds;

import java.util.List;

import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;
import me.bytefox.hearthvalley.village.Loneliness;

/** A lonely colonist: a neighbour asks the mayor to look in. */
public final class NeighborLonely implements Detector {
    private final Loneliness loneliness;
    private final Neighbours neighbours;

    public NeighborLonely(Loneliness loneliness, ColonistBonds bonds) {
        this.loneliness = loneliness;
        this.neighbours = new Neighbours(bonds);
    }

    @Override
    public List<Need> detect(NeedInput input) {
        return loneliness.lonely(input.colony()).stream().map(lonely -> neighbours.tell(input, NeedKind.NEIGHBOR_LONELY, List.of(lonely))).toList();
    }
}
