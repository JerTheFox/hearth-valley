package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import me.bytefox.hearthvalley.admin.AdminCommands;
import me.bytefox.hearthvalley.admin.Help;
import me.bytefox.hearthvalley.admin.Systems;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.debug.DebugCommands;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@code /hearthvalley} as a server's admin types it, and {@code /hvdebug} still able to do all it could. */
class AdminCommandsScenariosTest {
    /** A message carries its text as one string, and the game writes no longer one. */
    private static final int MESSAGE = 65_535;

    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private final AtomicInteger reloads = new AtomicInteger();
    private final List<String> replies = new ArrayList<>();
    private final Language language = Language.getInstance();
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private ServerPlayer sam;

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Cora");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        sam = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, 2);
        when(sam.getUUID()).thenReturn(id);
        when(sam.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        var players = stage.server().getPlayerList();
        when(players.getPlayerByName("Sam")).thenReturn(sam);
        Systems systems = new Systems(stage.parts, () -> List.of("grumbler", "veteran"), reloads::incrementAndGet);
        AdminCommands.register(dispatcher, systems);
        DebugCommands.register(dispatcher, systems, mock(TalkMenuHooks.class));
    }

    /** As a server does, whose game has the mod's English lines. */
    private static void speakEnglish() {
        Map<String, String> texts = new HashMap<>();
        Language.loadFromJson(AdminCommandsScenariosTest.class.getResourceAsStream("/assets/hearthvalley/lang/en_us.json"), texts::put);
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String otherwise) {
                return texts.getOrDefault(key, otherwise);
            }

            @Override
            public boolean has(String key) {
                return texts.containsKey(key);
            }

            @Override
            public Map<String, String> getLanguageData() {
                return texts;
            }

            @Override
            public Component getComponent(String key) {
                return null;
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return FormattedCharSequence.EMPTY;
            }
        });
    }

    @AfterEach
    void close() {
        Language.inject(language);
        stage.close();
    }

    private CommandSourceStack source(int permission) {
        CommandSource chat = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                replies.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return true;
            }
        };
        return new CommandSourceStack(chat, Vec3.ZERO, Vec2.ZERO, stage.level(), permission, "Alex", Component.literal("Alex"), stage.server(), stage.player);
    }

    /** What the command answers. */
    private String typed(String command) throws CommandSyntaxException {
        replies.clear();
        dispatcher.execute("hearthvalley" + (command.isEmpty() ? "" : " ") + command, source(2));
        assertEquals(1, replies.size(), command);
        return replies.getFirst();
    }

    private String refused(String command) {
        return assertThrows(CommandSyntaxException.class, () -> typed(command), command).getMessage();
    }

    /** Every form a command can be typed in: {@code title give <colonist> <title>}. */
    private static Set<String> forms(CommandNode<CommandSourceStack> node, String path) {
        Set<String> forms = new TreeSet<>();
        if (node.getCommand() != null) {
            forms.add(path.strip());
        }
        for (var child : node.getChildren()) {
            forms.addAll(forms(child, path + " " + (child instanceof LiteralCommandNode ? child.getName() : "<" + child.getName() + ">")));
        }
        return forms;
    }

    /** The same out of a line of the help: {@code [value]} is there or not, {@code give|take} is either. */
    private static Set<String> forms(String words) {
        Set<String> forms = new TreeSet<>(Set.of(""));
        for (String word : words.split(" ")) {
            Set<String> longer = new TreeSet<>();
            for (String form : forms) {
                if (word.startsWith("[")) {
                    longer.add(form);
                    longer.add((form + " <" + word.substring(1, word.length() - 1) + ">").strip());
                } else {
                    for (String one : word.split("\\|")) {
                        longer.add((form + " " + one).strip());
                    }
                }
            }
            forms = longer;
        }
        return forms;
    }

    @Test
    void theHelpHasEveryCommandAndNoOther() {
        Set<String> told = new TreeSet<>(Set.of(""));
        for (Help.Line line : Help.LINES) {
            assertFalse(line.does().isBlank(), line.words());
            told.addAll(forms(line.words()));
        }
        assertEquals(told, forms(dispatcher.getRoot().getChild("hearthvalley"), ""));
    }

    @Test
    void theHelpIsShownWithAndWithoutTheWord() throws CommandSyntaxException {
        String help = typed("help");
        assertEquals(help, typed(""));
        for (Help.Line line : Help.LINES) {
            assertTrue(help.contains("\n " + line.words() + " " + line.does()), line.words());
        }
    }

    @Test
    void withoutThePermissionThereIsNoSuchCommand() {
        for (String name : List.of("hearthvalley", "hvdebug")) {
            assertFalse(dispatcher.getRoot().getChild(name).canUse(source(1)), name);
            assertTrue(dispatcher.getRoot().getChild(name).canUse(source(2)), name);
        }
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("hearthvalley friendship darcy 50", source(1)));
        assertEquals(List.of(), replies);
        assertEquals(0, stage.friendship.rapport(darcy, stage.player.getUUID()));
    }

    /** The file lists the forms it had before the admin's commands were taken out of it. */
    @Test
    void theOwnBuildsCommandCanDoAllItCould() throws IOException {
        List<String> before;
        try (var file = AdminCommandsScenariosTest.class.getResourceAsStream("/hvdebug-commands.txt")) {
            before = new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
        assertEquals(154, before.size());
        for (String form : before) {
            String command = form.replace("<colonist>", "darcy").replace("<first>", "darcy").replace("<second>", "hunter").replace("<rapport>", "45")
                    .replace("<archetype>", "grumbler").replace("<season>", "summer").replace("<day>", "4").replace("<count>", "1").replace("<level>", "1")
                    .replace("give all_requests <part>", "give all_requests hunt").replace("take all_requests <part>", "take all_requests hunt")
                    .replace("all_seasons <part>", "all_seasons winter").replaceAll("<\\w+>", "word");
            var parsed = dispatcher.parse(command, source(2));
            assertFalse(parsed.getReader().canRead(), command + ": " + parsed.getExceptions());
            assertTrue(parsed.getContext().getCommand() != null, command);
            assertEquals(form.contains("<part>"), command.endsWith(" hunt") || command.endsWith(" winter"), command);
            // Nothing of it is taken for a player's name.
            assertFalse(parsed.getContext().getArguments().containsKey("player"), command);
        }
        Set<String> admin = forms(dispatcher.getRoot().getChild("hearthvalley"), "");
        admin.removeAll(Set.of("", "help"));
        Set<String> own = forms(dispatcher.getRoot().getChild("hvdebug"), "");
        assertTrue(own.containsAll(admin), "all the admin has is there too");
        assertTrue(own.size() > admin.size() + 40, own.size() + " and " + admin.size());
    }

    @Test
    void friendshipIsShownAndSetForWhoTypesOrForThePlayerNamed() throws CommandSyntaxException {
        assertTrue(typed("friendship darcy 45").startsWith("Darcy Abbott: friendship 45, "));
        assertTrue(typed("friendship darcy -30 Sam").startsWith("Sam: Darcy Abbott: friendship -30, "));
        assertTrue(typed("friendship 1 Sam").startsWith("Sam: Darcy Abbott: friendship -30, "));
        assertTrue(typed("friendship 1").startsWith("Darcy Abbott: friendship 45, "));
        assertEquals(45, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertEquals(-30, stage.friendship.rapport(darcy, sam.getUUID()));
    }

    @Test
    void aPlayerWhoIsNotInTheGameChangesNothing() {
        assertEquals("argument.entity.notfound.player", assertThrows(CommandSyntaxException.class, () -> typed("friendship darcy 45 Nobody"))
                .getRawMessage() instanceof Component text && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key ? key.getKey() : "");
        assertEquals(0, stage.friendship.rapport(darcy, stage.player.getUUID()));
    }

    @Test
    void tastesGiftsAndMemoryGoToThePlayerNamed() throws CommandSyntaxException {
        int all = stage.gifts.likes(darcy).size();
        assertEquals("Sam: All " + all + " of Darcy Abbott's tastes learned", typed("tastes darcy learn Sam"));
        assertEquals(all, stage.gifts.known(darcy, sam.getUUID()).size());
        assertEquals(0, stage.gifts.known(darcy, stage.player.getUUID()).size());
        assertTrue(typed("tastes darcy").startsWith("Darcy Abbott's set, "));
        assertEquals("Sam: Darcy Abbott: this week's gifts start over", typed("gifts reset darcy Sam"));
        stage.requests.memory.set(darcy, sam.getUUID(), RequestKind.HUNT, 2);
        assertTrue(typed("memory darcy Sam").startsWith("Sam: Darcy Abbott remembers:\n hunt 2"));
        assertEquals("Darcy Abbott remembers no help of yours", typed("memory darcy"));
    }

    private String debug(String command) throws CommandSyntaxException {
        replies.clear();
        dispatcher.execute("hvdebug " + command, source(2));
        return String.join("\n", replies);
    }

    @Test
    void theChronicleIsShownAndWrittenInByHand() throws CommandSyntaxException {
        stage.calendar.next(stage.colony);
        assertTrue(debug("chronicle").startsWith("Blackwood, year 1, season 1: arrived 0, born 0, grown up 0, died 0, returned 0. Not over yet"), replies.toString());
        assertEquals("Written down: reconciled", debug("chronicle add reconciled darcy hunter"));
        assertEquals("The chronicle has it already: reconciled", debug("chronicle add reconciled darcy hunter"));
        assertEquals("Written down: defended", debug("chronicle add defended darcy"));
        stage.personalities.setArchetype(darcy, "grumbler");
        assertTrue(debug("chronicle 1 1").contains(": reconciled Darcy Abbott, Hunter Casey (Darcy Abbott, reconciled.self."), replies.toString());
        assertTrue(debug("chronicle chronicler").startsWith("The chronicler: Darcy Abbott, number "), replies.toString());
        assertEquals("Darcy Abbott writes it already", debug("chronicle chronicler darcy"));
        assertEquals("Hunter Casey writes the chronicle now", debug("chronicle chronicler hunter"));
        assertTrue(debug("chronicle").contains(": handed Darcy Abbott, Hunter Casey (Hunter Casey, handed."), replies.toString());
        assertEquals("Darcy Abbott writes the chronicle now", debug("chronicle chronicler darcy"));
        String past = debug("chronicle past darcy");
        assertTrue(past.contains("reconciled Darcy Abbott, Hunter Casey (") && past.contains("[the village's too]") && past.contains(": defended Darcy Abbott"), past);
        assertEquals("Former colonists: none", debug("chronicle former"));
        assertEquals("The chronicle knows nobody of this number", debug("chronicle former 99"));
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        int number = stage.chronicle.dead(Stage.COLONY).getFirst().number();
        assertTrue(debug("chronicle former").contains("\n " + number + " Darcy Abbott, died "), replies.toString());
        assertTrue(debug("chronicle former " + number).contains(": died Darcy Abbott (Hunter Casey, died."), replies.toString());
        assertTrue(debug("chronicle chronicler").startsWith("The chronicler: Hunter Casey"), replies.toString());
    }

    @Test
    void theChronicleOfAYearIsShown() throws CommandSyntaxException {
        speakEnglish();
        assertEquals("Blackwood: no chronicle yet, the colony's calendar hasn't begun", typed("chronicle"));
        stage.chronicle.founded(stage.colony);
        stage.chronicle.look();
        stage.calendar.next(stage.colony);
        assertEquals("""
                Blackwood, the chronicle of year 1:
                 spring, not over yet: arrived 0, born 0, grown up 0, died 0, returned 0
                  spring 1: The village was founded""", typed("chronicle").lines().map(line -> line.replaceAll("founded\\. .*", "founded"))
                .collect(Collectors.joining("\n")));
        stage.chronicle.write(stage.colony, Kind.RECONCILED, List.of(stage.chronicle.person(darcy).number(), stage.chronicle.person(hunter).number()), null, 0);
        stage.chronicle.write(stage.colony, Kind.DEFENDED, List.of(stage.chronicle.person(darcy).number()), stage.player.getUUID(), 0);
        String spring = typed("chronicle 1");
        assertEquals(spring, typed("chronicle"), "the year it is");
        assertTrue(spring.contains(": With the mayor's help, Darcy Abbott and Hunter Casey made up after a bitter quarrel. "), spring);
        assertFalse(spring.contains("battle") || spring.contains("summer"), spring);
        stage.calendar.set(stage.colony, 1, 1);
        String summer = typed("chronicle");
        assertTrue(summer.contains("\n spring: arrived ") && summer.contains("\n  at its end: ") && summer.contains("\n summer, not over yet: "), summer);
        assertFalse(summer.contains("hearthvalley."), summer);
        stage.calendar.set(stage.colony, 3, 1000);
        stage.calendar.next(stage.colony);
        assertFalse(typed("chronicle").contains("made up"), "another year");
        assertEquals(summer.lines().toList().subList(1, 5), typed("chronicle 1").lines().toList().subList(1, 5));
        assertEquals("Blackwood: nothing of year 3, the chronicle has years 1 to 2", typed("chronicle 3"));
        assertThrows(CommandSyntaxException.class, () -> typed("chronicle 0"));
    }

    @Test
    void whatIsFromBeforeTheChronicleIsToldApart() throws CommandSyntaxException {
        stage.calendar.set(stage.colony, 2, 5);
        stage.chronicle.attach(new ChronicleData());
        stage.chronicle.look();
        String year = typed("chronicle");
        assertTrue(year.startsWith("Blackwood, the chronicle of year 1, begun on autumn 5, year 1:\n spring: before the chronicle\n summer: before the chronicle\n"
                + " autumn, not over yet: arrived "), year);
        assertFalse(year.contains("winter"), year);
    }

    /** The seasons get shorter on autumn 5: what was written keeps its dates in either command, as in the book. */
    @Test
    void anotherSeasonLengthLeavesTheDatesAlone() throws CommandSyntaxException {
        speakEnglish();
        stage.calendar.next(stage.colony);
        stage.calendar.set(stage.colony, 2, 5);
        int one = stage.chronicle.person(darcy).number();
        stage.chronicle.write(stage.colony, Kind.FAIR, List.of(one), null, 0);
        stage.calendarTable = me.bytefox.hearthvalley.calendar.CalendarTable.parse("{\"seasonDays\": 12, \"nearMinutes\": 1}");
        stage.calendar.next(stage.colony);
        assertTrue(typed("chronicle 1").contains("\n  autumn 5: Darcy Abbott"), replies.toString());
        assertTrue(typed("chronicle past darcy").contains("\n autumn 5, year 1: "), replies.toString());
        assertTrue(debug("chronicle past darcy").contains("\n autumn 5, year 1: fair"), replies.toString());
        assertTrue(typed("chronicle").startsWith("Blackwood, the chronicle of year 2"), replies.toString());
    }

    /** What is between a colonist and one mayor is for nobody else, not even for that mayor here: others read over their shoulder. */
    @Test
    void aColonistsPastIsShownWithoutWhatIsBetweenThemAndAMayor() throws CommandSyntaxException {
        speakEnglish();
        stage.calendar.next(stage.colony);
        assertEquals("Darcy Abbott's past: nothing yet", typed("chronicle past darcy"));
        int one = stage.chronicle.person(darcy).number();
        for (Kind kind : List.of(Kind.BEST_FRIEND, Kind.DEFENDED, Kind.HARD_REQUEST)) {
            for (UUID mayor : List.of(stage.player.getUUID(), sam.getUUID())) {
                stage.chronicle.write(stage.colony, kind, List.of(one), mayor, 0);
            }
        }
        assertEquals("Darcy Abbott's past: nothing yet", typed("chronicle past darcy"));
        stage.chronicle.write(stage.colony, Kind.QUARREL, List.of(one, stage.chronicle.person(hunter).number()), null, 0);
        stage.chronicle.write(stage.colony, Kind.FAIR, List.of(stage.chronicle.person(hunter).number()), null, 0);
        assertEquals("Darcy Abbott's past:\n spring 1, year 1: Had a bitter quarrel with Hunter Casey", typed("chronicle past darcy"));
        String past = typed("chronicle past \"Hunter Casey\"");
        assertTrue(past.contains("quarrel with Darcy Abbott\n") && past.contains("Named Worker of the Year. "), past);
        assertTrue(refused("chronicle past nobody").contains("No colonist \"nobody\""));
    }

    @Test
    void theChroniclerIsShownAndAnotherOneNamed() throws CommandSyntaxException {
        speakEnglish();
        stage.calendar.next(stage.colony);
        assertEquals("Blackwood: Darcy Abbott writes the chronicle", typed("chronicler"));
        assertEquals("Darcy Abbott writes the chronicle already", typed("chronicler darcy"));
        // An operator needs no rank in the colony.
        stage.rank(IPermissions.HOSTILE_RANK_ID);
        assertEquals("Hunter Casey writes the chronicle now", typed("chronicler hunter"));
        assertEquals("Blackwood: Hunter Casey writes the chronicle", typed("chronicler"));
        assertTrue(typed("chronicle").contains(": Hunter Casey took over from Darcy Abbott as chronicler. "), replies.toString());
        when(darcy.isChild()).thenReturn(true);
        assertEquals("Darcy Abbott is a child, and only a grown-up can write the chronicle", typed("chronicler darcy"));
        assertEquals("Blackwood: Hunter Casey writes the chronicle", typed("chronicler"));
        stage.afterlife.died(hunter, stage.now());
        stage.citizens.remove(hunter);
        assertEquals("Blackwood: Cora writes the chronicle", typed("chronicler"));
        stage.afterlife.died(stage.citizens.getLast(), stage.now());
        stage.citizens.removeLast();
        assertEquals("Blackwood: nobody writes the chronicle until there is a grown-up", typed("chronicler"));
    }

    @Test
    void aColonistRemembersWhenAsked() throws CommandSyntaxException {
        stage.calendar.next(stage.colony);
        assertEquals("Darcy Abbott could remember: nothing", debug("recollect darcy"));
        assertEquals("Darcy Abbott has nothing to remember", debug("recollect darcy say"));
        assertEquals("Darcy Abbott has nothing to remember", debug("recollect darcy talk"));
        debug("chronicle add helped darcy hunter");
        for (int day = 0; day < 96; day++) {
            stage.calendar.next(stage.colony);
        }
        stage.parts.past.recollections.lines(occasion -> true);
        assertEquals("Darcy Abbott could remember:\n past.year.helped Hunter Casey", debug("recollect darcy"));
        stage.dice(0.99);
        assertEquals("greet", stage.talk.open(stage.player, darcy).occasion());
        assertEquals("Darcy Abbott will open the next talk with the past", debug("recollect darcy talk"));
        var answer = stage.talk.open(stage.player, darcy);
        assertEquals("past.year.helped", answer.occasion());
        answer.telling().begins();
        answer.telling().ended(true);
        assertEquals("greet", stage.talk.open(stage.player, darcy).occasion());
        assertEquals("Darcy Abbott could remember: nothing", debug("recollect darcy"));
    }

    @Test
    void whatWasRestoredIntoTheChronicleIsShown() throws CommandSyntaxException {
        stage.calendar.next(stage.colony);
        stage.calendar.set(stage.colony, 2, 1);
        // The calendar has a death, and only then the chronicle begins.
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        stage.chronicle.attach(new ChronicleData());
        stage.chronicle.look();
        String restored = debug("chronicle restored");
        assertTrue(restored.contains(": 1. The calendar has 0 guessed days and 0 dead without a day") && restored.contains(": died Darcy Abbott\n")
                && restored.contains(": old_village (Hunter Casey, old_village."), restored);
        assertThrows(CommandSyntaxException.class, () -> debug("chronicle add old_village hunter"));
        stage.chronicle.attach(new ChronicleData());
        stage.chronicle.founded(stage.colony);
        assertEquals("Nothing to restore: the village isn't older than its chronicle", debug("chronicle restored"));
    }

    @Test
    void whoTheyAreAndHowTheyGetAlong() throws CommandSyntaxException {
        assertEquals("Darcy Abbott is now grumbler", typed("character darcy grumbler"));
        assertEquals("Darcy Abbott is grumbler", typed("character \"Darcy Abbott\""));
        assertTrue(refused("character darcy nonsense").contains("No character \"nonsense\""));
        assertTrue(refused("character nobody").contains("No colonist \"nobody\""));
        assertEquals("Darcy Abbott and Hunter Casey: now 45", typed("bond darcy hunter 45"));
        assertEquals("Darcy Abbott and Hunter Casey: 45", typed("bond darcy hunter"));
        assertTrue(typed("bonds hunter").contains("\n Darcy Abbott: 45"));
        assertTrue(typed("colonists").startsWith("Blackwood:\n 1 Darcy Abbott, grumbler, friendship 0\n 2 Hunter Casey, "));
        assertEquals("Darcy Abbott mourns nobody", typed("grief darcy"));
    }

    @Test
    void theVillageTheCalendarAndItsHolidays() throws CommandSyntaxException {
        assertTrue(typed("village").startsWith("Blackwood, village pages: "));
        assertTrue(typed("cohesion").startsWith("Blackwood, cohesion "));
        assertTrue(typed("mood").startsWith("Blackwood, mood "));
        assertTrue(typed("lonely").startsWith("Blackwood, lonely:"));
        assertTrue(typed("needs").contains(" needs in Blackwood"));
        assertTrue(typed("feed").startsWith("Blackwood, feed of the last 7 days:"));
        assertTrue(typed("title give darcy fair").contains("the calendar hasn't begun"));
        typed("calendar set summer 4");
        assertEquals(1, stage.calendar.date(ColonyKey.of(stage.colony)).orElseThrow().season());
        assertTrue(typed("holiday fair").contains("; holiday fair;"));
        assertTrue(typed("festival").contains("fair"));
        assertEquals("Blackwood: today's holiday begins anew", typed("festival reset"));
        assertTrue(typed("festival candle").startsWith("Not tonight"));
        assertTrue(typed("festival box Hunter Casey").startsWith("Not today"));
        assertTrue(typed("birthday darcy today").contains(", today true,"));
        assertEquals("Darcy Abbott has the title fair now", typed("title give darcy fair"));
        assertTrue(typed("title").contains("Darcy Abbott: fair, days left "));
        assertEquals("Darcy Abbott has the title fair no more", typed("title take darcy fair"));
    }

    @Test
    void aRequestIsGivenDoneAndClosedByHand() throws CommandSyntaxException {
        assertEquals("Blackwood: no requests", typed("request"));
        assertTrue(refused("request give darcy practice").contains("there are [check_on, deliver, bring, reconcile, hunt]"));
        assertTrue(refused("request give darcy hunt huge").contains("there are [easy, medium, hard]"));
        assertTrue(typed("request give darcy hunt medium").startsWith("Darcy Abbott: medium hunt, free"));
        assertTrue(typed("request done darcy").startsWith("Nothing changed: "), "nobody took it");
        Request hunt = stage.requests.requests.open(darcy).orElseThrow();
        var pockets = stage.inventory(stage.player.getUUID());
        when(stage.player.getInventory()).thenReturn(pockets);
        stage.requests.talk.answer(stage.player, hunt.id(), Answer.TAKE);
        assertEquals(RequestState.TAKEN, hunt.state());
        assertTrue(typed("request done darcy").startsWith("Darcy Abbott: medium hunt, done"));
        List<RequestClosed> closed = new ArrayList<>();
        stage.events.on(RequestClosed.class, closed::add);
        assertTrue(typed("request close darcy").startsWith("Darcy Abbott: medium hunt, closed (command)"));
        assertEquals("command", closed.getFirst().reason());
        assertEquals("Darcy Abbott asks for nothing", typed("request close darcy"));
        assertTrue(typed("request").startsWith("Blackwood: 0 open, 1 over\n Darcy Abbott: "));
    }

    @Test
    void advancementsAreGivenToThePlayerNamed() throws CommandSyntaxException {
        when(stage.awards.give(eq(sam), any())).thenReturn(true);
        assertEquals("Sam: birthday: given", typed("advancements give birthday Sam"));
        verify(stage.awards, never()).give(eq(stage.player), any());
        assertEquals("birthday: nothing to take", typed("advancements take birthday"));
        assertTrue(typed("advancements Sam").startsWith("Sam: root: "));
        assertTrue(refused("advancements give nonsense").contains("No advancement \"nonsense\""));
        assertTrue(refused("advancements give all").contains("No advancement \"all\""));
    }

    @Test
    void withoutAColonyItSaysSoAndTheHelpStillShows() throws CommandSyntaxException {
        stage.colonies.clear();
        stage.playerAway(true);
        for (String command : List.of("colonists", "village", "mood", "calendar", "request", "festival", "title", "book", "chronicle", "chronicler")) {
            assertTrue(refused(command).contains("You belong to no colony"), command);
        }
        assertEquals(typed(""), typed("help"));
    }

    /** Another colony of the player's in the Nether, whose ids begin at 1 too. */
    private List<ICitizenData> nether(String... names) {
        List<ICitizenData> people = new ArrayList<>();
        stage.another(Stage.COLONY.id(), Level.NETHER, people, names);
        return people;
    }

    @Test
    void aColonistIsLookedForInOneColonyOnly() throws CommandSyntaxException {
        List<ICitizenData> others = nether("Fern Hale", "Ivy Marsh", "Rain Dell", "Zoe Quinn");
        assertTrue(refused("friendship 4 78").contains("No colonist \"4\" in Blackwood"));
        for (String command : List.of("friendship zoe 78", "friendship \"Zoe Quinn\"", "character zoe grumbler", "birthday zoe today", "title give zoe fair",
                "request close zoe", "request give 4 hunt", "bonds zoe", "tastes zoe", "gifts reset zoe", "memory zoe", "grief zoe", "chronicle past zoe", "chronicler zoe")) {
            assertTrue(refused(command).contains("in Blackwood"), command);
        }
        assertEquals(0, stage.friendship.rapport(others.get(3), stage.player.getUUID()));
        typed("friendship 1 50");
        assertEquals(50, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertEquals(0, stage.friendship.rapport(others.getFirst(), stage.player.getUUID()));
    }

    @Test
    void bothOfABondAreOfTheColonyInReadingToo() throws CommandSyntaxException {
        nether("Fern Hale", "Ivy Marsh");
        typed("bond darcy hunter 72");
        assertTrue(refused("bond darcy ivy 5").contains("No colonist \"ivy\""));
        assertTrue(refused("bond darcy ivy").contains("No colonist \"ivy\""));
        assertEquals(72, stage.bonds.rapport(darcy, hunter));
    }

    @Test
    void aNameOfSeveralChangesNobodyAndTellsTheirIds() throws CommandSyntaxException {
        ICitizenData namesake = stage.newcomer(7, "Darcy Vale");
        String several = refused("friendship darcy 50");
        assertTrue(several.contains("1 Darcy Abbott") && several.contains("7 Darcy Vale") && !several.contains("Hunter"), several);
        assertTrue(refused("friendship darcy").contains("7 Darcy Vale"));
        assertEquals(0, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertEquals(0, stage.friendship.rapport(namesake, stage.player.getUUID()));
        typed("friendship 7 50");
        typed("friendship \"Darcy Abbott\" 20");
        assertEquals(50, stage.friendship.rapport(namesake, stage.player.getUUID()));
        assertEquals(20, stage.friendship.rapport(darcy, stage.player.getUUID()));
    }

    /** A colonist can be called like another's id. */
    @Test
    void anIdComesBeforeAName() throws CommandSyntaxException {
        ICitizenData odd = stage.newcomer(9, "2");
        typed("friendship 2 30");
        assertEquals(30, stage.friendship.rapport(hunter, stage.player.getUUID()));
        assertEquals(0, stage.friendship.rapport(odd, stage.player.getUUID()));
    }

    @Test
    void theListAndTheRepliesTellWhichColonyItIs() throws CommandSyntaxException {
        assertFalse(typed("friendship 1").contains("Blackwood"), "there is only one");
        assertFalse(typed("colonists").contains("Other colonies"));
        nether("Zoe Quinn");
        String list = typed("colonists");
        assertTrue(list.startsWith("Blackwood:\n 1 Darcy Abbott, "), list);
        assertFalse(list.contains("Zoe"), "an id of theirs would be somebody else's here");
        assertTrue(list.contains("Colony 1 of the_nether"), list);
        assertTrue(typed("friendship 1").startsWith("Blackwood: Darcy Abbott: "));
        assertTrue(typed("friendship 1 5 Sam").startsWith("Blackwood: Sam: Darcy Abbott: "));
    }

    @Test
    void coloniesOfOneNameAreToldApart() throws CommandSyntaxException {
        var other = stage.another(4, Level.NETHER, new ArrayList<>(), "Zoe Quinn");
        when(other.getName()).thenReturn("Blackwood");
        String list = typed("colonists");
        assertTrue(list.startsWith("Blackwood (1, overworld):") && list.contains("Blackwood (4, the_nether)"), list);
    }

    @Test
    void theColonistsOfferedAreOfTheSameColony() {
        nether("Zoe Quinn");
        stage.newcomer(7, "Darcy Abbott");
        var parsed = dispatcher.parse("hearthvalley friendship ", source(2));
        Set<String> offered = new TreeSet<>(dispatcher.getCompletionSuggestions(parsed).join().getList().stream().map(one -> one.getText()).toList());
        assertTrue(offered.containsAll(Set.of("1", "2", "3", "7", "\"Hunter Casey\"")), offered.toString());
        assertFalse(offered.contains("\"Zoe Quinn\""), offered.toString());
        assertFalse(offered.contains("\"Darcy Abbott\""), "it would be refused: " + offered);
    }

    @Test
    void aBirthdayMovedToTodayTakesNoTitleOfTheDay() throws CommandSyntaxException {
        typed("holiday fair");
        typed("festival");
        typed("title give hunter fair");
        typed("birthday darcy today");
        assertEquals(List.of("fair"), stage.honors.titles(hunter));
        assertTrue(stage.birthdays.today(darcy));
    }

    @Test
    void aBirthdayMovedToTodayGivesNoSecondCandle() throws CommandSyntaxException {
        stage.events.post(new ColonistDied(hunter));
        stage.citizens.remove(hunter);
        typed("holiday remembrance");
        assertTrue(typed("festival candle").contains("The candle is yours"));
        typed("birthday darcy today");
        assertTrue(typed("festival candle").contains("you have had your candle"));
        assertTrue(stage.birthdays.today(darcy));
    }

    private long birthdaysTold() {
        return stage.feed.recent(Stage.COLONY, 1).stream().filter(entry -> entry.kind().equals("birthday") && entry.citizens().contains(1)).count();
    }

    @Test
    void aBirthdayMovedToTodayIsToldAndCountedOnce() throws CommandSyntaxException {
        // Everyone is born in the first days of spring.
        stage.dice(0);
        typed("calendar set summer 4");
        int year = stage.calendar.year(Stage.COLONY, false)[3];
        int holidays = stage.calendar.year(Stage.COLONY, false)[4];
        assertEquals(0, birthdaysTold());
        for (int i = 0; i < 3; i++) {
            typed("birthday darcy today");
        }
        assertEquals(1, birthdaysTold());
        assertEquals(year + 1, stage.calendar.year(Stage.COLONY, false)[3]);
        assertEquals(holidays, stage.calendar.year(Stage.COLONY, false)[4]);
        assertTrue(stage.birthdays.mayGreet(darcy, stage.player.getUUID()));
        dispatcher.execute("hvdebug birthday darcy today", source(2));
        assertEquals(1, birthdaysTold(), "the same there");
    }

    /** Before anyone has been in the colony today its date is still yesterday's. */
    @Test
    void aBirthdayMovedToADayNotBegunComesWithIt() throws CommandSyntaxException {
        // Everyone is born in the first days of spring.
        stage.dice(0);
        typed("calendar set summer 4");
        stage.nextDay();
        assertTrue(stage.calendar.today(Stage.COLONY).isEmpty());
        String told = typed("birthday darcy today");
        assertTrue(told.contains("summer 5") && told.contains("hasn't begun"), told);
        typed("birthday darcy today");
        assertEquals(0, birthdaysTold());
        stage.calendar.next(stage.colony);
        assertTrue(stage.birthdays.today(darcy));
        assertEquals(1, birthdaysTold());
        assertEquals(1, stage.calendar.year(Stage.COLONY, false)[3]);
    }

    @Test
    void withoutACalendarThereIsNoBirthday() throws CommandSyntaxException {
        assertTrue(typed("birthday darcy today").contains("calendar hasn't begun"));
    }

    @Test
    void aNumberThatIsAPlayersNameChangesNoFriendship() throws CommandSyntaxException {
        ServerPlayer bond = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, 7);
        when(bond.getUUID()).thenReturn(id);
        when(bond.getGameProfile()).thenReturn(new GameProfile(id, "007"));
        var players = stage.server().getPlayerList();
        when(players.getPlayerByName("007")).thenReturn(bond);
        when(players.getPlayerByName("300")).thenReturn(bond);
        String both = refused("friendship 1 007");
        assertTrue(both.contains("friendship 1 @a[name=007,limit=1]") && both.contains("friendship 1 7 Alex"), both);
        assertTrue(refused("friendship \"Darcy Abbott\" 007").contains("friendship \"Darcy Abbott\" 7 Alex"));
        assertEquals(0, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertTrue(typed("friendship 1 7").contains("friendship 7"), "nobody is called 7");
        assertTrue(typed("friendship 1 9 007").startsWith("007: "), "said in full there is no doubt");
        assertEquals(9, stage.friendship.rapport(darcy, id));
        assertEquals(7, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertTrue(typed("friendship 1 300").startsWith("007: Darcy Abbott: friendship 9"), "no friendship is that high");
    }

    @Test
    void aFriendshipOutOfBoundsIsNoPlayersName() throws CommandSyntaxException {
        assertTrue(refused("friendship 1 300").contains("from -100 to 100"));
        assertTrue(refused("friendship 1 -101 Sam").contains("from -100 to 100"));
        assertEquals(0, stage.friendship.rapport(darcy, stage.player.getUUID()));
    }

    @Test
    void theRepliesAreInWords() throws CommandSyntaxException {
        stage.calendar.next(stage.colony);
        assertTrue(typed("holiday remembrance").contains("nobody has died in Blackwood"));
        assertTrue(typed("festival").startsWith("Blackwood: no holiday today"));
        typed("holiday fair");
        String fair = typed("festival");
        assertTrue(fair.startsWith("Blackwood: today's holiday is fair") && fair.contains("nobody is chosen"), fair);
        assertFalse(fair.contains("{") || fair.contains("@"), fair);
        typed("bond darcy hunter 45");
        typed("bond darcy cora -45");
        stage.afterlife.died(hunter, stage.now());
        stage.citizens.remove(hunter);
        assertTrue(typed("bonds darcy").contains("\n Hunter Casey, who died: 45"));
        // Somebody else gets the dead colonist's number, and MineColonies' undertaker may still bring them back.
        stage.newcomer(2, "Rowan Hale");
        stage.sweep();
        String bonds = typed("bonds darcy");
        assertTrue(bonds.contains("\n Hunter Casey, who died: 45") && !bonds.contains("#"), bonds);
        // Guests of the tavern have numbers below zero as well.
        ICitizenData guest = mock(ICitizenData.class);
        when(guest.getName()).thenReturn("Wandering Guest");
        when(stage.colony.getCitizenManager().getCivilian(intThat(id -> id < 0))).thenReturn(guest);
        assertEquals(bonds, typed("bonds darcy"));
        assertTrue(typed("grief darcy").contains("Darcy Abbott mourns Hunter Casey, 3 days left"));
        assertEquals("Cora mourns nobody", typed("grief cora"));
    }

    /** What goes to the server's log, and so to the other operators. */
    private List<String> logged(String command) throws CommandSyntaxException {
        var server = stage.server();
        when(server.getGameRules().getBoolean(GameRules.RULE_LOGADMINCOMMANDS)).thenReturn(true);
        clearInvocations(server);
        typed(command);
        var lines = ArgumentCaptor.forClass(Component.class);
        verify(server, atLeast(0)).sendSystemMessage(lines.capture());
        return lines.getAllValues().stream().map(Component::getString).toList();
    }

    @Test
    void theOtherOperatorsAndTheLogHearOfChangesOnly() throws CommandSyntaxException {
        // Everyone is born in the first days of spring.
        stage.dice(0);
        when(stage.awards.give(any(), any())).thenReturn(true);
        var pockets = stage.inventory(stage.player.getUUID());
        when(stage.player.getInventory()).thenReturn(pockets);
        for (String command : List.of("character darcy grumbler", "friendship darcy 45", "friendship darcy 45 Sam", "bond darcy hunter 45", "tastes darcy learn",
                "gifts reset darcy", "calendar set summer 4", "holiday fair", "birthday darcy today", "title give darcy fair", "title take darcy fair",
                "festival reset", "holiday gift_exchange", "festival box", "request give darcy hunt medium", "request close darcy", "book",
                "advancements give birthday", "chronicler hunter", "reload")) {
            assertEquals(1, logged(command).size(), command);
        }
        // The holidays above moved the date.
        typed("birthday darcy today");
        for (String command : List.of("", "help", "colonists", "character darcy", "friendship darcy", "friendship darcy Sam", "bond darcy hunter", "bonds darcy",
                "tastes darcy", "title", "memory darcy", "grief darcy", "village", "cohesion", "mood", "lonely", "needs", "feed", "calendar", "birthday darcy",
                "festival", "request", "advancements", "title take darcy fair", "birthday darcy today", "request close darcy", "festival candle",
                "chronicle", "chronicle 1", "chronicle past darcy", "chronicler", "chronicler hunter")) {
            assertEquals(List.of(), logged(command), command);
        }
    }

    @Test
    void theHelpTellsOfTheConsoleAndOfThingsHandedOut() throws CommandSyntaxException {
        assertTrue(typed("help").contains("execute as <player> run hearthvalley"));
        for (String command : List.of("request done <colonist>", "request close <colonist>")) {
            assertTrue(Help.LINES.stream().filter(line -> line.words().equals(command)).findFirst().orElseThrow().does().contains("keep"), command);
        }
    }

    @Test
    void theContentFilesAreReadAgain() throws CommandSyntaxException {
        assertEquals("Content files read again from config/hearthvalley/content", typed("reload"));
        assertEquals(1, reloads.get());
    }

    @Test
    void aLongReplyFitsAMessage() throws CommandSyntaxException {
        for (int i = 0; i < 500; i++) {
            stage.newcomer(100 + i, "\u0416".repeat(100) + " " + i);
        }
        String told = typed("colonists");
        int bytes = told.getBytes(StandardCharsets.UTF_8).length;
        assertTrue(bytes < MESSAGE, bytes + " bytes");
        assertTrue(told.contains("Hunter Casey") && told.matches("(?s).*\n and \\d+ more lines"), told.substring(told.length() - 200));
        assertTrue(typed("help").getBytes(StandardCharsets.UTF_8).length < MESSAGE);
    }
}
