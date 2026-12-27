package me.bytefox.hearthvalley.events;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.api.EventBus;

/**
 * The mod's own event bus: what happens in the game and in colonies (records in {@code api.event}) goes here once,
 * and whatever reacts to it subscribes, instead of being called by hand from each place.
 * Handlers run at once, in the order they subscribed, on the thread that posts (the server thread). Other mods may subscribe
 * at any time, also while an event is being handed out: they get the next one.
 */
public final class ModEvents implements EventBus {
    /** The bus of the running mod. */
    public static final ModEvents BUS = new ModEvents();

    private final Map<Class<?>, List<Consumer<Object>>> handlers = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> void on(Class<T> type, Consumer<? super T> handler) {
        Guarded guarded = new Guarded(Guarded.nameOf(handler) + " (on " + type.getSimpleName() + ")");
        handlers.computeIfAbsent(type, key -> new CopyOnWriteArrayList<>()).add(event -> guarded.run(() -> handler.accept((T) event)));
    }

    /** Hands the event to every handler of its kind; one that throws is {@link Guarded} and the rest still run. */
    public void post(Object event) {
        for (Consumer<Object> handler : handlers.getOrDefault(event.getClass(), List.of())) {
            handler.accept(event);
        }
    }
}
