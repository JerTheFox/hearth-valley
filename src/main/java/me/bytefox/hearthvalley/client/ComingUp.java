package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What is coming, on the village page when nobody or few need the mayor: all of {@link Coming#near}. Today's birthdays are
 * told of with the gifts known to be liked, and with room for it so are the next one and the next holiday with its story.
 */
record ComingUp(ColonyPeople people, MayorBook.Calendar calendar) {
    private static final int LINE = BookCanvas.LINE;
    private static final int TEXT = 23;
    private static final int SLOT = 18;

    /**
     * From {@code y} down in {@code room} pixels if it can be; where it ends.
     *
     * @param quiet nobody needs the mayor: the next two are told of in full even if that takes scrolling
     */
    int draw(int x, int y, int width, int room, boolean quiet) {
        List<Coming> ahead = Coming.near(calendar, citizen -> people.state().person(people.colony(), citizen) != null);
        if (ahead.isEmpty()) {
            return y;
        }
        BookCanvas canvas = people.canvas();
        canvas.text(Component.translatable("hearthvalley.book.village.coming").withStyle(ChatFormatting.BOLD), x, y, BookStyle.INK);
        int top = y + 14;
        if (ahead.getFirst().in() > Coming.window(calendar)) {
            return line(ahead.getFirst(), x, top, width);
        }
        Coming birthday = ahead.stream().filter(one -> !one.feast() && one.in() > 0).findFirst().orElse(null);
        Coming holiday = ahead.stream().filter(Coming::feast).findFirst().orElse(null);
        List<Coming> told = ahead.stream().filter(one -> one.in() == 0 || one == birthday || one == holiday).toList();
        boolean full = quiet || canvas.measure(at -> rows(ahead, told, true, x, at, width)) <= room - 14;
        return rows(ahead, told, full, x, top, width);
    }

    /** @param told those told of in full, or in short but for today's; the rest have a line each */
    private int rows(List<Coming> all, List<Coming> told, boolean full, int x, int y, int width) {
        for (int i = 0; i < all.size(); i++) {
            Coming one = all.get(i);
            if (i > 0 && full) {
                BookStyle.rule(people.canvas().graphics, x, y, width);
                y += 7;
            }
            y = told.contains(one) ? framed(one, full || one.in() == 0, x, y, width) : line(one, x, y, width);
        }
        return y;
    }

    private int line(Coming one, int x, int y, int width) {
        BookStyle.mark(people.canvas().graphics, picture(one), x + 4, y - 1);
        return name(one, x, y, width) + 4;
    }

    private static ResourceLocation picture(Coming one) {
        return one.feast() ? BookStyle.holiday(one.holiday()) : BookStyle.BIRTHDAY;
    }

    /** Its name, and when on the right. */
    private int name(Coming one, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        Component when = one.when();
        canvas.right(when, x + width, y, BookStyle.FADED);
        int room = width - TEXT - canvas.font.width(when) - 6;
        return one.feast() ? canvas.wrapped(Component.translatable("hearthvalley.holiday." + one.holiday()), x + TEXT, y, room, BookStyle.INK)
                : people.names(List.of(one.citizen()), x + TEXT, y, room);
    }

    private int framed(Coming one, boolean full, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        BookStyle.framed(canvas.graphics, picture(one), x, y);
        int textX = x + TEXT;
        int textWidth = width - TEXT;
        y = name(one, x, y, width);
        canvas.text(Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[one.day() / calendar.seasonDays()], one.day() % calendar.seasonDays() + 1),
                textX, y, BookStyle.FADED);
        y += 14;
        if (!full) {
            return y + 4;
        }
        if (one.feast()) {
            String story = "hearthvalley.holiday." + one.holiday();
            y = canvas.wrapped(Component.translatable(I18n.exists(story + ".page") ? story + ".page" : story + ".about"), textX, y, textWidth, BookStyle.INK) + 5;
            Component todo = HolidayPage.todo(one.holiday());
            if (todo != null) {
                return canvas.wrapped(todo, textX, y, textWidth, BookStyle.FADED) + 6;
            }
            return I18n.exists(story + ".fact") ? canvas.wrapped(Component.translatable(story + ".fact"), textX, y, textWidth, BookStyle.FADED) + 6 : y;
        }
        List<ItemStack> liked = liked(one.citizen());
        if (liked.isEmpty()) {
            return y;
        }
        canvas.text(BookStyle.fit(canvas.font, Component.translatable("hearthvalley.book.village.likes"), textWidth), textX, y, BookStyle.FADED);
        y += 12;
        for (int i = 0; i < Math.min(liked.size(), textWidth / SLOT); i++) {
            int slotX = textX + i * SLOT;
            BookStyle.slot(canvas.graphics, slotX, y);
            canvas.item(liked.get(i), slotX, y);
            if (canvas.over(slotX, y, SLOT - 1, SLOT - 1)) {
                canvas.tip(liked.get(i).getHoverName());
            }
        }
        return y + 24;
    }

    /** What the player knows they love, then like. */
    private List<ItemStack> liked(int citizen) {
        MayorBook.Known known = people.state().contents.album().stream()
                .filter(one -> one.colonyId() == people.colony() && one.citizenId() == citizen).findFirst().orElse(null);
        if (known == null) {
            return List.of();
        }
        List<String> items = new ArrayList<>(known.tastes().get(Taste.LOVE.ordinal()));
        items.addAll(known.tastes().get(Taste.LIKE.ordinal()));
        return items.stream().filter(id -> !id.isEmpty()).map(ResourceLocation::tryParse).filter(Objects::nonNull)
                .map(id -> new ItemStack(BuiltInRegistries.ITEM.get(id))).filter(stack -> !stack.isEmpty()).toList();
    }
}
