package me.bytefox.hearthvalley.book;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Board;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Need;
import me.bytefox.hearthvalley.requests.Progress;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTable;
import me.bytefox.hearthvalley.requests.Requests;
import me.bytefox.hearthvalley.requests.TradeRewards;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The colonies' requests as a player's book shows them: those the player may take, their own with how far they are, and who
 * took the others. Which thing comes as a reward isn't told. Server thread only.
 */
public final class BookRequests {
    private final Requests requests;
    private final TradeRewards rewards;
    private final Supplier<RequestTable> table;
    private final LongSupplier today;

    public BookRequests(Requests requests, TradeRewards rewards, Supplier<RequestTable> table, LongSupplier today) {
        this.requests = requests;
        this.rewards = rewards;
        this.table = table;
        this.today = today;
    }

    public Board board(List<IColony> colonies, ServerPlayer player) {
        List<Asked> all = new ArrayList<>();
        for (IColony colony : colonies) {
            for (Request request : requests.in(ColonyKey.of(colony))) {
                Standing standing = standing(request, player.getUUID());
                if (standing != null) {
                    all.add(asked(colony, request, standing, player));
                }
            }
        }
        RequestTable rules = table.get();
        return new Board(rules.pace().takenByPlayer(), rules.pace().freeDays(), rules.askers().waryDays(), List.copyOf(all));
    }

    /** What the request is to the player; null if it is nothing to them. */
    private Standing standing(Request request, UUID player) {
        boolean own = player.equals(request.taker());
        // What is over stays on the page for the day it was over on.
        boolean fresh = own && request.endedOn() == today.getAsLong();
        return switch (request.state()) {
            case FREE -> {
                ICitizenData author = requests.author(request);
                yield author != null && requests.asks(author, player) ? Standing.FREE : null;
            }
            case TAKEN -> own ? Standing.MINE : Standing.OTHERS;
            case DONE -> own ? Standing.DONE : Standing.OTHERS;
            case FAILED -> fresh ? Standing.FAILED : null;
            // The player ended these themselves.
            case CLOSED -> fresh && !request.ending().equals(Ending.DECLINED) && !request.ending().equals(Ending.GIVEN_UP) ? Standing.CLOSED : null;
            case HANDED_IN -> null;
        };
    }

    private Asked asked(IColony colony, Request request, Standing standing, ServerPlayer player) {
        Errand errand = requests.errand(request);
        Need need = errand == null ? null : errand.need(request).orElse(null);
        Progress progress = errand == null ? Progress.NONE : errand.progress(request);
        // What another player is about is theirs.
        boolean others = standing == Standing.OTHERS;
        boolean rewarded = standing == Standing.FREE || standing == Standing.MINE || standing == Standing.DONE;
        TradeRewards.Promised promised = rewarded ? rewards.promised(request) : null;
        Component what = need == null ? Component.empty() : need.what();
        ItemStack icon = need == null ? ItemStack.EMPTY : need.icon();
        int count = need == null ? 0 : need.count();
        int have = errand == null || standing != Standing.MINE ? 0 : progress.kills().map(Progress.Kills::done).orElseGet(() -> errand.bag(request, player).have());
        return new Asked(colony.getID(), standing, request.kind(), Citizens.numberOf(request.citizen()), request.author(), request.state() == RequestState.DONE ? Asked.NO_TERM : requests.due(request), what, count, icon, have,
                promised == null ? List.of() : List.copyOf(promised.money()), promised == null ? null : promised.whose().orElse(null),
                others ? request.takerName() : "", others ? List.of() : progress.people().stream()
                        .map(one -> new MayorBook.Side(one.citizen(), one.name(), one.done(), one.tomorrow())).toList(),
                others ? 0 : progress.mistakes(), others ? 0 : progress.allowed(), request.ending());
    }
}
