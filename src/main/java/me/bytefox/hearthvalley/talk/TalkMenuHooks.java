package me.bytefox.hearthvalley.talk;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColonyManager;
import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.api.ColonistVoice;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import me.bytefox.hearthvalley.network.TalkMenuState;
import me.bytefox.hearthvalley.voice.Pacer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The talk menu on the server: the client asks to open it ({@link TalkMenuOpen}, by the click the player's settings
 * say), choices come back as {@link TalkMenuChoice}, answers go out as {@link TalkMenuState}.
 */
public final class TalkMenuHooks {
    /** The menu's answer comes after a second of dots: one full wave of them. */
    private static final long ANSWER_TICKS = 20;

    private final TalkMenu menu;
    private final ColonistVoice voice;
    private final Pacer pacer;
    private final TalkHold holds = new TalkHold();

    private TalkMenuHooks(TalkMenu menu, ColonistVoice voice, Pacer pacer) {
        this.menu = menu;
        this.voice = voice;
        this.pacer = pacer;
    }

    public static TalkMenuHooks create(TalkMenu menu, ColonistVoice voice, Pacer pacer) {
        return new TalkMenuHooks(menu, voice, pacer);
    }

    /** The player clicked a colonist the way that opens the talk menu, on the server thread. */
    public void open(TalkMenuOpen request, IPayloadContext context) {
        ICitizenData citizen = within(context, request.colonyId(), request.citizenId());
        if (citizen != null && Colonies.hostile((ServerPlayer) context.player(), citizen.getColony())) {
            context.player().displayClientMessage(Component.translatable("hearthvalley.menu.enemy"), true);
        } else if (citizen != null) {
            try {
                send((ServerPlayer) context.player(), citizen, menu.open((ServerPlayer) context.player(), citizen), true);
            } catch (RuntimeException | LinkageError e) {
                HearthValley.LOGGER.warn("Couldn't open the talk menu with {}", citizen.getName(), e);
            }
        }
    }

    /** Opens the talk menu with the colonist wherever they are (a debug command). */
    public void openFor(ServerPlayer player, ICitizenData citizen) {
        send(player, citizen, menu.open(player, citizen), true);
    }

    /** A choice from a player's menu, on the server thread. */
    public void choose(TalkMenuChoice choice, IPayloadContext context) {
        ICitizenData citizen = near(context, choice.colonyId(), choice.citizenId());
        if (citizen == null) {
            return;
        }
        ServerPlayer player = (ServerPlayer) context.player();
        if (choice.option().equals("think") && menu.options(citizen, player.getUUID()).contains("think")) {
            // Who to ask about: the neighbours as choices, and a way back (the client keeps the menu it had).
            List<String> neighbours = new ArrayList<>(menu.neighbours(citizen));
            neighbours.add("back");
            state(player, citizen, Component.translatable("hearthvalley.menu.think.who"), false, false, neighbours);
            return;
        }
        List<String> choices = menu.choices(citizen, player.getUUID(), choice.option());
        if (!choices.isEmpty()) {
            List<String> shown = new ArrayList<>(choices);
            shown.add("back");
            state(player, citizen, Component.translatable("hearthvalley.menu." + choice.option().split(":", 2)[0] + ".who"), false, false, shown);
            return;
        }
        if (choice.option().equals("gift") && menu.options(citizen, player.getUUID()).contains("gift")) {
            me.bytefox.hearthvalley.gifts.GiftMenu.open(player, citizen);
            return;
        }
        TalkMenu.Answer answer = menu.answer(player, citizen, choice.option());
        if (!answer.occasion().isEmpty()) {
            send(player, citizen, answer, false);
        } else if (HolidayActivities.choice(choice.option()) != null) {
            // It was there when the menu opened: the menu shows what there is now.
            state(player, citizen, Component.translatable("hearthvalley.menu.late"), false, false);
        }
    }

    /** The player closed the menu: the colonist may go back to work. */
    public void close(TalkMenuClose request, IPayloadContext context) {
        // The gift window took the talk menu's place: the colonist waits until it closes too.
        if (me.bytefox.hearthvalley.gifts.GiftMenu.openFor(context.player(), request.colonyId(), request.citizenId())) {
            return;
        }
        holds.release(context.player().getUUID(), new ColonyKey(request.colonyId(), context.player().level().dimension()), request.citizenId());
    }

    /** The gift window closed: the colonist goes about their day. */
    public void giftClosed(ServerPlayer player) {
        holds.release(player.getUUID());
    }

    /**
     * Every server tick: a colonist with the menu open stays where they are, facing the player, until the player
     * closes it, walks off or leaves the game, or somebody hits the colonist.
     */
    public void tick(net.minecraft.server.MinecraftServer server) {
        holds.active(server.getTickCount()).forEach((uuid, hold) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null) {
                holds.release(uuid);
                return;
            }
            var colony = hold.colony().dimension().equals(player.level().dimension())
                    ? IColonyManager.getInstance().getColonyByDimension(hold.colony().id(), player.level().dimension()) : null;
            ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(hold.citizen());
            var body = citizen == null ? null : citizen.getEntity().orElse(null);
            if (body == null || !TalkClick.inReach(body.distanceTo(player), false) || TalkHold.hit(body)) {
                holds.letGo(uuid);
                return;
            }
            body.getNavigation().stop();
            body.getLookControl().setLookAt(player, 30, 30);
        });
    }

    /** Whether the player has the talk menu open: it covers what happens in the world. */
    public boolean talking(java.util.UUID player) {
        return holds.holding(player);
    }

    public void clear() {
        holds.clear();
    }

    /** The colonist, if they talk to this player at all and the player stands {@link #within} reach. */
    private ICitizenData near(IPayloadContext context, int colonyId, int citizenId) {
        ICitizenData citizen = within(context, colonyId, citizenId);
        return citizen != null && Colonies.hostile((ServerPlayer) context.player(), citizen.getColony()) ? null : citizen;
    }

    /** The colonist, if the player stands within reach: closer to start a talk than to go on with the one they have. */
    private ICitizenData within(IPayloadContext context, int colonyId, int citizenId) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return null;
        }
        var colony = IColonyManager.getInstance().getColonyByDimension(colonyId, player.level().dimension());
        ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(citizenId);
        boolean talking = holds.talking(player.getUUID(), new ColonyKey(colonyId, player.level().dimension()), citizenId);
        boolean near = citizen != null && citizen.getEntity().map(body -> TalkClick.inReach(body.distanceTo(player), talking)).orElse(false);
        if (!near) {
            HearthValley.LOGGER.debug("Talk menu: {} asked for colonist {} of colony {}, not within reach ({})", player.getGameProfile().getName(),
                    citizenId, colonyId, citizen == null ? "no such colonist"
                            : citizen.getEntity().map(body -> "%.1f blocks away".formatted(body.distanceTo(player))).orElse("not loaded"));
        }
        return near ? citizen : null;
    }

    /**
     * Dots in the menu for a second, then the answer: the player chose to talk and reads at their own pace, so
     * only a hint of the colonist answering, not the typing pause of a bubble. By then they may have walked off, or
     * the player has closed the menu: the answer holds nobody anew.
     */
    private void send(ServerPlayer player, ICitizenData citizen, TalkMenu.Answer answer, boolean open) {
        Component line = TalkMenu.said(voice, citizen, player.getUUID(), answer);
        state(player, citizen, Component.empty(), open, true);
        int colonyId = citizen.getColony().getID();
        int citizenId = citizen.getId();
        answer.telling().begins();
        pacer.after(ANSWER_TICKS, () -> {
            boolean seen = false;
            try {
                var colony = IColonyManager.getInstance().getColonyByDimension(colonyId, player.level().dimension());
                ICitizenData still = colony == null ? null : colony.getCitizenManager().getCivilian(citizenId);
                if (still != null && !player.hasDisconnected()) {
                    show(player, still, line, false, false, menu.options(still, player.getUUID()), holds.holding(player.getUUID(), ColonyKey.of(colony), citizenId));
                    // A menu closed meanwhile shows nothing.
                    seen = holds.talking(player.getUUID(), ColonyKey.of(colony), citizenId);
                }
            } finally {
                answer.telling().ended(seen);
            }
        });
    }

    private void state(ServerPlayer player, ICitizenData citizen, Component line, boolean open, boolean typing) {
        state(player, citizen, line, open, typing, menu.options(citizen, player.getUUID()));
    }

    private void state(ServerPlayer player, ICitizenData citizen, Component line, boolean open, boolean typing, List<String> options) {
        show(player, citizen, line, open, typing, options, true);
    }

    private void show(ServerPlayer player, ICitizenData citizen, Component line, boolean open, boolean typing, List<String> options, boolean hold) {
        if (hold) {
            // The colonist stops and turns to the player, and stays so while the menu is open (see tick).
            holds.hold(player.getUUID(), ColonyKey.of(citizen.getColony()), citizen.getId(), player.server.getTickCount());
            citizen.getEntity().ifPresent(body -> {
                body.getNavigation().stop();
                body.getLookControl().setLookAt(player, 30, 30);
            });
        }
        String jobKey = citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getTranslationKey();
        PacketDistributor.sendToPlayer(player, new TalkMenuState(citizen.getColony().getID(), citizen.getId(), citizen.getName(),
                jobKey, line, open, options, menu.halfHearts(citizen, player.getUUID()), typing, menu.titles(citizen)));
    }
}
