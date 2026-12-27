package me.bytefox.hearthvalley.scenarios;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What the mod costs in colonies of 5, 25, 100 and 150 after sixty days with a usual mayor: time and memory of a new day,
 * of the check for who plays and of the book, and the size of the saved files and of the book's packet. Every colonist is a
 * stand-in, whose every answer costs more than the field it stands for, so the times are only good for comparing two builds
 * measured in turn; the sizes are exact. Reports go to {@code build/minecraft-junit/build/reports/load-<size>.txt}. Run
 * alone, with nothing else on the computer: {@code ./gradlew test -PwithSlow --tests '*LoadSimulation'}.
 */
@Tag("slow")
class LoadSimulation {
    private static final int WARM = 60;
    private static final int DAYS = 40;
    private static final int TIMES = 60;

    private final com.sun.management.ThreadMXBean memory = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final StringBuilder out = new StringBuilder();

    @ParameterizedTest
    @ValueSource(ints = {5, 25, 100, 150})
    void load(int size) throws Exception {
        try (Stage stage = BalanceSimulation.colony(size, 700)) {
            String[] jobs = {"farmer", "miner", "builder", "baker", "fisherman", "knight", "lumberjack", "cook", "florist"};
            for (int i = 0; i < size; i++) {
                stage.job(stage.citizens.get(i), i % 10 == 9 ? null : jobs[i % 10]);
            }
            int[] day = {0};
            for (int i = 0; i < WARM; i++) {
                play(stage, ++day[0]);
                stage.calendar.next(stage.colony);
                stage.nextDay();
                forget(stage);
            }
            out.append("colony of ").append(size).append(" after ").append(WARM).append(" days\n");
            measure("a new day of the mod", DAYS, () -> {
                play(stage, ++day[0]);
                forget(stage);
            }, stage::nextDay);
            measure("a new calendar day", DAYS, () -> {
                play(stage, ++day[0]);
                stage.nextDay();
                forget(stage);
            }, () -> stage.calendar.next(stage.colony));
            measure("who plays, every 20 s", TIMES, () -> forget(stage), () -> stage.calendar.check(stage.onlinePlayers()));
            measure("the score of cohesion", TIMES, () -> forget(stage), () -> stage.cohesion.score(stage.colony));
            measure("the village page", TIMES, () -> forget(stage), () -> stage.village.report(stage.colony, stage.player.getUUID()));
            measure("the whole book", TIMES, () -> forget(stage), () -> stage.book.contents(stage.player));
            measure("the evening's and boxes' check", TIMES, () -> forget(stage), () -> stage.exchange.check(stage.colonies));
            sizes(stage);
        }
        BalanceSimulation.write("load-" + size + ".txt", out);
    }

    private static void play(Stage stage, int day) {
        FestivalYearSimulation.usual(stage, day, 3);
    }

    private static void forget(Stage stage) {
        org.mockito.Mockito.clearInvocations(stage.colony, stage.colony.getCitizenManager(), stage.colony.getPermissions(), stage.player);
    }

    /** The middle one and the spread between the quarters: a garbage collection in one of them says nothing. */
    private void measure(String what, int times, Runnable before, Runnable work) {
        double[] millis = new double[times];
        double[] kilobytes = new double[times];
        for (int i = 0; i < times; i++) {
            before.run();
            long bytes = memory.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            work.run();
            millis[i] = (System.nanoTime() - start) / 1e6;
            kilobytes[i] = (memory.getCurrentThreadAllocatedBytes() - bytes) / 1024.0;
        }
        // The first third warms the code up.
        millis = Arrays.copyOfRange(millis, times / 3, times);
        kilobytes = Arrays.copyOfRange(kilobytes, times / 3, times);
        Arrays.sort(millis);
        Arrays.sort(kilobytes);
        int n = millis.length;
        out.append(String.format(java.util.Locale.ROOT, "%-32s %9.3f ms (%.3f to %.3f), %9.1f KB%n", what, millis[n / 2], millis[n / 4], millis[3 * n / 4], kilobytes[n / 2]));
    }

    private void sizes(Stage stage) throws Exception {
        Map<String, SavedData> files = new LinkedHashMap<>();
        files.put("personality", stage.personalityData);
        files.put("friendship", stage.friendshipData);
        files.put("gifts", stage.giftData);
        files.put("bonds", stage.bondsData);
        files.put("feed", stage.feedData);
        files.put("calendar", stage.calendarData);
        files.put("letters", stage.letterData);
        for (var file : files.entrySet()) {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            ByteArrayOutputStream plain = new ByteArrayOutputStream();
            CompoundTag tag = file.getValue().save(new CompoundTag(), RegistryAccess.EMPTY);
            NbtIo.writeCompressed(tag, packed);
            NbtIo.write(tag, new DataOutputStream(plain));
            out.append(String.format("file %-12s %8d bytes, %8d packed%n", file.getKey(), plain.size(), packed.size()));
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(stage.book.contents(stage.player)));
        out.append(String.format("the book's packet %d bytes%n", buf.writerIndex()));
    }
}
