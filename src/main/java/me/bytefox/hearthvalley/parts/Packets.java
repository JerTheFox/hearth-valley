package me.bytefox.hearthvalley.parts;

import java.util.function.BiConsumer;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.client.ColonistSpeechClient;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.network.BookSeen;
import me.bytefox.hearthvalley.network.ColonistSpeech;
import me.bytefox.hearthvalley.network.HolidayRequest;
import me.bytefox.hearthvalley.network.LetterAction;
import me.bytefox.hearthvalley.network.MayorBookContents;
import me.bytefox.hearthvalley.network.NeedsAside;
import me.bytefox.hearthvalley.network.NeedsBack;
import me.bytefox.hearthvalley.network.RequestAnswer;
import me.bytefox.hearthvalley.network.RequestReply;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import me.bytefox.hearthvalley.network.TalkMenuState;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.RequestTalk;
import me.bytefox.hearthvalley.requests.window.RequestInteraction;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;

/** The mod's packets, and who answers them. */
public final class Packets {
    /** Raise it on any change to a packet, or to what a client must know to show it: one of another version can't join. */
    private static final String VERSION = "15";

    private final Parts parts;
    private final TalkMenuHooks menu;

    public Packets(Parts parts, TalkMenuHooks menu) {
        this.parts = parts;
        this.menu = menu;
    }

    public void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(VERSION);
        registrar.playToClient(TalkMenuState.TYPE, TalkMenuState.STREAM_CODEC, (state, context) -> TalkMenuScreen.apply(state));
        registrar.playToServer(TalkMenuOpen.TYPE, TalkMenuOpen.STREAM_CODEC, menu::open);
        registrar.playToServer(TalkMenuClose.TYPE, TalkMenuClose.STREAM_CODEC, menu::close);
        registrar.playToServer(BookSeen.TYPE, BookSeen.STREAM_CODEC, fromPlayer(this::seen));
        registrar.playToServer(HolidayRequest.TYPE, HolidayRequest.STREAM_CODEC, fromPlayer((request, player) ->
                parts.feasts.pages.ask(colony(player, request.colonyId()), player, request.what())));
        // Who may is for Needs to say: the player's place in the colony, and only what they were shown.
        registrar.playToServer(NeedsAside.TYPE, NeedsAside.STREAM_CODEC, fromPlayer((aside, player) ->
                parts.care.needs.aside(player, colony(player, aside.colonyId()), aside.needs())));
        registrar.playToServer(NeedsBack.TYPE, NeedsBack.STREAM_CODEC, fromPlayer((back, player) ->
                parts.care.needs.back(player, colony(player, back.colonyId()))));
        registrar.playToServer(LetterAction.TYPE, LetterAction.STREAM_CODEC, fromPlayer(this::letter));
        registrar.playToServer(TalkMenuChoice.TYPE, TalkMenuChoice.STREAM_CODEC, menu::choose);
        registrar.playToClient(MayorBookContents.TYPE, MayorBookContents.STREAM_CODEC, (contents, context) -> MayorBookScreen.apply(contents));
        registrar.playToServer(RequestAnswer.TYPE, RequestAnswer.STREAM_CODEC, fromPlayer(this::answered));
        registrar.playToClient(RequestReply.TYPE, RequestReply.STREAM_CODEC, (reply, context) -> RequestInteraction.apply(reply));
        registrar.playToClient(ColonistSpeech.TYPE, ColonistSpeech.STREAM_CODEC, (speech, context) -> ColonistSpeechClient.apply(speech));
    }

    /** On the server's thread, with the player who sent it. */
    private static <T extends CustomPacketPayload> IPayloadHandler<T> fromPlayer(BiConsumer<T, ServerPlayer> work) {
        return (packet, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                work.accept(packet, player);
            }
        });
    }

    /** The colony the player's open book is of, if it has this number and is loaded; or null. */
    private IColony colony(ServerPlayer player, int id) {
        return Citizens.colony(parts.books.open.colony(player, id));
    }

    /** Only a colonist of a colony the player has a place in, and only what the book could show. */
    private void seen(BookSeen seen, ServerPlayer player) {
        IColony colony = colony(player, seen.colonyId());
        var citizen = colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER ? null
                : colony.getCitizenManager().getCivilian(seen.citizenId());
        if (citizen != null) {
            parts.books.news.seen(citizen, player.getUUID(), seen.what());
        }
    }

    /** Who may is for {@link RequestTalk} to say. The window stays as it is when it only told that it is open. */
    private void answered(RequestAnswer answer, ServerPlayer player) {
        RequestTalk.Reply reply = parts.requests.talk.answer(player, answer.request(), answer.citizen(), answer.answer());
        if (answer.answer() != Answer.SHOWN) {
            PacketDistributor.sendToPlayer(player, new RequestReply(reply.request(), reply.words(), reply.answers()));
        }
    }

    /** Only the player's own letters: the service looks among theirs. */
    private void letter(LetterAction action, ServerPlayer player) {
        switch (action.what()) {
            case LetterAction.TAKE -> parts.books.letters.take(player, action.id());
            case LetterAction.CLEAR -> parts.books.letters.clearRead(player.getUUID(), parts.books.open.colony(player, action.id()));
            default -> parts.books.letters.read(player.getUUID(), action.id());
        }
    }
}
