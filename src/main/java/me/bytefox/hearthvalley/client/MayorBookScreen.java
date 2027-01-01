package me.bytefox.hearthvalley.client;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChroniclerAnswer;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * The mayor's book: one large sheet of paper, as wide as the screen allows ({@link SheetLayout}), with a strip of tabs
 * along its left edge. The server sends what is in it; each tab lays its part out here, in the player's language and font.
 */
public final class MayorBookScreen extends Screen {
    private static final int ICON = 20;

    private final BookState state;
    private final PeopleTab people;
    private final List<BookTab> tabs;
    private BookTab tab;
    /** The tab a colonist's page was opened from by a link, to go back to. */
    private BookTab before;
    private final HelpFacts facts;
    private final BookHelp help = new BookHelp(ClientSettings.HELP_SEEN.get(), () -> {
        ClientSettings.HELP_SEEN.set(true);
        ClientSettings.SPEC.save();
    });
    /** What is on the screen now, for the mouse. */
    private BookCanvas canvas;

    private MayorBookScreen(MayorBook.Contents contents) {
        super(Component.translatable("item.hearthvalley.mayor_book"));
        state = new BookState(contents);
        people = new PeopleTab(state, this::focus, this::back);
        // The village is the book's home page: it always opens there.
        CalendarTab calendar = new CalendarTab(state, this::openPerson);
        tabs = List.of(new VillageTab(state, this::openPerson, holiday -> {
            open(2);
            calendar.openHoliday(holiday);
        }, () -> {
            open(4);
            turnPage();
        }), people, calendar, new LettersTab(state), new RequestsTab(state, this::openPerson), new ChronicleTab(state, this::focus));
        tab = tabs.get(0);
        facts = new HelpFacts(contents, ClientSettings.SWAP_TALK_CLICK.get());
    }

    /** What the server sent: opens the book. */
    public static void apply(MayorBookContents packet) {
        Minecraft.getInstance().setScreen(new MayorBookScreen(packet.contents()));
    }

    /** A page of the chronicle the book asked for; nobody waits for it once the book is closed. */
    public static void apply(ChronicleAnswer answer) {
        if (Minecraft.getInstance().screen instanceof MayorBookScreen book) {
            book.state.chronicle.arrived(answer);
        }
    }

    /** Who could write the chronicle, and what came of handing it over. */
    public static void apply(ChroniclerAnswer answer) {
        if (Minecraft.getInstance().screen instanceof MayorBookScreen book) {
            book.state.chroniclers.arrived(answer);
        }
    }

    static void turnPage() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
    }

    /** The question mark: the help over the tab, which waits underneath as it was. */
    private void help() {
        help.press(tab.help());
        turnPage();
    }

    /** A tab of the strip. From the help the one open under it comes back as it was. */
    private void choose(int index) {
        if (!help.close() || tabs.get(index) != tab) {
            open(index);
        }
    }

    private void open(int index) {
        tab = tabs.get(index);
        setFocused(null);
        tab.open();
    }

    /** A name anywhere in the book leads to the colonist's page. */
    private void openPerson(String person) {
        before = tab;
        tab = people;
        people.visit(person);
    }

    private void back() {
        tab = before;
        setFocused(null);
    }

    private void focus(EditBox field) {
        setFocused(field);
    }

    private SheetLayout sheet() {
        return SheetLayout.of(width, height);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        SheetLayout sheet = sheet();
        BookStyle.paper(graphics, sheet.left(), sheet.top(), sheet.width(), sheet.height(), SheetLayout.BORDER);
        int left = sheet.left() + SheetLayout.BORDER;
        int right = left + SheetLayout.STRIP;
        int top = sheet.top() + SheetLayout.BORDER;
        int bottom = sheet.top() + sheet.height() - SheetLayout.BORDER;
        graphics.fill(left, top, right, bottom, BookStyle.SLOT_INSIDE);
        graphics.fill(right - 1, top, right, bottom, BookStyle.RULE);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        SheetLayout sheet = sheet();
        BookCanvas frame = new BookCanvas(graphics, font, mouseX, mouseY);
        if (help.open()) {
            HelpPage.draw(frame, sheet, help, facts);
        } else {
            tab.draw(frame, sheet);
        }
        HelpPage.mark(frame, sheet, help, this::help);
        strip(frame, sheet);
        frame.drawTip();
        canvas = frame;
    }

    /** The tabs: the open one is paper like the sheet, with a red edge. */
    private void strip(BookCanvas canvas, SheetLayout sheet) {
        GuiGraphics graphics = canvas.graphics;
        int x = sheet.left() + SheetLayout.BORDER;
        for (int i = 0; i < tabs.size(); i++) {
            BookTab one = tabs.get(i);
            int index = i;
            int y = sheet.tabY(i);
            if (one == tab) {
                graphics.fill(x, y, x + SheetLayout.STRIP, y + SheetLayout.TAB_HEIGHT, BookStyle.PAPER);
                graphics.fill(x, y, x + 2, y + SheetLayout.TAB_HEIGHT, 0xFF000000 | BookStyle.TITLE);
                BookStyle.rule(graphics, x, y, SheetLayout.STRIP);
                BookStyle.rule(graphics, x, y + SheetLayout.TAB_HEIGHT - 1, SheetLayout.STRIP);
            }
            BookStyle.mark(graphics, one.icon(), x + 4, y + 3, ICON);
            if (one.fresh()) {
                BookStyle.star(graphics, x + 4 + ICON + 2, y + 2);
            }
            if (canvas.over(x, y, SheetLayout.STRIP, SheetLayout.TAB_HEIGHT)) {
                canvas.tipAt(sheet.tabTip(i, font.width(one.title())), one.title());
            }
            canvas.onClick(x, y, SheetLayout.STRIP, SheetLayout.TAB_HEIGHT, () -> choose(index));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || canvas == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        // A click beside the search field leaves it; one on it takes it again.
        setFocused(null);
        return canvas.clicked(mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return canvas != null && canvas.wheel(mouseX, mouseY, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
            return help.close() || tab.escape() || super.keyPressed(key, scanCode, modifiers);
        }
        if (getFocused() instanceof EditBox field && field.canConsumeInput()) {
            // Every key is the field's while it is typed in: the inventory key writes its letter.
            field.keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
