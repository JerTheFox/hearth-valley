package me.bytefox.hearthvalley.needs.kinds;

import java.util.List;

import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/** A colonist has been waiting for something to work with longer than the table's wait, builders too. They say it. */
public final class RequestWaiting implements Detector {
    @Override
    public List<Need> detect(NeedInput input) {
        return input.facts().citizens().stream()
                .filter(citizen -> citizen.work() != null)
                .filter(citizen -> citizen.requests().stream().anyMatch(request -> input.waited("request:" + request,
                        input.table().requestWaitingDays())))
                .map(citizen -> {
                    String longest = citizen.requests().stream().max(java.util.Comparator.comparingInt(request -> input.days("request:" + request)))
                            .orElseThrow();
                    return Need.own(NeedKind.REQUEST_WAITING, citizen.id()).at(citizen.work())
                            .waiting(input.days("request:" + longest)).showing(citizen.item(longest));
                })
                .toList();
    }
}
