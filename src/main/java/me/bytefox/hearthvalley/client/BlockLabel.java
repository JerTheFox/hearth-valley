package me.bytefox.hearthvalley.client;

import java.util.List;

import me.bytefox.hearthvalley.calendar.HolidayBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Under the crosshair, what is written on a holiday's block the player looks at within reach. */
final class BlockLabel {
    /** Below the middle of the screen, clear of the crosshair and the sword's gauge under it. */
    private static final int BELOW = 18;
    private static final int LINE = 10;
    private static final int WIDEST = 200;

    private BlockLabel() {
    }

    static void render(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.options.hideGui || minecraft.screen != null || !minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        List<FormattedCharSequence> lines = lines(minecraft.level, minecraft.hitResult).stream()
                .flatMap(line -> minecraft.font.split(line, WIDEST).stream()).toList();
        if (lines.isEmpty()) {
            return;
        }
        int wide = lines.stream().mapToInt(minecraft.font::width).max().orElse(0);
        int middle = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + BELOW;
        graphics.fill(middle - wide / 2 - 4, y - 3, middle + (wide + 1) / 2 + 4, y + lines.size() * LINE + 1,
                minecraft.options.getBackgroundColor(0.5F));
        for (FormattedCharSequence line : lines) {
            graphics.drawString(minecraft.font, line, middle - minecraft.font.width(line) / 2, y, 0xFFFFFFFF);
            y += LINE;
        }
    }

    /** Nothing for any other block and for one nobody signed. */
    static List<Component> lines(BlockGetter level, HitResult looked) {
        if (!(looked instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return List.of();
        }
        BlockState state = level.getBlockState(hit.getBlockPos());
        return state.getBlock() instanceof HolidayBlock block && level.getBlockEntity(hit.getBlockPos()) instanceof HolidayBlockEntity signed
                ? signed.note().map(note -> block.label(state, note)).orElse(List.of()) : List.of();
    }
}
