package me.bytefox.hearthvalley.needs.kinds;

import java.util.Comparator;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;
import me.bytefox.hearthvalley.village.Cohesion;

/** Grown-ups with a grudge against the mayor who asks, as cohesion counts one; the strongest first. */
public final class Grudge implements Detector {
    private final FriendshipService friendship;
    private final Cohesion cohesion;

    public Grudge(FriendshipService friendship, Cohesion cohesion) {
        this.friendship = friendship;
        this.cohesion = cohesion;
    }

    @Override
    public List<Need> detect(NeedInput input) {
        return input.colony().getCitizenManager().getCitizens().stream()
                .filter(citizen -> !citizen.isChild() && cohesion.grudge(friendship.rapport(citizen, input.player())))
                .sorted(Comparator.comparingInt((ICitizenData citizen) -> friendship.rapport(citizen, input.player())).thenComparingInt(ICitizenData::getId))
                .map(citizen -> Need.own(NeedKind.GRUDGE, citizen.getId())).toList();
    }
}
