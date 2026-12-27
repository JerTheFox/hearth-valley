package me.bytefox.hearthvalley.requests;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A thing the author is to be brought, so many of it at once, as {@link Request#data} keeps it. Wherever the player has it from is their own business. */
final class Fetched {
    private static final String ITEM = "item";
    private static final String COUNT = "count";

    private Fetched() {
    }

    static void ask(Request request, String id, int count) {
        request.data().putString(ITEM, id);
        request.data().putInt(COUNT, count);
    }

    /** Whether a saved request still says what and how many. */
    static boolean whole(CompoundTag data) {
        return !data.getString(ITEM).isEmpty() && data.getInt(COUNT) > 0;
    }

    /** The thing's id; "" if the request isn't for one. */
    static String id(Request request) {
        return request.data().getString(ITEM);
    }

    /** Air if no installed mod has it any more. */
    static Item item(Request request) {
        return RequestThings.item(id(request)).orElse(Items.AIR);
    }

    static int count(Request request) {
        return request.data().getInt(COUNT);
    }

    static Need need(Request request) {
        return Need.thing(new ItemStack(item(request), count(request)));
    }

    private static boolean will(Request request, ItemStack stack) {
        return stack.is(item(request)) && !Pockets.worn(stack);
    }

    static boolean ready(Request request, ServerPlayer player) {
        return Pockets.count(player, stack -> will(request, stack)) >= count(request);
    }

    static Bag bag(Request request, ServerPlayer player) {
        int have = Pockets.count(player, stack -> will(request, stack));
        int all = Pockets.count(player, stack -> stack.is(item(request)));
        return new Bag(Math.min(have, count(request)), have < count(request) && all >= count(request), false);
    }

    static boolean handOver(Request request, ServerPlayer player) {
        return Pockets.take(player, stack -> will(request, stack), count(request));
    }

    static Progress progress(Request request) {
        boolean done = request.state() == RequestState.DONE || request.state() == RequestState.HANDED_IN;
        int have = done ? count(request) : request.state() == RequestState.TAKEN ? request.bag().have() : 0;
        return Progress.of(new Progress.Goods(item(request), have, count(request)));
    }
}
