package me.bytefox.hearthvalley.api;

import java.util.function.Consumer;

/**
 * Hearth Valley's own events, records in {@link me.bytefox.hearthvalley.api.event}. Handlers run at once, on the
 * server thread, in the order they subscribed.
 */
public interface EventBus {
    <T> void on(Class<T> type, Consumer<? super T> handler);
}
