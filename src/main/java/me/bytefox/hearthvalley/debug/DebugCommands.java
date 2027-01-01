package me.bytefox.hearthvalley.debug;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.admin.AdminCommands;
import me.bytefox.hearthvalley.admin.CalendarCommands;
import me.bytefox.hearthvalley.admin.ColonistCommands;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.admin.PlayerCommands;
import me.bytefox.hearthvalley.admin.Systems;
import me.bytefox.hearthvalley.admin.VillageCommands;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /hvdebug}: all that {@link AdminCommands} does, and besides it what only trying the mod out needs: the dice and
 * the waiting skipped, a day passed, the player hurt. The jar to publish goes without this package. Permission level 2
 * and up, as there.
 */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class DebugCommands {
    private DebugCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        HearthValley.Running running = HearthValley.running();
        register(event.getDispatcher(), Systems.of(running), running.menu());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Systems systems, TalkMenuHooks menu) {
        Parts parts = systems.parts();
        Debug debug = new Debug(parts.talks.talk);
        // A word both have goes on in either way: what is added here joins what is there already.
        dispatcher.register(AdminCommands.root("hvdebug", systems)
                .then(Commands.literal("friendship")
                        .then(Commands.literal("newday").executes(context -> {
                            parts.people.friendship.newDay();
                            return CommandKit.reply(context, "A new day: friendships without contact cool a step");
                        })))
                .then(Commands.literal("occasions").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    java.util.UUID player = context.getSource().getPlayerOrException().getUUID();
                    return CommandKit.reply(context, "%s: thank for %s, thanks count in %s days", citizen.getName(),
                            parts.people.occasions.all(citizen, player), parts.people.friendship.thanksIn(citizen, player));
                }).then(Commands.argument("kind", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                me.bytefox.hearthvalley.friendship.Occasions.KINDS, builder)).executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    java.util.UUID player = context.getSource().getPlayerOrException().getUUID();
                    String kind = StringArgumentType.getString(context, "kind");
                    if (!me.bytefox.hearthvalley.friendship.Occasions.KINDS.contains(kind)) {
                        return CommandKit.reply(context, "Occasions: %s", me.bytefox.hearthvalley.friendship.Occasions.KINDS);
                    }
                    if (kind.equals(me.bytefox.hearthvalley.friendship.Occasions.HELP)) {
                        parts.people.occasions.helped(citizen, player);
                    } else {
                        parts.people.occasions.happened(citizen, kind);
                    }
                    return CommandKit.reply(context, "%s: %s", citizen.getName(), parts.people.occasions.all(citizen, player));
                }))))
                .then(Commands.literal("learn").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    return parts.people.gifts.tellLike(citizen, player.getUUID())
                            .map(told -> CommandKit.reply(context, "%s told: %s, %s", citizen.getName(), told.item().getHoverName().getString(),
                                    told.taste().name().toLowerCase(java.util.Locale.ROOT)))
                            .orElseGet(() -> CommandKit.reply(context, "%s has nothing more to tell", citizen.getName()));
                }).then(Commands.literal("all").executes(context -> {
                    return ColonistCommands.learn(context, systems, context.getSource().getPlayerOrException());
                }))))
                .then(Commands.literal("say").then(CommandKit.who()
                        .then(Commands.argument("occasion", StringArgumentType.word()).executes(context -> {
                            ICitizenData citizen = CommandKit.citizen(context);
                            String occasion = StringArgumentType.getString(context, "occasion");
                            parts.voices.speech.say(citizen, context.getSource().getPlayerOrException().getUUID(), occasion);
                            return CommandKit.reply(context, "%s says a line for %s, if there is one", citizen.getName(), occasion);
                        }))))
                .then(Commands.literal("bark").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    parts.talks.barks.remarkNow(citizen, context.getSource().getPlayerOrException());
                    return CommandKit.reply(context, "%s says something in passing", citizen.getName());
                })))
                .then(Commands.literal("catchphrase").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    boolean said = parts.talks.barks.catchphraseNow(citizen, context.getSource().getPlayerOrException());
                    return CommandKit.reply(context, said ? "%s says a catchphrase" : "No catchphrase fits for %s now (or all wait their week)",
                            citizen.getName());
                })))
                .then(Commands.literal("menu").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    menu.openFor(context.getSource().getPlayerOrException(), citizen);
                    return 1;
                })))
                .then(Commands.literal("talk").then(CommandKit.who().executes(context -> {
                            ICitizenData citizen = CommandKit.citizen(context);
                            return CommandKit.reply(context, "To %s you can say:\n %s", citizen.getName(),
                                    String.join("\n ", debug.options(citizen, context.getSource().getPlayerOrException().getUUID())));
                        }).then(Commands.argument("option", StringArgumentType.greedyString()).executes(context -> {
                            ICitizenData citizen = CommandKit.citizen(context);
                            String option = StringArgumentType.getString(context, "option");
                            return CommandKit.reply(context, "%s: %s", citizen.getName(), debug.say(context.getSource().getPlayerOrException(), citizen, option)
                                    .orElse("can't be told that now, or it opens a window or a choice"));
                        }))))
                .then(Commands.literal("letters").executes(context -> {
                    List<String> letters = parts.books.letters.state(context.getSource().getPlayerOrException().getUUID());
                    return CommandKit.reply(context, "%s letters%s", letters.size(), letters.isEmpty() ? "" : ":\n " + String.join("\n ", letters));
                }))
                .then(Commands.literal("book")
                        .then(Commands.literal("give").executes(context -> {
                            return PlayerCommands.book(context, context.getSource().getPlayerOrException());
                        }))
                        .then(Commands.literal("handover").executes(context -> {
                            parts.care.handover.forget(context.getSource().getPlayerOrException().getUUID());
                            return CommandKit.reply(context, "A colonist will hand you the book again");
                        })))
                .then(Commands.literal("drift").executes(context -> {
                    parts.village.bonds.newDay();
                    return CommandKit.reply(context, "A day of colonists drifting closer or apart");
                }))
                .then(Commands.literal("airtime").executes(context -> CommandKit.reply(context, "Airtime %s", parts.voices.speech.airtime()))
                        .then(Commands.literal("reset").executes(context -> {
                            parts.voices.speech.clear();
                            return CommandKit.reply(context, "Airtime reset: every colonist free, every player may hear remarks");
                        })))
                .then(Commands.literal("mood")
                        .then(Commands.literal("raise").then(Commands.argument("occasion", StringArgumentType.word()).executes(context -> {
                            var colony = CommandKit.colony(context);
                            parts.village.moods.raise(colony, StringArgumentType.getString(context, "occasion"), List.of("Debug"), java.util.Set.of());
                            return VillageCommands.mood(context, parts);
                        }))))
                .then(Commands.literal("research").then(Commands.literal("tree").executes(context -> researchTree(context, parts)))
                        .then(Commands.literal("finish").then(Commands.argument("node", StringArgumentType.word()).executes(context -> {
                            var colony = CommandKit.colony(context);
                            String node = StringArgumentType.getString(context, "node");
                            var global = com.minecolonies.api.research.IGlobalResearchTree.getInstance().getResearch(Research.BRANCH, Research.node(node));
                            if (global == null) {
                                return CommandKit.reply(context, "No %s in MineColonies' research tree", Research.node(node));
                            }
                            var tree = colony.getResearchManager().getResearchTree();
                            if (tree.getResearch(Research.BRANCH, Research.node(node)) == null) {
                                global.startResearch(tree);
                            }
                            tree.finishResearch(Research.node(node));
                            global.getEffects().forEach(effect -> colony.getResearchManager().getResearchEffects().applyEffect(effect));
                            colony.getResearchManager().markDirty();
                            return CommandKit.reply(context, "%s: research %s finished, complete %s", colony.getName(), node, tree.isComplete(Research.node(node)));
                        }))))
                .then(Commands.literal("research").then(Commands.argument("effect", StringArgumentType.word())
                        .then(Commands.argument("level", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-1, 5)).executes(context -> {
                            var colony = CommandKit.colony(context);
                            String effect = StringArgumentType.getString(context, "effect");
                            parts.village.research.set(colony, effect, com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "level"));
                            return CommandKit.reply(context, "%s: research %s at %s", colony.getName(), effect, parts.village.research.level(colony, effect));
                        }))))
                .then(Commands.literal("bonus").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    var colony = citizen.getColony();
                    var effect = parts.talks.life.effect(colony);
                    var own = parts.talks.life.colonist(citizen, effect);
                    String speed = citizen.getEntity().map(body -> String.format(java.util.Locale.ROOT, "%.4f",
                            body.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED))).orElse("not loaded");
                    return CommandKit.reply(context, "Colony life for %s: colony %s, theirs %s, top step locked %s; walking speed now %s",
                            citizen.getName(), effect, own, !parts.talks.life.steps(colony).open(), speed);
                })))
                .then(Commands.literal("grief").then(CommandKit.who().then(Commands.literal("start").executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    parts.village.grief.mourn(citizen, citizen, Grief.FAMILY_DAYS);
                    return CommandKit.reply(context, "%s grieves now, for %s days", citizen.getName(), Grief.FAMILY_DAYS);
                }))))
                .then(Commands.literal("grow").then(Commands.literal("first").executes(context -> growFirst(context, parts)))
                        .then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    if (!citizen.isChild()) {
                        return CommandKit.reply(context, "%s is grown already", citizen.getName());
                    }
                    parts.talks.growing.check(citizen.getColony());
                    citizen.setIsChild(false);
                    parts.talks.growing.check(citizen.getColony());
                    return CommandKit.reply(context, "%s has grown up", citizen.getName());
                })))
                .then(Commands.literal("care").executes(context -> CommandKit.reply(context, "%s",
                                parts.care.care.status(context.getSource().getPlayerOrException())))
                        .then(Commands.literal("reset").executes(context -> {
                            parts.care.care.reset();
                            return CommandKit.reply(context, "Care waits forgotten");
                        }))
                        .then(Commands.literal("hurt").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            parts.care.care.reset();
                            player.setHealth(player.getMaxHealth() * 0.3f);
                            return CommandKit.reply(context, "Down to %.1f health, waits forgotten: a friend within reach should help in a second",
                                    player.getHealth());
                        }))
                        .then(Commands.literal("fight").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            parts.care.care.reset();
                            parts.care.care.fought(player);
                            return CommandKit.reply(context, "A fight just over, waits forgotten: a friend you come up to should give an effect in a while");
                        }))
                        .then(Commands.literal("bandage").then(CommandKit.who().executes(context -> care(context, parts.care.care::bandage))))
                        .then(Commands.literal("boost").then(CommandKit.who().executes(context -> care(context, parts.care.care::boost))))
                        .then(Commands.literal("cheer").then(CommandKit.who().executes(context -> care(context, parts.care.cheer::now))))
                        .then(Commands.literal("guards").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            List<String> guards = parts.care.care.defenders(player).stream().map(ICitizenData::getName).toList();
                            return CommandKit.reply(context, "Friend-guards who would step in: %s", guards.isEmpty() ? "none" : String.join(", ", guards));
                        }))
                        .then(CommandKit.who().executes(context -> {
                            ICitizenData citizen = CommandKit.citizen(context);
                            String kind = parts.care.care.help(context.getSource().getPlayerOrException(), citizen);
                            return CommandKit.reply(context, "%s helped: %s", citizen.getName(), kind);
                        })))
                .then(Commands.literal("calendar")
                        .then(Commands.literal("next").executes(context -> {
                            var colony = CommandKit.colony(context);
                            parts.feasts.calendar.next(colony);
                            return CalendarCommands.calendar(context, parts);
                        })))
                .then(Commands.literal("birthday").then(CommandKit.who()
                        .then(Commands.literal("learn").executes(context -> {
                            parts.feasts.birthdays.learn(CommandKit.citizen(context), context.getSource().getPlayerOrException().getUUID());
                            return CalendarCommands.birthday(context, parts);
                        }))))
                .then(Commands.literal("festival").executes(context -> festival(context, parts))
                        .then(Commands.literal("visit").executes(context -> {
                            var player = context.getSource().getPlayerOrException();
                            return CommandKit.reply(context, "%s", parts.feasts.activities.visits().now(CommandKit.colony(context), player.blockPosition(),
                                    player.server.getTickCount()).orElse("No candle here, nobody close to them can come, or someone is at it already"));
                        }))
                        .then(Commands.literal("unwrap").executes(context -> CommandKit.reply(context, parts.feasts.activities.exchange().unwrap(CommandKit.colony(context),
                                context.getSource().getPlayerOrException().getUUID()) ? "The present is being opened" : "No present of yours is hidden")))
                        .then(Commands.literal("evening").executes(context -> CommandKit.reply(context, parts.feasts.evenings.now(CommandKit.colony(context))
                                ? "The evening has come" : "No holiday today, or its evening has been"))))
                .then(Commands.literal("giftbox").executes(DebugCommands::giftBox))
                .then(Commands.literal("needs")
                        .then(Commands.literal("snooze").then(Commands.argument("id", StringArgumentType.greedyString()).executes(context -> {
                            String id = StringArgumentType.getString(context, "id");
                            boolean put = parts.care.needs.snooze(CommandKit.colony(context),
                                    context.getSource().getPlayerOrException().getUUID(), id);
                            return CommandKit.reply(context, put ? "Put aside for a day: %s" : "Not among the needs last shown: %s", id);
                        })))
                        .then(Commands.literal("back").executes(context -> CommandKit.reply(context, "What you put aside is back: %s",
                                parts.care.needs.back(CommandKit.colony(context), context.getSource().getPlayerOrException().getUUID()))))
                        .then(Commands.literal("note").executes(context -> {
                            parts.care.needs.newDay();
                            return CommandKit.reply(context, "Open requests noted, as on a new day");
                        })))
                .then(Commands.literal("letter").then(CommandKit.who().executes(context -> letter(context, parts, "common"))
                        .then(Commands.argument("tier", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        tiers(parts), builder))
                                .executes(context -> letter(context, parts, StringArgumentType.getString(context, "tier"))))))
                .then(Commands.literal("presents").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    return CommandKit.reply(context, "%s: %s", citizen.getName(), String.join("\n ",
                            parts.books.letters.presentsOf(citizen, context.getSource().getPlayerOrException().getUUID())));
                })))
                .then(Commands.literal("bell").executes(context -> {
                    // The morning's own line and bell: today's holiday, or the next one the colony keeps.
                    var holiday = parts.feasts.morning.bell(CommandKit.colony(context));
                    return holiday.isEmpty() ? CommandKit.reply(context, "No holiday ahead: the calendar hasn't started or calendar.json has none")
                            : CommandKit.reply(context, "The bell rings for %s", holiday.get());
                }))
                .then(Commands.literal("village")
                        .then(Commands.literal("day").executes(context -> {
                            parts.books.village.newDay();
                            return CommandKit.reply(context, "Cohesion noted as the start of the day: the trend counts from now");
                        })))
                .then(Commands.literal("lonely")
                        .then(Commands.literal("day").executes(context -> {
                            parts.village.loneliness.newDay();
                            return CommandKit.reply(context, "A daily look for who became lonely");
                        })))
                .then(Commands.literal("feed")
                        .then(Commands.literal("add").then(Commands.argument("kind", StringArgumentType.word())
                                .then(CommandKit.who().executes(context -> {
                                    ICitizenData citizen = CommandKit.citizen(context);
                                    String kind = StringArgumentType.getString(context, "kind");
                                    parts.village.feed.add(ColonyKey.of(citizen.getColony()), kind, List.of(citizen), List.of());
                                    return CommandKit.reply(context, "Into the feed: %s, %s", kind, citizen.getName());
                                })))))
                .then(RequestSteps.make(parts))
                .then(MemoryCommands.make(parts.requests.memory))
                .then(ChronicleCommands.make(parts))
                .then(RecollectionCommands.make(parts))
                .then(AdvancementCommands.make(parts.advancements.achievements)));
    }

    /** How the last holiday stands as it is saved, and with every activity's own state. */
    private static int festival(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        var player = context.getSource().getPlayerOrException().getUUID();
        StringBuilder out = new StringBuilder(parts.feasts.calendar.festivalState(colony));
        parts.feasts.activities.all().stream().map(activity -> activity.state(colony, player)).filter(state -> !state.isEmpty())
                .forEach(state -> out.append("; ").append(state));
        String visits = parts.feasts.activities.visits().state(colony);
        return CommandKit.reply(context, "%s", visits.isEmpty() ? out : out.append("; ").append(visits));
    }

    private static int researchTree(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        var global = com.minecolonies.api.research.IGlobalResearchTree.getInstance();
        StringBuilder out = new StringBuilder("Research branch ").append(Research.BRANCH).append(global.getBranches().contains(Research.BRANCH) ? " is" : " is NOT")
                .append(" in MineColonies' tree:");
        for (String node : List.of("get_togethers", "village_news", "strong_community", "strong_community2")) {
            out.append("\n ").append(node).append(global.hasResearch(Research.BRANCH, Research.node(node)) ? " yes" : " MISSING");
        }
        List<IColony> colonies = CommandKit.colonies(context.getSource().getPlayerOrException());
        if (!colonies.isEmpty()) {
            for (String effect : List.of(Research.GET_TOGETHERS, Research.VILLAGE_NEWS, Research.STRONG_COMMUNITY)) {
                out.append("\n ").append(effect).append(" at ").append(parts.village.research.level(colonies.getFirst(), effect));
            }
        }
        return CommandKit.reply(context, "%s", out.toString());
    }

    /**
     * The whole way of a child growing up, on the real colony: the first child becomes the player's friend, grows up, and
     * the player talks to them twice. The same id, the friendship kept, an old friend's greeting once, the voice of
     * their character.
     */
    private static int growFirst(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        var colony = CommandKit.colony(context);
        ICitizenData kid = colony.getCitizenManager().getCitizens().stream().filter(ICitizenData::isChild)
                .findFirst().orElse(null);
        if (kid == null) {
            return CommandKit.reply(context, "No child in your colony");
        }
        int id = kid.getId();
        parts.people.friendship.change(kid, player.getUUID(), 25 - parts.people.friendship.rapport(kid, player.getUUID()));
        parts.talks.growing.check(colony);
        kid.setIsChild(false);
        parts.talks.growing.check(colony);
        ICitizenData grown = colony.getCitizenManager().getCivilian(id);
        String first = parts.talks.talk.open(player, grown).occasion();
        String second = parts.talks.talk.open(player, grown).occasion();
        return CommandKit.reply(context, "Grown up: %s, id %s then %s, child %s, rapport %s, voice %s; first talk %s, then %s", grown.getName(), id,
                grown.getId(), grown.isChild(), parts.people.friendship.rapport(grown, player.getUUID()),
                parts.people.personalities.archetype(grown).id(), first, second);
    }

    private static int care(CommandContext<CommandSourceStack> context,
                            java.util.function.BiPredicate<ServerPlayer, ICitizenData> help) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        return CommandKit.reply(context, help.test(context.getSource().getPlayerOrException(), citizen) ? "%s did it" : "%s has nothing to give now",
                citizen.getName());
    }

    private static int letter(CommandContext<CommandSourceStack> context, Parts parts, String tier) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        java.util.UUID player = context.getSource().getPlayerOrException().getUUID();
        if (!tiers(parts).contains(tier)) {
            return CommandKit.reply(context, "Letters: %s", tiers(parts));
        }
        if (!parts.books.letters.writeNow(citizen, player, tier)) {
            return CommandKit.reply(context, "%s can't write yet: the colony's calendar hasn't begun", citizen.getName());
        }
        var present = parts.books.letters.present(parts.books.letters.of(player).get(0));
        return CommandKit.reply(context, "%s wrote to you (%s): %s", citizen.getName(), tier,
                present.isEmpty() ? "no present" : present.getHoverName().getString() + " x" + present.getCount());
    }

    /** What a letter can be sent with by hand: the presents' tiers, each holiday's and each event's. */
    private static List<String> tiers(Parts parts) {
        List<String> tiers = new java.util.ArrayList<>(me.bytefox.hearthvalley.letters.Letters.TIERS);
        parts.feasts.calendar.table().holidays().stream().filter(me.bytefox.hearthvalley.calendar.Holiday::festive)
                .forEach(holiday -> tiers.add(me.bytefox.hearthvalley.letters.Letters.HOLIDAY + holiday.id()));
        me.bytefox.hearthvalley.friendship.Occasions.KINDS.stream().filter(kind -> !kind.equals(me.bytefox.hearthvalley.friendship.Occasions.FAIR))
                .forEach(kind -> tiers.add(me.bytefox.hearthvalley.letters.Letters.EVENT + kind));
        return tiers;
    }

    /** An empty gift box for any day, and what is in the one looked at. */
    private static int giftBox(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (player.pick(player.blockInteractionRange(), 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof me.bytefox.hearthvalley.box.PresentBoxEntity box) {
            return CommandKit.reply(context, box.present().isEmpty() ? "This box is empty" : "In this box: %s, put there by %s", box.present().getHoverName().getString(), box.giver());
        }
        me.bytefox.hearthvalley.HandOver.give(player, new net.minecraft.world.item.ItemStack(me.bytefox.hearthvalley.box.PresentBoxBlock.ITEM.get()));
        return CommandKit.reply(context, "A gift box is yours; look at one and say it again to see what is in it");
    }
}
