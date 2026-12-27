package me.bytefox.hearthvalley.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class ModEventsTest {
    private record Ping(String what) {
    }

    private record Other() {
    }

    @Test
    void eachHandlerGetsItsOwnKindInOrder() {
        ModEvents bus = new ModEvents();
        List<String> got = new ArrayList<>();
        bus.on(Ping.class, ping -> got.add("a:" + ping.what()));
        bus.on(Ping.class, ping -> got.add("b:" + ping.what()));
        bus.on(Other.class, other -> got.add("other"));
        bus.post(new Ping("x"));
        assertEquals(List.of("a:x", "b:x"), got);
    }

    /** Another mod subscribes from a handler: the others still get the event, the new one the next. */
    @Test
    void aHandlerMaySubscribeAnother() {
        ModEvents bus = new ModEvents();
        List<String> got = new ArrayList<>();
        bus.on(Ping.class, ping -> {
            if (ping.what().equals("first")) {
                bus.on(Ping.class, later -> got.add("new:" + later.what()));
            }
        });
        bus.on(Ping.class, ping -> got.add("old:" + ping.what()));
        bus.post(new Ping("first"));
        assertEquals(List.of("old:first"), got);
        bus.post(new Ping("second"));
        assertEquals(List.of("old:first", "old:second", "new:second"), got);
    }

    @Test
    void aFailingHandlerDoesNotStopTheOthers() {
        ModEvents bus = new ModEvents();
        List<String> got = new ArrayList<>();
        bus.on(Ping.class, ping -> {
            throw new IllegalStateException("broken");
        });
        bus.on(Ping.class, ping -> got.add(ping.what()));
        bus.post(new Ping("y"));
        assertEquals(List.of("y"), got);
    }
}
