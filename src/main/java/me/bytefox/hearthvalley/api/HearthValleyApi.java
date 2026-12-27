package me.bytefox.hearthvalley.api;

import me.bytefox.hearthvalley.events.ModEvents;

/** Where another mod starts: Hearth Valley's events. There is nothing else to call yet. Experimental until 1.0. */
public final class HearthValleyApi {
    private HearthValleyApi() {
    }

    public static EventBus events() {
        return ModEvents.BUS;
    }
}
