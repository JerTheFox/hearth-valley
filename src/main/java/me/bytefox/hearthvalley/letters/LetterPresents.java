package me.bytefox.hearthvalley.letters;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.LodestoneTracker;

/**
 * What comes with a letter, from {@link PresentLists}: the trade's {@code <group>/common} and {@code <group>/good}, its
 * three keepsakes {@code <group>/special_1..3}, the {@code character/<id>} and {@code child} lists, an occasion's
 * {@code event/<kind>} and a holiday's {@code holiday/<id>}. Which group a job sends is in {@code calendar.json}. A present
 * is kept with the letter as SNBT, so its enchantments and its signature stay.
 */
public final class LetterPresents {
    /** In place of a long present that can't be read now: it can't be read by the client either. */
    private static final String UNREADABLE = "?";
    /** How many special presents a colonist has for a player. */
    static final int SPECIALS = 3;
    /** The most a best friend's doubled present comes to. */
    static final int DOUBLED = 16;

    private final Supplier<CalendarTable> table;
    private final PresentLists lists;
    private final Function<ICitizenData, String> character;
    private final Supplier<HolderLookup.Provider> registries;

    /** @param character the id of a colonist's character */
    public LetterPresents(Supplier<CalendarTable> table, PresentLists lists, Function<ICitizenData, String> character,
                          Supplier<HolderLookup.Provider> registries) {
        this.table = table;
        this.lists = lists;
        this.character = character;
        this.registries = registries;
    }

    /** The presents group of the colonist's job; "" for a child or a job that sends none. */
    String group(ICitizenData citizen) {
        if (citizen.isChild() || citizen.getJob() == null) {
            return "";
        }
        try {
            return table.get().presentsOf(citizen.getJob().getJobRegistryEntry().getKey().getPath());
        } catch (RuntimeException | LinkageError e) {
            return "";
        }
    }

    /** The level of the colonist's workplace, 1 if they have none. */
    static int building(ICitizenData citizen) {
        try {
            return citizen.getWorkBuilding() == null ? 1 : Math.max(1, citizen.getWorkBuilding().getBuildingLevel());
        } catch (RuntimeException | LinkageError e) {
            return 1;
        }
    }

    /** A thing of the list, chosen as {@link PresentChoice} says; empty if the list has nothing. */
    Optional<ItemStack> roll(String list) {
        return roll(list, stack -> true);
    }

    private Optional<ItemStack> roll(String list, Predicate<ItemStack> fits) {
        List<PresentLists.Thing> left = new ArrayList<>(lists.of(list));
        while (!left.isEmpty()) {
            PresentLists.Thing thing = PresentChoice.pick(left, Dice.random().nextDouble());
            ItemStack stack = thing.make().get();
            if (!stack.isEmpty() && fits.test(stack)) {
                return Optional.of(stack);
            }
            left.remove(thing);
        }
        return Optional.empty();
    }

    /** What their trade sends; empty for a child or without a trade. */
    Optional<ItemStack> trade(ICitizenData citizen, String tier) {
        String group = group(citizen);
        return group.isEmpty() ? Optional.empty() : roll(group + "/" + tier);
    }

    /**
     * A thing for a request done, never a special one: the trade's good present, or an ordinary one half as big as in a
     * letter. Without a trade, or if nothing of it fits, one after their character.
     */
    public Optional<ItemStack> reward(ICitizenData citizen, boolean good, Predicate<ItemStack> fits) {
        String group = group(citizen);
        Optional<ItemStack> thing = group.isEmpty() ? Optional.empty() : roll(group + (good ? "/good" : "/common"), fits);
        thing = thing.or(() -> roll(ownList(citizen), fits));
        if (!good) {
            thing.ifPresent(stack -> stack.setCount((stack.getCount() + 1) / 2));
        }
        return thing;
    }

    /** What the colonist would give whatever their work: a child's treasure, or a thing after their character. */
    Optional<ItemStack> own(ICitizenData citizen) {
        return roll(ownList(citizen));
    }

    private String ownList(ICitizenData citizen) {
        return citizen.isChild() ? "child" : "character/" + character.apply(citizen);
    }

    /** What happened to them is what it's for; a new level at work brings the trade's good present. */
    Optional<ItemStack> event(ICitizenData citizen, String kind) {
        return roll("event/" + kind).or(() -> kind.equals("level") ? trade(citizen, "good") : Optional.empty());
    }

    /** The holiday's own present the day after it, if it has one. */
    Optional<ItemStack> holiday(String id) {
        return roll("holiday/" + id);
    }

    /** One of the colonist's three special presents, signed. */
    Optional<ItemStack> special(ICitizenData citizen, int number, CalendarDate date) {
        return trade(citizen, "special_" + number).map(stack -> signed(stack, citizen, date));
    }

    /** Every list the colonist's presents come from, for {@code /hvdebug}. */
    List<String> listsOf(ICitizenData citizen) {
        List<String> all = new ArrayList<>();
        String group = group(citizen);
        if (!group.isEmpty()) {
            all.addAll(List.of(group + "/common", group + "/good"));
            for (int number = 1; number <= SPECIALS; number++) {
                all.add(group + "/special_" + number);
            }
        }
        all.add(ownList(citizen));
        return all;
    }

    /** The things of a list as they come, each with its chance: "minecraft:cake x2 33%". */
    String shown(String list) {
        List<PresentLists.Thing> things = lists.of(list);
        double[] shares = things.isEmpty() ? new double[0] : PresentChoice.shares(things);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < shares.length; i++) {
            ItemStack stack = things.get(i).make().get();
            shown.add(BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount() + " " + Math.round(shares[i] * 100) + "%");
        }
        return String.join(", ", shown);
    }

    /** A thing of an installed mod from the colonist's lists, unsigned; empty if no mod adds to them. */
    Optional<ItemStack> ofMods(ICitizenData citizen) {
        List<PresentLists.Thing> mods = new ArrayList<>();
        listsOf(citizen).forEach(list -> lists.of(list).stream().filter(thing -> !thing.mod().isEmpty()).forEach(mods::add));
        return mods.isEmpty() ? Optional.empty() : Optional.of(mods.get(Dice.random().nextInt(mods.size())).make().get());
    }

    /** Twice as much from a best friend, of what comes by the handful: food and small things, not a pile of blocks. */
    static ItemStack doubled(ItemStack stack) {
        int twice = stack.getCount() * 2;
        if (twice <= Math.min(DOUBLED, stack.getMaxStackSize())) {
            stack.setCount(twice);
        }
        return stack;
    }

    /** Who gave it, their trade and the colony's day, under the thing's name, which is a rare one's; a courier's compass finds the town hall. */
    private static ItemStack signed(ItemStack stack, ICitizenData citizen, CalendarDate date) {
        List<Component> lines = new ArrayList<>(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
        if (stack.is(Items.COMPASS)) {
            IColony colony = citizen.getColony();
            stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(colony.getDimension(), townHall(colony))), false));
            lines.add(line("hearthvalley.present.compass", colony.getName()));
        }
        lines.add(line("hearthvalley.present.from", citizen.getName(),
                Component.translatable(citizen.getJob().getJobRegistryEntry().getTranslationKey())));
        lines.add(line("hearthvalley.book.village.date", Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[date.season()]),
                date.dayOfSeason(), date.year()));
        stack.set(DataComponents.LORE, new ItemLore(lines));
        if (stack.getItem() instanceof BannerItem) {
            // A banner put up and taken down keeps its name, though not the lines under it.
            stack.set(DataComponents.CUSTOM_NAME, Component.translatable("hearthvalley.present.banner", citizen.getName())
                    .withStyle(style -> style.withItalic(false)));
        }
        rare(stack);
        return stack;
    }

    /** A special present is a rare one, unless the game already shows it as rare or more, by its kind or its enchantments. */
    static void rare(ItemStack stack) {
        if (stack.getRarity().compareTo(Rarity.RARE) < 0) {
            stack.set(DataComponents.RARITY, Rarity.RARE);
        }
    }

    private static Component line(String key, Object... args) {
        return Component.translatable(key, args).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY));
    }

    private static BlockPos townHall(IColony colony) {
        IBuilding hall = colony.getServerBuildingManager().getTownHall();
        return hall == null ? colony.getCenter() : hall.getPosition();
    }

    public String encode(ItemStack stack) {
        return stack.isEmpty() ? "" : stack.save(registries.get()).toString();
    }

    /** The same thing with nothing but its name on it, and without that if it's longer than {@code most} characters. */
    String brief(String present, int most) {
        ItemStack whole = decode(present);
        if (whole.isEmpty()) {
            return UNREADABLE;
        }
        ItemStack plain = new ItemStack(whole.getItem(), whole.getCount());
        String bare = encode(plain);
        plain.set(DataComponents.CUSTOM_NAME, whole.getHoverName());
        String named = encode(plain);
        return named.length() <= most ? named : bare;
    }

    /** What came with a letter, whole; empty for nothing, or if it can't be read now. */
    ItemStack decode(String present) {
        return present.isEmpty() ? ItemStack.EMPTY : read(registries.get(), present);
    }

    /** The present as it was sent; empty if any part of it can't be read, so that half a thing isn't taken for it. */
    public static ItemStack read(HolderLookup.Provider registries, String present) {
        try {
            return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), TagParser.parseTag(present)).getOrThrow();
        } catch (Exception e) {
            HearthValley.LOGGER.warn("A present can't be read: {}", e.toString());
            return ItemStack.EMPTY;
        }
    }
}
