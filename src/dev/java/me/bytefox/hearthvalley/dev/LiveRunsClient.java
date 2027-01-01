package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Live runs, client side: plays the player's part on a real server and logs {@code Live run <name>: PASS} or
 * {@code FAIL}, with screenshots in {@code run/screenshots/live-*.png}. Scenarios played on the server only log
 * there; the client just stays in the game.
 */
@EventBusSubscriber(modid = HearthValley.MODID, value = Dist.CLIENT)
public final class LiveRunsClient {
    private static final int SETTLE_TICKS = 60;

    /** The script writes the server's address here once it is up; the client waits for it at the title screen. */
    private static final Path SERVER = Path.of("live-run-server");

    /** Frames drawn so far. */
    private static BoxLook boxes;
    static int frames;
    private static int colonyId = -1;
    private static String colony;
    /** Ticks since the chronicle was told in the chat, 0 before. */
    private static int told;
    private static int ticks;
    private static boolean done;
    private static WindowsSpike windows;
    private static ToastSpike toasts;
    private static RefuseSpikeClient refuse;
    private static RequestCheck request;
    private static RewardCheck reward;
    private static TalkCheck talk;
    private static TasteCheck tastes;
    private static BubbleCheck bubble;
    private static HeightCheck heights;
    private static GenderCheck gender;
    private static BookCheck book;
    private static CalendarCheck calendar;
    private static MoodCheck moods;
    private static StarsCheck stars;
    private static MemoryCheck memories;
    private static NewsCheck news;
    private static BookHelpCheck bookHelp;
    private static RequestPageCheck requestPage;
    private static ChroniclePageCheck chroniclePage;
    private static ChroniclerPageCheck chroniclerPage;
    private static SeasonLengthCheck seasonLength;
    private static PersonPastCheck personPast;
    private static AchievementCheck achievements;
    private static DebugCheck debug;
    private static AdminCheck admin;
    private static FestivalCheck festivals;
    private static BlockCheck.View block;
    private static PresentCheck presents;
    private static RarityCheck rarity;
    private static final HelpView HELP = new HelpView();
    private static int colonistId = -1;

    private LiveRunsClient() {
    }

    static void report(String format, Object... args) {
        HearthValley.LOGGER.info("Live run " + LiveRuns.run() + ": " + format, args);
    }

    static void shot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.getMainRenderTarget(), message -> { });
    }

    @SubscribeEvent
    public static void chat(ClientChatReceivedEvent event) {
        String text = event.getMessage().getString();
        if (text.startsWith(LiveRuns.READY)) {
            String rest = text.substring(LiveRuns.READY.length());
            colonyId = Integer.parseInt(rest.substring(0, rest.indexOf('|')));
            colony = rest.substring(rest.indexOf('|') + 1);
        } else if (text.startsWith(PairSetup.GO)) {
            PairCheck.told(text.substring(PairSetup.GO.length()));
            event.setCanceled(true);
        } else if (text.startsWith(RequestSetup.OTHERS)) {
            RequestCheck.others = Arrays.stream(text.substring(RequestSetup.OTHERS.length()).split(",")).map(Integer::parseInt).toList();
        } else if (text.startsWith(RefuseSpike.COLONIST)) {
            colonistId = Integer.parseInt(text.substring(RefuseSpike.COLONIST.length()));
        } else if (text.startsWith(TasteSetup.GUESS)) {
            TasteCheck.guess = text.substring(TasteSetup.GUESS.length());
        } else if (text.startsWith(GenderSetup.COUPLE)) {
            gender = new GenderCheck(text.substring(GenderSetup.COUPLE.length()).split("\\|"));
        } else if (text.startsWith(HelpView.TELL)) {
            HELP.tell(text.substring(HelpView.TELL.length()));
            event.setCanceled(true);
        } else if (LiveRuns.run().startsWith("chronicle") && text.contains(", year 1, season 1") || text.startsWith(ChroniclerCheck.WORDS)) {
            told = 1;
        } else if (text.startsWith(CareCheck.LETTERS)) {
            // An id that isn't theirs or is taken already does nothing on the server.
            for (int id = 0; id < 100; id++) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new me.bytefox.hearthvalley.network.LetterAction(id,
                        me.bytefox.hearthvalley.network.LetterAction.TAKE));
            }
        }
    }

    /** The run plays alone: whatever is typed or clicked in the window by whoever sits at the computer is let go. */
    @SubscribeEvent
    public static void realKey(ScreenEvent.KeyPressed.Pre event) {
        ignore(event, event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE ? "Esc" : "a key");
    }

    @SubscribeEvent
    public static void realClick(ScreenEvent.MouseButtonPressed.Pre event) {
        ignore(event, "a click");
    }

    private static void ignore(ICancellableEvent event, String what) {
        if (!LiveRuns.run().isEmpty() && !done) {
            report("{} from the real keyboard or mouse ignored", what);
            event.setCanceled(true);
        }
    }

    /** Which screen closed and by whose call, in case a check finds none open. */
    @SubscribeEvent
    public static void closing(ScreenEvent.Closing event) {
        if (!LiveRuns.run().isEmpty() && !done) {
            String by = StackWalker.getInstance().walk(frames -> frames.map(StackWalker.StackFrame::toStackTraceElement).skip(1)
                    .filter(frame -> !frame.getClassName().contains("neoforged")).limit(5)
                    .map(frame -> frame.getClassName().substring(frame.getClassName().lastIndexOf('.') + 1) + "." + frame.getMethodName())
                    .collect(java.util.stream.Collectors.joining(" < ")));
            HearthValley.LOGGER.info("Closed {}: {}", event.getScreen().getClass().getSimpleName(), by);
        }
    }

    /** The game's own "Chat messages can't be verified" would lie over the first pictures. */
    @SubscribeEvent
    public static void toast(ToastAddEvent event) {
        if (!LiveRuns.run().isEmpty() && event.getToast() instanceof SystemToast toast
                && toast.getToken() == SystemToast.SystemToastId.UNSECURE_SERVER_WARNING) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void drawn(RenderFrameEvent.Post event) {
        frames++;
    }

    /** The game is started together with the server and joins it when both are ready. */
    private static void join(Minecraft minecraft) {
        if (minecraft.level != null || !(minecraft.screen instanceof TitleScreen) || minecraft.getOverlay() != null || !Files.exists(SERVER)) {
            return;
        }
        try {
            String address = Files.readString(SERVER);
            ConnectScreen.startConnecting(minecraft.screen, minecraft, ServerAddress.parseString(address),
                    new ServerData("live run", address, ServerData.Type.OTHER), false, null);
        } catch (IOException e) {
            report("FAIL, no address of the server: {}", e);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!LiveRuns.run().isEmpty()) {
            InnerMouse.install(minecraft);
            join(minecraft);
        }
        if (done || colony == null || minecraft.player == null || ++ticks < SETTLE_TICKS) {
            return;
        }
        switch (LiveRuns.run()) {
            case "smoke" -> {
                shot(minecraft, "live-smoke");
                boolean loaded = ModList.get().isLoaded(HearthValley.MODID) && ModList.get().isLoaded("minecolonies");
                report(loaded ? "PASS, in {}" : "FAIL, a mod is missing on the client", colony);
                done = true;
            }
            case "windows" -> {
                windows = windows == null ? new WindowsSpike(colonyId) : windows;
                done = windows.tick(minecraft);
            }
            case "toast" -> {
                toasts = toasts == null ? new ToastSpike() : toasts;
                done = toasts.tick(minecraft);
            }
            case "help", "help-again" -> HELP.tick(minecraft);
            // The server plays it all; the client takes a picture of what the commands answered.
            case "chronicle", "chronicle-again" -> {
                if (told > 0 && ++told == 20) {
                    shot(minecraft, "live-" + LiveRuns.run());
                }
            }
            case "chronicler", "old-village", "old-village-new" -> {
                if (told > 0) {
                    switch (++told) {
                        case 10 -> Scenes.language(minecraft, "en_us");
                        case 20 -> shot(minecraft, "live-" + LiveRuns.run() + "-en");
                        case 22 -> Scenes.language(minecraft, "ru_ru");
                        case 30 -> shot(minecraft, "live-" + LiveRuns.run() + "-ru");
                        default -> {
                        }
                    }
                }
            }
            case "care" -> {
                // The server plays it all; the client takes pictures of the guard's line.
                HELP.tick(minecraft);
            }
            case "refuse" -> {
                refuse = refuse == null && colonistId >= 0 ? new RefuseSpikeClient(colonyId, colonistId) : refuse;
                done = refuse == null || refuse.tick(minecraft);
            }
            case "request", "request-reproach", "request-again", "request-pair", "favours", "favours-again", "carry", "carry-again", "hunt", "hunt-again" -> {
                request = request == null && colonistId >= 0 ? new RequestCheck(colonyId, colonistId) : request;
                done = request != null && request.tick();
            }
            case "reward", "reward-again" -> {
                reward = reward == null && colonistId >= 0 ? new RewardCheck(colonistId) : reward;
                done = reward != null && reward.tick();
            }
            case "talk" -> {
                talk = talk == null && colonistId >= 0 ? new TalkCheck(colonyId, colonistId) : talk;
                done = talk == null || talk.tick(minecraft);
            }
            case "tastes" -> {
                tastes = tastes == null && colonistId >= 0 ? new TasteCheck(colonyId, colonistId) : tastes;
                done = tastes != null && tastes.tick(minecraft);
            }
            case "debug" -> {
                debug = debug == null && colonistId >= 0 ? new DebugCheck(colonistId) : debug;
                done = debug != null && debug.tick(minecraft);
            }
            case "admin" -> {
                admin = admin == null ? new AdminCheck() : admin;
                done = admin.tick();
            }
            case "book" -> {
                book = book == null ? new BookCheck() : book;
                done = book.tick(minecraft);
            }
            case "book-help", "book-help-again" -> {
                bookHelp = bookHelp == null ? new BookHelpCheck(LiveRuns.run().endsWith("-again")) : bookHelp;
                done = bookHelp.tick();
            }
            case "chronicle-page" -> {
                chroniclePage = chroniclePage == null ? new ChroniclePageCheck(() -> colonistId) : chroniclePage;
                done = chroniclePage.tick();
            }
            case "chronicler-page" -> {
                chroniclerPage = chroniclerPage == null ? new ChroniclerPageCheck(() -> colonistId) : chroniclerPage;
                done = chroniclerPage.tick();
            }
            case "season-length", "season-length-again" -> {
                seasonLength = seasonLength == null ? new SeasonLengthCheck(() -> colonistId, LiveRuns.run().endsWith("-again")) : seasonLength;
                done = seasonLength.tick();
            }
            case "person-past" -> {
                personPast = personPast == null ? new PersonPastCheck(() -> colonistId) : personPast;
                done = personPast.tick();
            }
            case "request-page" -> {
                requestPage = requestPage == null ? new RequestPageCheck(() -> colonistId) : requestPage;
                done = requestPage.tick();
            }
            case "achievements", "achievements-again" -> {
                achievements = achievements == null ? new AchievementCheck(colonyId, () -> colonistId, LiveRuns.run().endsWith("-again")) : achievements;
                done = achievements.tick();
            }
            case "news", "news-again" -> {
                news = news == null ? new NewsCheck(colonyId, LiveRuns.run().endsWith("-again")) : news;
                done = news.tick();
            }
            case "memories" -> {
                memories = memories == null ? new MemoryCheck(colonyId) : memories;
                done = memories.tick();
            }
            case "stars" -> {
                stars = stars == null ? new StarsCheck() : stars;
                done = stars.tick();
            }
            case "moods" -> {
                moods = moods == null ? new MoodCheck() : moods;
                done = moods.tick();
            }
            case "calendar" -> {
                calendar = calendar == null ? new CalendarCheck() : calendar;
                done = calendar.tick(minecraft);
            }
            case "festivals", "festivals-again", "bouquet", "bouquet-again", "tournament", "tournament-again", "founding", "founding-again",
                    "remembrance", "remembrance-again", "exchange", "exchange-again", "pair" -> {
                festivals = festivals == null ? new FestivalCheck(colonyId, LiveRuns.run()) : festivals;
                done = festivals.tick();
            }
            case "box-look" -> {
                boxes = boxes == null ? new BoxLook() : boxes;
                done = boxes.tick();
            }
            case "rarity" -> {
                rarity = rarity == null ? new RarityCheck() : rarity;
                done = rarity.tick();
            }
            case "block" -> {
                block = block == null ? new BlockCheck.View() : block;
                done = block.tick();
            }
            case "presents", "presents-again", "presents-mods", "no-room" -> {
                presents = presents == null && colonistId >= 0 ? new PresentCheck(colonistId) : presents;
                done = presents != null && presents.tick();
            }
            case "bubble" -> {
                bubble = bubble == null ? new BubbleCheck() : bubble;
                done = bubble.tick(minecraft);
            }
            case "heights" -> {
                heights = heights == null ? new HeightCheck() : heights;
                done = heights.tick(minecraft);
            }
            case "gender" -> done = gender != null && gender.tick(minecraft);
            case "gift" -> {
                if (minecraft.screen instanceof me.bytefox.hearthvalley.client.GiftScreen) {
                    shot(minecraft, "live-gift-window");
                    report("gift window on screen");
                    done = true;
                }
            }
            default -> done = true;
        }
    }
}
