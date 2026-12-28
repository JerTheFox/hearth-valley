package me.bytefox.hearthvalley.requests.window;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.ldtteam.blockui.Alignment;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ButtonHandler;
import com.ldtteam.blockui.controls.ButtonImage;
import com.ldtteam.blockui.controls.ItemIcon;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizen;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.interactionhandling.IChatPriority;
import com.minecolonies.api.colony.interactionhandling.IInteractionResponseHandler;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.colony.interactionhandling.ServerCitizenInteraction;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.network.RequestAnswer;
import me.bytefox.hearthvalley.network.RequestReply;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.WindowEntry;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A colonist's requests in MineColonies' own window, with the quests' mark over the head. A colonist has one of these at
 * most, whatever they ask for: it keeps nothing on the server, but writes what there is to see each time MineColonies sends
 * or saves the colonist. On the player's side it shows the {@link WindowEntry} that is theirs; answers go in a message of
 * ours, as MineColonies' takes none from a friend of the colony.
 */
public final class RequestInteraction extends ServerCitizenInteraction {
    static final String TYPE = "hearthvalley_request";
    /** Never shown: MineColonies finds the interaction by it, so it is the same whatever the colonist says. */
    static final Component ID = Component.literal("hearthvalley:request");
    private static final String ENTRIES = "entries";

    /** What there is to see of a colonist's requests, on the server. */
    static Function<ICitizenData, List<WindowEntry>> source = citizen -> List.of();
    /** Who looks, on the player's side. */
    private static Supplier<UUID> viewer = () -> null;
    /** Hears that a window with a request closes, on the player's side. */
    private static Consumer<ICitizenDataView> closing = citizen -> { };
    /** The one in the open window, on the player's side. */
    private static RequestInteraction shown;

    /** Whose it is, as either side knows them. */
    private final ICitizen citizen;
    /** What came from the server, on the player's side. */
    private List<WindowEntry> entries = List.of();
    private BOWindow window;
    /** What the server said to the last answer; null before it. */
    private RequestReply reply;
    /** An answer is on its way to the server. */
    private boolean waiting;
    private boolean told;

    /** As MineColonies makes one it has read. */
    public RequestInteraction(ICitizen citizen) {
        super(citizen);
        this.citizen = citizen;
    }

    RequestInteraction(ICitizenData citizen) {
        super(ID, true, ChatPriority.PENDING, RequestWindow::has, RequestWindow.VALIDATOR);
        this.citizen = citizen;
    }

    /** The player's side is ready: who looks, and who hears of a window that closes. */
    public static void client(Supplier<UUID> viewer, Consumer<ICitizenDataView> closing) {
        RequestInteraction.viewer = viewer;
        RequestInteraction.closing = closing;
    }

    // On the server

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        if (citizen instanceof ICitizenData ours) {
            WindowEntry.LIST_CODEC.encodeStart(provider.createSerializationContext(NbtOps.INSTANCE), RequestWindow.entries(ours))
                    .resultOrPartial(problem -> HearthValley.LOGGER.warn("A request can't be shown: {}", problem))
                    .ifPresent(written -> tag.put(ENTRIES, written));
        }
        return tag;
    }

    @Override
    public void onServerResponseTriggered(int response, Player player, ICitizenData citizen) {
        // Answers come in a message of ours.
    }

    @Override
    public List<IInteractionResponseHandler> genChildInteractions() {
        return List.of();
    }

    @Override
    public String getType() {
        return TYPE;
    }

    // On the player's side

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        if (citizen instanceof ICitizenDataView && tag.contains(ENTRIES)) {
            entries = WindowEntry.LIST_CODEC.parse(provider.createSerializationContext(NbtOps.INSTANCE), tag.get(ENTRIES))
                    .resultOrPartial(problem -> HearthValley.LOGGER.warn("A request can't be shown: {}", problem)).orElse(List.of());
        }
    }

    /** What whoever looks sees; null for nothing. */
    public WindowEntry entry() {
        UUID player = viewer.get();
        return player == null ? null : WindowEntry.of(entries, player);
    }

    /** On the server everything goes to everyone. */
    private boolean onServer() {
        return citizen instanceof ICitizenData;
    }

    /**
     * What has no mark of its own is hidden while there is nothing else to say: MineColonies would put its question over the
     * head. Beside something else it isn't, or their window would close after the other without a word of it.
     */
    @Override
    public IChatPriority getPriority() {
        return onServer() || marked() || !alone() ? ChatPriority.PENDING : ChatPriority.HIDDEN;
    }

    /** Whether whoever looks is to see a mark over the head. */
    boolean marked() {
        WindowEntry entry = entry();
        return entry != null && entry.mark() != WindowEntry.Mark.NONE;
    }

    /** Whether the colonist has nothing else to say. An open window keeps the ones from before the colonist was sent again. */
    private boolean alone() {
        return citizen instanceof ICitizenDataView view && view.getOrderedInteractions().equals(List.of(this));
    }

    /** Whoever sleeps says nothing till the morning; a sick one lies in bed too, and is thankful for a visit. */
    @Override
    public boolean isVisible(Level level) {
        return onServer() || entry() != null && !asleep(level);
    }

    private boolean asleep(Level level) {
        return citizen instanceof ICitizenDataView view && !view.isSick()
                && level.getEntity(view.getEntityId()) instanceof AbstractEntityCitizen body && body.getEntityData().get(AbstractEntityCitizen.DATA_IS_ASLEEP);
    }

    /** Of what has no mark the one of the next thing they have to say, if any. */
    @Override
    public ResourceLocation getInteractionIcon() {
        if (marked()) {
            return ResourceLocation.fromNamespaceAndPath("minecolonies", "textures/icons/" + entry().mark().icon() + ".png");
        }
        return citizen instanceof ICitizenDataView view ? view.getOrderedInteractions().stream().filter(other -> other != this).findFirst()
                .map(IInteractionResponseHandler::getInteractionIcon).orElse(null) : null;
    }

    @Override
    public Component getInquiry(Player player) {
        WindowEntry entry = entry();
        if (reply != null) {
            return reply.words();
        }
        return entry == null ? Component.empty() : entry.need().<Component>map(need -> Component.empty().append(entry.words()).append(" ")
                .append(need.words())).orElse(entry.words());
    }

    private List<Answer> answers() {
        WindowEntry entry = entry();
        return reply != null ? reply.answers() : entry == null ? List.of() : entry.answers();
    }

    @Override
    public List<Component> getPossibleResponses() {
        return answers().stream().map(Answer::words).toList();
    }

    /** True goes on to MineColonies' next question, or closes the window after the last; false shows this one anew. */
    @Override
    public boolean onClientResponseTriggered(int response, Player player, ICitizenDataView citizen, BOWindow window) {
        if (response < 0) {
            return reply.answers().isEmpty() && over();
        }
        WindowEntry entry = entry();
        if (waiting || response >= answers().size() || entry == null) {
            return false;
        }
        Answer answer = answers().get(response);
        if (!answer.asks()) {
            return over();
        }
        waiting = true;
        PacketDistributor.sendToServer(new RequestAnswer(entry.request(), citizen.getId(), answer));
        return false;
    }

    /** The talk is over by an answer: MineColonies closes its window without a word to this one or to the server. */
    private boolean over() {
        window = null;
        reply = null;
        waiting = false;
        told = false;
        if (shown == this) {
            shown = null;
        }
        return true;
    }

    /** What the server says to the answer, for the window it was given in. */
    public static void apply(RequestReply reply) {
        RequestInteraction open = shown;
        if (open != null && open.waiting && open.entry() != null && open.entry().request().equals(reply.request())) {
            open.waiting = false;
            open.reply = reply;
            // MineColonies draws its window anew only after a click, so it gets one of a button that isn't there.
            ButtonImage nobody = new ButtonImage();
            nobody.setID("response_0");
            ((ButtonHandler) open.window).onButtonClicked(nobody);
        }
    }

    /**
     * The answers stand in the middle of their buttons: MineColonies presses them to the top, for a second line. The place
     * it keeps for a requested item shows what the colonist asks for.
     */
    @Override
    public void onWindowOpened(BOWindow window, ICitizenDataView citizen) {
        this.window = window;
        shown = this;
        for (int i = 1; i <= answers().size(); i++) {
            window.findPaneOfTypeByID("response_" + i, Button.class).setTextAlignment(Alignment.MIDDLE);
        }
        WindowEntry entry = entry();
        if (entry == null || reply != null) {
            return;
        }
        entry.need().filter(need -> !need.icon().isEmpty()).ifPresent(need -> {
            ItemIcon icon = window.findPaneOfTypeByID("requestItem", ItemIcon.class);
            icon.setItem(need.icon());
            icon.show();
        });
        if (entry.tells() && !told) {
            told = true;
            PacketDistributor.sendToServer(new RequestAnswer(entry.request(), citizen.getId(), Answer.SHOWN));
        }
    }

    @Override
    public void onClosed() {
        over();
        if (citizen instanceof ICitizenDataView view) {
            closing.accept(view);
        }
    }
}
