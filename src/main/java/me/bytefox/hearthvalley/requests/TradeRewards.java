package me.bytefox.hearthvalley.requests;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.letters.LetterPresents;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Pay and a thing of the author's trade, by the request's difficulty. All of it, the thing too, is settled as the request is
 * asked and kept with it: neither the settings nor the author's next job change what was promised.
 */
public final class TradeRewards implements Rewards {
    private static final String EMERALDS = "emeralds";
    private static final String SPURS = "spurs";
    private static final String THING = "thing";
    private static final String TRADE = "trade";

    /**
     * What a player may know before the request is handed in; which thing it is stays a surprise.
     *
     * @param money    the pay as it will come, the biggest coins first; empty if a thing comes instead
     * @param emeralds the same sum in emeralds
     * @param whose    the trade the thing is of, or the author's name if they had none; empty if no thing comes
     */
    public record Promised(List<ItemStack> money, int emeralds, Optional<Component> whose) {
    }

    private final Supplier<RequestTable> table;
    private final Errands errands;
    private final LetterPresents presents;
    private final RewardWorld world;
    private final Payment payment;
    private final Supplier<HolderLookup.Provider> registries;

    public TradeRewards(Supplier<RequestTable> table, Errands errands, LetterPresents presents, RewardWorld world,
                        Supplier<HolderLookup.Provider> registries) {
        this.table = table;
        this.errands = errands;
        this.presents = presents;
        this.world = world;
        this.payment = new Payment(world::payment, world::item);
        this.registries = registries;
    }

    @Override
    public CompoundTag promise(Request request, ICitizenData author) {
        return draw(author, request.difficulty(), asked(request));
    }

    private Set<Item> asked(Request request) {
        Errand errand = errands.get(request.kind());
        return errand == null ? Set.of() : errand.things(request);
    }

    /** A reward for something of this difficulty, as it is kept with a request. */
    private CompoundTag draw(ICitizenData author, Difficulty difficulty, Set<Item> asked) {
        RequestTable.Terms terms = table.get().difficulties().get(difficulty);
        RewardDraw draw = RewardDraw.of(terms, Dice.random());
        Optional<ItemStack> thing = draw.thing() ? thing(author, terms, asked) : Optional.empty();
        // Nothing to give: then they pay.
        int emeralds = thing.isEmpty() && draw.emeralds() == 0 ? RewardDraw.pay(terms, Dice.random()) : draw.emeralds();
        CompoundTag tag = new CompoundTag();
        tag.putInt(EMERALDS, emeralds);
        tag.putInt(SPURS, payment.spurs(emeralds));
        thing.ifPresent(stack -> {
            tag.putString(THING, presents.encode(stack));
            tag.putString(TRADE, author.getJob() == null ? "" : author.getJob().getJobRegistryEntry().getTranslationKey());
        });
        return tag;
    }

    private Optional<ItemStack> thing(ICitizenData author, RequestTable.Terms terms, Set<Item> asked) {
        Set<Item> not = new HashSet<>(asked);
        if (!asked.isEmpty()) {
            not.addAll(world.kin(asked));
        }
        return presents.reward(author, terms.thing().good(), stack -> !not.contains(stack.getItem()));
    }

    /** What the book may tell of the request's reward. */
    public Promised promised(Request request) {
        CompoundTag tag = request.reward();
        String trade = tag.getString(TRADE);
        return new Promised(money(tag), tag.getInt(EMERALDS), tag.getString(THING).isEmpty() ? Optional.empty()
                : Optional.of(trade.isEmpty() ? Component.literal(request.author()) : Component.translatable(trade)));
    }

    private List<ItemStack> money(CompoundTag tag) {
        return payment.stacks(tag.getInt(EMERALDS), tag.getInt(SPURS));
    }

    @Override
    public void give(Request request, ICitizenData author, ServerPlayer player) {
        give(request.reward(), author, request.difficulty(), asked(request), player);
    }

    /** A reward out of turn, with no request, for {@code /hvdebug}; what it was. */
    public String give(ICitizenData author, Difficulty difficulty, ServerPlayer player) {
        CompoundTag tag = draw(author, difficulty, Set.of());
        give(tag, author, difficulty, Set.of(), player);
        return shown(tag);
    }

    private void give(CompoundTag tag, ICitizenData author, Difficulty difficulty, Set<Item> asked, ServerPlayer player) {
        boolean fits = true;
        for (ItemStack stack : money(tag)) {
            fits &= HandOver.giveOwn(player, stack);
        }
        if (!tag.getString(THING).isEmpty()) {
            ItemStack thing = LetterPresents.read(registries.get(), tag.getString(THING));
            if (thing.isEmpty()) {
                // The mod it was from is gone: another one in its place.
                thing = thing(author, table.get().difficulties().get(difficulty), asked).orElse(ItemStack.EMPTY);
                HearthValley.LOGGER.warn("What {} promised can't be given any more, {} comes instead", author.getName(), thing.isEmpty() ? "pay" : thing);
            }
            if (thing.isEmpty() && tag.getInt(EMERALDS) == 0) {
                int emeralds = RewardDraw.pay(table.get().difficulties().get(difficulty), Dice.random());
                for (ItemStack stack : payment.stacks(emeralds, payment.spurs(emeralds))) {
                    fits &= HandOver.giveOwn(player, stack);
                }
            } else if (!thing.isEmpty()) {
                fits &= HandOver.giveOwn(player, thing);
            }
        }
        if (!fits) {
            player.displayClientMessage(Component.translatable("hearthvalley.request.reward.no_room"), true);
        }
    }

    /** All of a request's reward, the thing too, for {@code /hvdebug}. */
    public String shown(Request request) {
        return shown(request.reward());
    }

    private String shown(CompoundTag tag) {
        String money = money(tag).isEmpty() ? "no pay" : money(tag) + " worth " + tag.getInt(EMERALDS) + " emeralds";
        return tag.getString(THING).isEmpty() ? money
                : money + " and " + LetterPresents.read(registries.get(), tag.getString(THING)) + " of " + (tag.getString(TRADE).isEmpty() ? "their own" : tag.getString(TRADE));
    }
}
