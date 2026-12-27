package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;


import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.calendar.HolidayWords;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Talking to a colonist: a sheet of paper with their name and job, friendship in hearts, what they just said and a few
 * things to say. Choices go to the server; the answer comes back into the same sheet.
 */
public final class TalkMenuScreen extends Screen {
    private static final int WIDTH = 236;
    /** The sheet's height with up to three rows of choices; each row more makes it taller. */
    private static final int HEIGHT = 150;
    private static final int ROWS = 3;
    private static final int PADDING = 12;
    private static final int INK = BookStyle.INK;
    private static final int BUTTON_HEIGHT = ParchmentButton.HEIGHT;
    /** From one row of choices to the next, and the words over a choice. */
    private static final int ROW = BUTTON_HEIGHT + 4;
    private static final int OVER = 10;

    private final int colonyId;
    private final int citizenId;
    private final String who;
    /** The colonist's job key, under the name and paler. */
    private final String jobKey;
    private Component line;
    private List<String> options;
    private int halfHearts;
    /** The titles the colonist has from holidays. */
    private List<String> titles;
    /** The colonist is about to answer: dots instead of the line, the choices wait. */
    private boolean typing;
    /** The line and choices before picking a neighbour to ask about, to go back to. */
    private Component lineBefore;
    /** The last choice sent, while the server has not answered it, and when. */
    private String sent = "";
    private long sentAt;
    private List<String> optionsBefore;

    private TalkMenuScreen(TalkMenuState state) {
        super(Component.literal(state.name()));
        colonyId = state.colonyId();
        citizenId = state.citizenId();
        who = state.name();
        jobKey = state.jobKey();
        line = state.line();
        options = state.options();
        halfHearts = state.halfHearts();
        typing = state.typing();
        titles = state.titles();
    }

    /** What the server sent: opens the menu, or shows the answer in the menu already open for this colonist. */
    public static void apply(TalkMenuState state) {
        Minecraft minecraft = Minecraft.getInstance();
        if (state.open()) {
            minecraft.setScreen(new TalkMenuScreen(state));
        } else if (minecraft.screen instanceof TalkMenuScreen open && open.colonyId == state.colonyId()
                && open.citizenId == state.citizenId()) {
            boolean changed = !open.options.equals(state.options());
            int height = open.sheetHeight();
            open.sent = "";
            open.line = state.line();
            open.options = state.options();
            open.halfHearts = state.halfHearts();
            open.titles = state.titles();
            open.typing = state.typing();
            if (changed || open.sheetHeight() != height) {
                open.rebuildWidgets();
            } else {
                open.waitWhileTyping();
            }
        }
    }

    private int left() {
        return (width - WIDTH) / 2;
    }

    private int top() {
        return (height - sheetHeight()) / 2;
    }

    /** Where a choice goes, {@code y} from the first one down, and what is said over it ({@code null} for nothing). */
    private record Slot(String option, int x, int y, int width, Component over) {
    }

    /** What a holiday brings has a row of its own, first. The rest go two by two. */
    static boolean wide(String option) {
        return HolidayActivities.choice(option) != null;
    }

    private List<Slot> slots() {
        List<Slot> slots = new ArrayList<>();
        int whole = WIDTH - 2 * PADDING;
        int half = (whole - 6) / 2;
        int y = 0;
        for (String option : options.stream().filter(TalkMenuScreen::wide).toList()) {
            Component over = over(option);
            y += over == null ? 0 : OVER;
            slots.add(new Slot(option, 0, y, whole, over));
            y += ROW;
        }
        List<String> rest = options.stream().filter(option -> !wide(option)).toList();
        for (int i = 0; i < rest.size(); i++) {
            slots.add(new Slot(rest.get(i), (i % 2) * (half + 6), y + (i / 2) * ROW, rest.size() == 1 ? whole : half, null));
        }
        return slots;
    }

    /** From the first choice's top to under the last. */
    private static int height(List<Slot> slots) {
        return slots.stream().mapToInt(slot -> slot.y() + BUTTON_HEIGHT).max().orElse(0);
    }

    /** What a holiday says over its choice. */
    static Component over(String option) {
        HolidayWords.Choice festive = HolidayActivities.choice(option);
        return festive == null || festive.over() == null ? null
                : festive.over().copy().withColor(festive.urgent() ? BookStyle.URGENT : BookStyle.FADED);
    }

    /** The name, the job and the titles under them, a line each. */
    private int headerHeight() {
        return BookStyle.HEADER_HEIGHT + titles.size() * (font.lineHeight + 2);
    }

    private int sheetHeight() {
        // A long answer, or one with a note under it, makes the sheet taller.
        int lines = font.split(line, WIDTH - 2 * PADDING).size();
        int choices = height(slots());
        return sheetHeight(HEIGHT + headerHeight() - BookStyle.HEADER_HEIGHT + Math.max(0, choices + 4 - ROWS * ROW),
                2 * PADDING + headerHeight() + 3 + lines * font.lineHeight + 4 + choices, height);
    }

    /** As roomy as usual, but no taller than a small screen while what is in it takes less. */
    static int sheetHeight(int usual, int needed, int screen) {
        return Math.max(needed, Math.min(usual, screen));
    }

    /** Buttons shown greyed, saying why under the mouse. */
    private final java.util.Set<ParchmentButton> waiting = new java.util.HashSet<>();

    /** A choice that can't be made now: a gift, a question about the neighbours or praise. */
    static boolean waits(String option) {
        HolidayWords.Choice festive = HolidayActivities.choice(option);
        return option.startsWith(TalkMenu.WAIT) || option.equals(TalkMenu.GIFT_TOMORROW) || option.equals(TalkMenu.THINK_WAIT)
                || option.startsWith(TalkMenu.PRAISE_WAIT) || option.equals(TalkMenu.PRAISE_NONE)
                || festive != null && festive.waits();
    }

    /** What a choice says under the mouse: why it waits, what the praise is for or what comes of it; null for the rest. */
    static Component hint(String option) {
        HolidayWords.Choice festive = HolidayActivities.choice(option);
        if (festive != null) {
            return festive.hint();
        }
        if (option.startsWith(TalkMenu.PRAISE)) {
            return Component.translatable("hearthvalley.menu.praise.for",
                    Component.translatable("hearthvalley.menu.praise.for." + option.substring(TalkMenu.PRAISE.length())));
        }
        if (!waits(option)) {
            return null;
        }
        // What stands in the way, and greyed under it how long or what would do.
        String[] parts = option.split(":", 2);
        Component why = Component.translatable("hearthvalley.menu." + parts[0]);
        Component more = option.equals(TalkMenu.PRAISE_NONE) ? Component.translatable("hearthvalley.menu.praise.none.more")
                : parts.length < 2 || parts[1].equals("1") ? Component.translatable("hearthvalley.menu.again.tomorrow")
                : Component.translatable("hearthvalley.menu.again", parts[1]);
        return why.copy().append("\n").append(more.copy().withStyle(ChatFormatting.GRAY));
    }

    /** A choice's label: a neighbour's name ({@code think:id:name}), or the menu's own words. */
    static Component label(String option) {
        HolidayWords.Choice festive = HolidayActivities.choice(option);
        if (festive != null) {
            return festive.label();
        }
        if (waits(option) || option.startsWith(TalkMenu.PRAISE)) {
            return Component.translatable("hearthvalley.menu." + option.split("[.:]", 2)[0]);
        }
        if (option.startsWith("think:")) {
            String[] parts = option.split(":", 3);
            return Component.literal(parts.length > 2 ? parts[2] : option);
        }
        return Component.translatable("hearthvalley.menu." + option);
    }

    /** A label too wide for its button (a long name, a long translation) is cut short with an ellipsis. */
    private Component fit(Component label, int width) {
        if (font.width(label) <= width) {
            return label;
        }
        String cut = font.substrByWidth(label, width - font.width("…")).getString();
        return Component.literal(cut.stripTrailing() + "…").withStyle(label.getStyle());
    }

    @Override
    protected void init() {
        waiting.clear();
        List<Slot> slots = slots();
        int y = choicesTop(slots);
        for (Slot slot : slots) {
            String option = slot.option();
            ParchmentButton button = addRenderableWidget(new ParchmentButton(left() + PADDING + slot.x(), y + slot.y(), slot.width(),
                    fit(label(option), slot.width() - 8), pressed -> choose(option)));
            Component hint = hint(option);
            if (hint != null) {
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(hint));
            }
            if (waits(option)) {
                waiting.add(button);
            }
        }
        waitWhileTyping();
    }

    private int choicesTop(List<Slot> slots) {
        return top() + sheetHeight() - PADDING - height(slots);
    }

    private void waitWhileTyping() {
        for (var child : children()) {
            if (child instanceof ParchmentButton button) {
                button.active = !typing && !waiting.contains(button);
            }
        }
    }

    /** A choice made twice before the server answered counts once; on after a second, should no answer come. */
    static final long TWICE_MILLIS = 1000;

    private void choose(String option) {
        long now = net.minecraft.Util.getMillis();
        if (option.equals(sent) && now - sentAt < TWICE_MILLIS) {
            return;
        }
        sent = option;
        sentAt = now;
        if (option.equals("back")) {
            line = lineBefore;
            options = optionsBefore;
            rebuildWidgets();
            return;
        }
        HolidayWords.Choice festive = HolidayActivities.choice(option);
        if (option.equals("think") || festive != null && festive.leads()) {
            lineBefore = line;
            optionsBefore = options;
        }
        PacketDistributor.sendToServer(new TalkMenuChoice(colonyId, citizenId, option));
        if (option.equals("bye")) {
            onClose();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        int left = left();
        int top = top();
        BookStyle.paper(graphics, left, top, WIDTH, sheetHeight(), 3);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = left() + PADDING;
        int y = top() + PADDING;
        BookStyle.header(graphics, font, who, jobKey, halfHearts, x, y, WIDTH - 2 * PADDING);
        for (int i = 0; i < titles.size(); i++) {
            graphics.drawString(font, BookStyle.title(titles.get(i)), x, y + BookStyle.HEADER_HEIGHT + i * (font.lineHeight + 2), BookStyle.TITLE, false);
        }
        y += headerHeight() + 3;
        List<Slot> slots = slots();
        for (Slot slot : slots) {
            if (slot.over() != null) {
                graphics.drawString(font, slot.over(), x + slot.x(), choicesTop(slots) + slot.y() - OVER + 1, INK, false);
            }
        }
        if (typing) {
            if (ClientSettings.TYPING_DOTS.get()) {
                drawDots(graphics, x, y);
            }
            return;
        }
        for (FormattedCharSequence part : font.split(line, WIDTH - 2 * PADDING)) {
            graphics.drawString(font, part, x, y, INK, false);
            y += font.lineHeight;
        }
    }

    /** Three dots bouncing one after another, like the ones over a colonist's head. */
    private void drawDots(GuiGraphics graphics, int x, int y) {
        long now = net.minecraft.Util.getMillis();
        for (int i = 0; i < 3; i++) {
            int bounce = (int) Math.round(Math.max(0, Math.sin(now / 160.0 - i * 0.9)) * 2);
            graphics.drawString(font, "•", x + i * 6, y - bounce, INK, false);
        }
    }

    /** Closed, or another screen opened over it: the colonist may go back to work. */
    @Override
    public void removed() {
        super.removed();
        PacketDistributor.sendToServer(new TalkMenuClose(colonyId, citizenId));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
