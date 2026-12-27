package me.bytefox.hearthvalley.dev;

import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.network.MayorBookContents;
import me.bytefox.hearthvalley.parts.GameHooks;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * {@code load}: what the mod costs a real server in a colony of 5, 25, 100 and 150 colonists. The mod's tick listeners are taken off
 * the bus and called from here, each with its time and memory; so are a new game day, the book and the saved files. One line for each
 * thing measured, {@code load <size> <what>: …}, to compare two builds; nothing of the kind is a pass or a fail.
 */
final class LoadCheck {
    private static final int[] SIZES = {5, 25, 100, 150};
    /** Days the colony lives through before it is measured, then ticks that warm the code up, ticks measured and days measured. */
    private static final int LIVED = 30;
    private static final int WARM = 2000;
    private static final int TICKS = 6000;
    private static final int DAYS = 9;
    /** The mod looks for a new day this often. */
    private static final int DAY_CHECK = 100;

    private static final com.sun.management.ThreadMXBean MEMORY = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    /** One listener of the mod and what it cost. */
    private static final class Part {
        final String name;
        final Consumer<ServerTickEvent.Post> work;
        long nanos;
        long most;
        long bytes;

        Part(String name, Consumer<ServerTickEvent.Post> work) {
            this.name = name;
            this.work = work;
        }
    }

    private final ServerPlayer player;
    private final IColony colony;
    private final Parts mod;
    private final List<Part> parts = new ArrayList<>();
    private int size = -1;
    private int ticks;
    private long began;
    /** Of this tick: the mod's time and memory. */
    private long nanos;
    private long bytes;
    private double[] ofMod = new double[TICKS];
    private double[] ofServer = new double[TICKS];
    private long allocated;
    private final List<Double> days = new ArrayList<>();
    private final List<Double> dayBytes = new ArrayList<>();
    private double worst;
    private double worstBytes;

    private LoadCheck(ServerPlayer player, IColony colony) throws ReflectiveOperationException {
        this.player = player;
        this.colony = colony;
        this.mod = mod();
        takeOver();
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ServerTickEvent.Pre event) -> began = System.nanoTime());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        try {
            new LoadCheck(player, colony);
            player.setInvulnerable(true);
            player.server.tickRateManager().setTickRate(400);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LiveRuns.report("FAIL, {}", e.toString());
        }
        return () -> {
        };
    }

    static Object field(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals(name)) {
                    field.setAccessible(true);
                    return field.get(owner);
                }
            }
        }
        throw new NoSuchFieldException(name + " of " + owner.getClass());
    }

    /** What listens to an event on the game's bus, as it was given to the bus. */
    private static List<Object> listeners(Class<?> event) throws ReflectiveOperationException {
        var lists = NeoForge.EVENT_BUS.getClass().getDeclaredMethod("getListenerList", Class.class);
        lists.setAccessible(true);
        Object list = lists.invoke(NeoForge.EVENT_BUS, event);
        var all = list.getClass().getDeclaredMethod("getListeners");
        all.setAccessible(true);
        List<Object> found = new ArrayList<>();
        for (Object listener : ((Object[]) all.invoke(list)).clone()) {
            try {
                found.add(field(listener, "consumer"));
            } catch (NoSuchFieldException e) {
                // One of a class with @SubscribeEvent, none of the mod's.
            }
        }
        return found;
    }

    /** The mod's systems: its listeners hold them. */
    static Parts mod() throws ReflectiveOperationException {
        for (Object consumer : listeners(ServerStartingEvent.class)) {
            for (Field field : consumer.getClass().getDeclaredFields()) {
                if (field.getType() == GameHooks.class) {
                    field.setAccessible(true);
                    return (Parts) field(field.get(consumer), "parts");
                }
            }
        }
        throw new NoSuchFieldException("no listener of the mod");
    }

    /** The mod's listeners of the server's tick leave the bus; {@link #tick} calls them in their place. */
    @SuppressWarnings("unchecked")
    private void takeOver() throws ReflectiveOperationException {
        for (Object consumer : listeners(ServerTickEvent.Post.class)) {
            String type = consumer.getClass().getName();
            if (type.startsWith("me.bytefox.hearthvalley.") && !type.contains(".dev.")) {
                NeoForge.EVENT_BUS.unregister(consumer);
                parts.add(new Part(name(consumer), (Consumer<ServerTickEvent.Post>) consumer));
            }
        }
        LiveRuns.report("measuring {} listeners: {}", parts.size(), parts.stream().map(part -> part.name).toList());
    }

    /** What the mod's log calls the part, or the class it is written in. */
    private static String name(Object consumer) throws ReflectiveOperationException {
        String type = consumer.getClass().getSimpleName().replaceAll("\\$\\$Lambda.*", "");
        for (Field field : consumer.getClass().getDeclaredFields()) {
            field.setAccessible(true);
            if (field.get(consumer) instanceof me.bytefox.hearthvalley.events.Guarded guarded) {
                return (String) field(guarded, "part");
            }
        }
        return type;
    }

    private void tick(ServerTickEvent.Post event) {
        nanos = 0;
        bytes = 0;
        for (Part part : parts) {
            long before = MEMORY.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            part.work.accept(event);
            long took = System.nanoTime() - start;
            long memory = MEMORY.getCurrentThreadAllocatedBytes() - before;
            part.nanos += took;
            part.most = Math.max(part.most, took);
            part.bytes += memory;
            nanos += took;
            bytes += memory;
        }
        try {
            step(event.getServer());
        } catch (Exception e) {
            HearthValley.LOGGER.error("Live run load", e);
            LiveRuns.report("FAIL, {}", e.toString());
            NeoForge.EVENT_BUS.unregister(this);
            parts.clear();
            size = SIZES.length;
        }
    }

    private void step(MinecraftServer server) throws Exception {
        if (size >= SIZES.length) {
            return;
        }
        if (size < 0) {
            size = 0;
            people(SIZES[size]);
            ticks = 0;
            return;
        }
        ticks++;
        int lived = LIVED * DAY_CHECK;
        int warm = lived + WARM;
        int measured = warm + TICKS;
        int done = measured + DAYS * DAY_CHECK;
        if (ticks <= lived) {
            if (ticks % DAY_CHECK == 1) {
                visit(ticks / DAY_CHECK);
                nextDay(server);
            }
        } else if (ticks == warm) {
            for (Part part : parts) {
                part.nanos = part.most = part.bytes = 0;
            }
            allocated = 0;
        } else if (ticks > warm && ticks <= measured) {
            ofMod[ticks - warm - 1] = nanos / 1e6;
            ofServer[ticks - warm - 1] = (System.nanoTime() - began) / 1e6;
            allocated += bytes;
            if (ticks == measured) {
                steady();
            }
        } else if (ticks > measured) {
            // The dearest of the ticks between two days is the one the new day began on.
            if (nanos / 1e6 > worst) {
                worst = nanos / 1e6;
                worstBytes = bytes / 1024.0;
            }
            if ((ticks - measured) % DAY_CHECK == 0) {
                days.add(worst);
                dayBytes.add(worstBytes);
                worst = 0;
            }
            if ((ticks - measured) % DAY_CHECK == 1 && ticks < done) {
                visit(ticks / DAY_CHECK);
                nextDay(server);
            }
            if (ticks >= done) {
                say("a new day", days.stream().skip(2).mapToDouble(Double::doubleValue).toArray(), "ms", dayBytes.stream().mapToDouble(Double::doubleValue).sorted().skip(DAYS / 2).findFirst().orElse(0));
                days.clear();
                dayBytes.clear();
                book();
                files(server);
                ticks = 0;
                if (++size < SIZES.length) {
                    people(SIZES[size]);
                } else {
                    LiveRuns.report("PASS, measured colonies of {}", Arrays.toString(SIZES));
                }
            }
        }
    }

    private void nextDay(MinecraftServer server) {
        server.overworld().setDayTime(server.overworld().getDayTime() + 24000);
    }

    /** So many colonists, each with a body in the world, around the player. */
    private void people(int wanted) {
        var citizens = colony.getCitizenManager();
        List<ICitizenData> now = new ArrayList<>(citizens.getCitizens());
        for (int i = now.size() - 1; i >= wanted; i--) {
            now.get(i).getEntity().ifPresent(body -> body.discard());
            citizens.removeCivilian(now.get(i));
        }
        for (int i = now.size(); i < wanted; i++) {
            citizens.spawnOrCreateCivilian(null, player.level(), List.of(player.blockPosition()), true);
        }
        LiveRuns.report("load {}: {} colonists, {} of them in the world", wanted, citizens.getCitizens().size(),
                citizens.getCitizens().stream().filter(one -> one.getEntity().isPresent()).count());
    }

    /** The mayor's day: three talks in the circle, as the simulations have it. */
    private void visit(int day) {
        FriendshipService friendship = mod.people.friendship;
        List<ICitizenData> all = colony.getCitizenManager().getCitizens();
        int circle = Math.min(20, all.size());
        for (int i = 0; i < Math.min(3, circle); i++) {
            friendship.talked(all.get((day * 3 + i) % circle), player.getUUID());
        }
    }

    private void steady() {
        say("the mod in a tick", ofMod.clone(), "ms", allocated / 1024.0 / TICKS);
        LiveRuns.report("load {} mean of the mod in a tick: {} ms, the dearest {} ms", SIZES[size], number(Arrays.stream(ofMod).average().orElse(0)),
                number(Arrays.stream(ofMod).max().orElse(0)));
        say("the whole tick of the server", ofServer.clone(), "ms", 0);
        Map<String, Part> byName = new TreeMap<>();
        parts.forEach(part -> byName.put(part.name, part));
        byName.values().stream().sorted((one, other) -> Long.compare(other.nanos, one.nanos)).forEach(part ->
                LiveRuns.report("load {} part {}: {} us a tick, the dearest {} ms, {} KB a tick", SIZES[size], part.name,
                        number(part.nanos / 1e3 / TICKS), number(part.most / 1e6), number(part.bytes / 1024.0 / TICKS)));
    }

    private void say(String what, double[] values, String unit, double kilobytes) {
        Arrays.sort(values);
        int n = values.length;
        LiveRuns.report("load {} {}: {} {} ({} to {}, 99% under {}), {} KB", SIZES[size], what, number(values[n / 2]), unit, number(values[n / 4]),
                number(values[3 * n / 4]), number(values[Math.min(n - 1, n * 99 / 100)]), number(kilobytes));
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private void book() {
        MayorBook book = mod.books.book;
        double[] millis = new double[40];
        double memory = 0;
        MayorBook.Contents contents = null;
        for (int i = 0; i < 100; i++) {
            long before = MEMORY.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            contents = book.contents(player, colony);
            if (i >= 60) {
                millis[i - 60] = (System.nanoTime() - start) / 1e6;
            }
            memory = (MEMORY.getCurrentThreadAllocatedBytes() - before) / 1024.0;
        }
        say("the book", millis, "ms", memory);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
        LiveRuns.report("load {} the book's packet: {} bytes", SIZES[size], buf.writerIndex());
    }

    private void files(MinecraftServer server) throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, SavedData> cache = (Map<String, SavedData>) field(server.overworld().getDataStorage(), "cache");
        for (var one : new TreeMap<>(cache).entrySet()) {
            if (!one.getKey().startsWith(HearthValley.MODID) || one.getValue() == null) {
                continue;
            }
            CompoundTag tag = null;
            double[] millis = new double[20];
            for (int i = 0; i < millis.length; i++) {
                long start = System.nanoTime();
                tag = one.getValue().save(new CompoundTag(), server.registryAccess());
                millis[i] = (System.nanoTime() - start) / 1e6;
            }
            Arrays.sort(millis);
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, packed);
            LiveRuns.report("load {} file {}: {} bytes, {} packed, made in {} ms", SIZES[size], one.getKey(), tag.sizeInBytes(), packed.size(), number(millis[10]));
        }
    }
}
