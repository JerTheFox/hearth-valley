package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.neoforged.neoforge.common.Tags;

/**
 * The Harvest Festival's treats: a mayor treats a colonist to food from their hand, who shares it with a neighbor nearby
 * of the mayor's choice, and the two grow closer; three times, with someone new each time. It is no gift: tastes, the
 * week's gifts and the day's favourites have nothing to do with it. Server thread only.
 */
public final class HarvestDay implements HolidayActivity {
    static final String HOLIDAY = "harvest";
    /** The player treats the colonist to what they hold: {@code harvest:<the food's translation key>}. */
    static final String TREAT = "harvest:";
    /** Greyed: there is no food in their hands; nobody is near to share it with; they have treated this one today. */
    static final String NO_FOOD = "harvest.food";
    static final String NOBODY = "harvest.nobody:";
    static final String ALREADY = "harvest.already";
    /** Whom the colonist shares it with, {@code harvest.with:<id>:<how they get along>:<name>}. */
    static final String WITH = "harvest.with:";
    /** Treats of each mayor. */
    static final int TREATS = 3;
    /** Neighbors to choose from, the nearest first. */
    static final int OFFERED = 5;
    static final int CLOSER = 10;
    /** The mayor's friendship with whoever they treated. */
    static final int THANKS = 2;
    /** The states of the page by how many treats the mayor has handed out. */
    private static final List<String> COUNTED = List.of("choose", "one", "two", "three");
    /** The format of what is kept with the day. */
    private static final int VERSION = 1;

    /** A treat of today, both by {@link Citizens#key}. */
    private record Shared(String treated, String neighbor) {
        boolean between(String one, String other) {
            return treated.equals(one) && neighbor.equals(other) || treated.equals(other) && neighbor.equals(one);
        }
    }

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final Feed feed;
    /** Whether the colonist is somewhere the mayor can walk up to. */
    private final Predicate<ICitizenData> here;
    /** A player's inventory, null for one who isn't in the game. */
    private final Function<UUID, Inventory> inventories;
    private final Celebrations celebrations;

    public HarvestDay(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Feed feed, Predicate<ICitizenData> here,
                      Function<UUID, Inventory> inventories, Celebrations celebrations) {
        this.calendar = calendar;
        this.bonds = bonds;
        this.friendship = friendship;
        this.feed = feed;
        this.here = here;
        this.inventories = inventories;
        this.celebrations = celebrations;
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    private Optional<Festival> today(IColony colony) {
        return calendar.festival(ColonyKey.of(colony), HOLIDAY);
    }

    /** Every mayor's treats of the day, in order. */
    private static Map<UUID, List<Shared>> treats(Festival festival) {
        return festival.own(HOLIDAY, VERSION, (version, data) -> Festival.byMayor(data.getCompound("treats"),
                (all, mayor) -> all.getList(mayor, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                        .map(one -> new Shared(one.getString("treated"), one.getString("neighbor"))).toList())).orElseGet(LinkedHashMap::new);
    }

    private static void keep(Festival festival, Map<UUID, List<Shared>> treats) {
        CompoundTag data = new CompoundTag();
        data.put("treats", Festival.byMayor(treats, all -> {
            ListTag list = new ListTag();
            all.forEach(one -> {
                CompoundTag tag = new CompoundTag();
                tag.putString("treated", one.treated());
                tag.putString("neighbor", one.neighbor());
                list.add(tag);
            });
            return list;
        }));
        festival.own(HOLIDAY, VERSION, data);
    }

    private boolean able(ICitizenData citizen) {
        return Citizens.fit(citizen) && here.test(citizen) && !citizen.isAsleep();
    }

    /** Whether the mayor has a treat left today and the colonist can have one, from this mayor or another. */
    private boolean open(ICitizenData citizen, UUID player) {
        return today(citizen.getColony()).filter(festival -> Colonies.mayors(citizen.getColony()).contains(player)
                && treats(festival).getOrDefault(player, List.of()).size() < TREATS).isPresent() && able(citizen);
    }

    private static boolean treated(Festival festival, ICitizenData citizen, UUID player) {
        String key = Citizens.key(citizen);
        return treats(festival).getOrDefault(player, List.of()).stream().anyMatch(one -> one.treated().equals(key));
    }

    /** Whom the colonist could share a treat of this mayor with, the nearest first: near enough and not brought together today. */
    private List<ICitizenData> neighbors(ICitizenData citizen, UUID player) {
        if (!open(citizen, player)) {
            return List.of();
        }
        Festival festival = today(citizen.getColony()).orElseThrow();
        if (treated(festival, citizen, player)) {
            return List.of();
        }
        List<Shared> all = treats(festival).values().stream().flatMap(List::stream).toList();
        String key = Citizens.key(citizen);
        return citizen.getColony().getCitizenManager().getCitizens().stream()
                .filter(other -> other.getId() != citizen.getId() && celebrations.together(citizen, other) && able(other))
                .filter(other -> all.stream().noneMatch(one -> one.between(key, Citizens.key(other))))
                .sorted(Comparator.comparingDouble((ICitizenData other) -> Celebrations.distance(citizen, other)).thenComparing(ICitizenData::getId))
                .toList();
    }

    private String kind(ICitizenData citizen, ICitizenData neighbor) {
        return HolidayPeople.along(bonds.rapport(citizen, neighbor));
    }

    /** The food in the player's hands, the main one first; empty if there is none that will do. */
    private ItemStack food(UUID player) {
        Inventory inventory = inventories.apply(player);
        return inventory == null ? ItemStack.EMPTY : Stream.of(inventory.getSelected(), inventory.offhand.getFirst())
                .filter(HarvestDay::wholesome).findFirst().orElse(ItemStack.EMPTY);
    }

    /**
     * Food eaten from the hand that does no harm, as the item itself says, whichever mod it is from. A cake is eaten as a
     * block and is no food by itself.
     */
    static boolean wholesome(ItemStack stack) {
        FoodProperties food = stack.getFoodProperties(null);
        return food != null && !stack.is(Tags.Items.FOODS_FOOD_POISONING)
                && food.effects().stream().noneMatch(one -> one.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                && stack.getOrDefault(DataComponents.SUSPICIOUS_STEW_EFFECTS, SuspiciousStewEffects.EMPTY).effects().stream()
                .noneMatch(one -> one.effect().value().getCategory() == MobEffectCategory.HARMFUL);
    }

    /** Takes one piece of the food from the player and gives back its bowl or bottle; what was eaten. */
    private ItemStack eaten(UUID player, ItemStack held) {
        ItemStack piece = held.copyWithCount(1);
        ItemStack dish = piece.getFoodProperties(null).usingConvertsTo().map(ItemStack::copy).orElseGet(piece::getCraftingRemainingItem);
        Inventory inventory = inventories.apply(player);
        held.shrink(1);
        inventory.setChanged();
        if (!dish.isEmpty()) {
            HandOver.give(inventory.player, dish);
        }
        return piece;
    }

    /** The colonist takes the mayor's treat and shares it with the neighbor; empty if it can't be done any more. */
    private Optional<TalkMenu.Answer> treat(ICitizenData citizen, UUID player, String mayor, int with) {
        ItemStack held = food(player);
        ICitizenData neighbor = held.isEmpty() ? null
                : neighbors(citizen, player).stream().filter(other -> other.getId() == with).findFirst().orElse(null);
        if (neighbor == null) {
            return Optional.empty();
        }
        IColony colony = citizen.getColony();
        Festival festival = today(colony).orElseThrow();
        String kind = kind(citizen, neighbor);
        ItemStack food = eaten(player, held);
        Map<UUID, List<Shared>> treats = treats(festival);
        List<Shared> own = new ArrayList<>(treats.getOrDefault(player, List.of()));
        own.add(new Shared(Citizens.key(citizen), Citizens.key(neighbor)));
        treats.put(player, own);
        keep(festival, treats);
        calendar.data().setDirty();
        int before = bonds.rapport(citizen, neighbor);
        bonds.nudge(citizen, neighbor, CLOSER);
        friendship.change(citizen, player, THANKS);
        // New friends are in the feed already.
        if (before >= Drift.FRIENDS || before + CLOSER < Drift.FRIENDS) {
            feed.add(ColonyKey.of(colony), "holiday.harvest.shared", List.of(citizen, neighbor), List.of(mayor));
        }
        calendar.record(colony, HOLIDAY, "harvest.shared", List.of(citizen.getName(), neighbor.getName(), mayor));
        calendar.did(colony, HOLIDAY, player);
        celebrations.crumbs(citizen, food);
        boolean last = own.size() == TREATS;
        celebrations.share(player, citizen, neighbor, food, () -> {
            if (last) {
                celebrations.pollen(citizen);
            }
            celebrations.inTurn(List.of(new Celebrations.Words(neighbor, "holiday.harvest.thanks", citizen.getName())));
        });
        return Optional.of(new TalkMenu.Answer("holiday.harvest.share." + (kind.equals(HolidayPeople.FRIENDS) ? HolidayPeople.WARM : kind), neighbor.getName())
                .noted(Component.translatable("hearthvalley.menu.harvest.shared", citizen.getName(), neighbor.getName(), own.size(), TREATS)));
    }

    @Override
    public List<String> options(ICitizenData citizen, UUID player) {
        if (!open(citizen, player)) {
            return List.of();
        }
        if (treated(today(citizen.getColony()).orElseThrow(), citizen, player)) {
            return List.of(ALREADY);
        }
        ItemStack food = food(player);
        return List.of(food.isEmpty() ? NO_FOOD : (neighbors(citizen, player).isEmpty() ? NOBODY : TREAT) + food.getDescriptionId());
    }

    /** The neighbors, also in place of one who can't join in any more: the menu asks again. */
    @Override
    public List<String> choices(ICitizenData citizen, UUID player, String option) {
        if (!option.startsWith(TREAT) && !option.startsWith(WITH) || food(player).isEmpty()) {
            return List.of();
        }
        List<ICitizenData> neighbors = neighbors(citizen, player);
        if (option.startsWith(WITH) && neighbors.stream().anyMatch(other -> other.getId() == HolidayActivity.chosen(option))) {
            return List.of();
        }
        return neighbors.stream().limit(OFFERED).map(other -> HolidayActivity.choice(WITH, other, kind(citizen, other))).toList();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        return option.startsWith(WITH) ? treat(citizen, player.getUUID(), player.getGameProfile().getName(), HolidayActivity.chosen(option)) : Optional.empty();
    }

    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        return today(colony).map(festival -> {
            int treats = treats(festival).getOrDefault(player, List.of()).size();
            return new MayorBook.Festivity(!Colonies.mayors(colony).contains(player) ? "guest"
                    : treats == 0 && colony.getCitizenManager().getCitizens().stream().filter(one -> Citizens.fit(one) && here.test(one)).limit(2).count() < 2
                    ? "nobody" : COUNTED.get(Math.min(treats, TREATS)), List.of());
        }).orElse(null);
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        return today(colony).map(festival -> {
            List<Shared> own = treats(festival).getOrDefault(player, List.of());
            return "you have given out " + own.size() + " of " + TREATS + " treats" + (own.isEmpty() ? "" : ": " + String.join(", ", own.stream()
                    .map(one -> HolidayPeople.name(colony, one.treated()) + " shares with " + HolidayPeople.name(colony, one.neighbor())).toList()));
        }).stream().toList();
    }

    @Override
    public String state(IColony colony, UUID player) {
        return today(colony).map(festival -> {
            List<Shared> own = treats(festival).getOrDefault(player, List.of());
            return "treats " + own.size() + " of " + TREATS + (own.isEmpty() ? "" : ": "
                    + String.join(", ", own.stream().map(one -> one.treated() + " with " + one.neighbor()).toList()));
        }).orElse("");
    }
}
