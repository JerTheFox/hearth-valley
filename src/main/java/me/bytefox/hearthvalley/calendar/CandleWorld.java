package me.bytefox.hearthvalley.calendar;

import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;

/** The candles and whoever comes to them, as the world has them now. Nothing is loaded to look at any of it. */
public interface CandleWorld extends Errand {
    /** {@code FAR} when its place isn't loaded, {@code GONE} when something else is there. */
    enum Candle {
        FAR,
        GONE,
        OUT,
        LIT
    }

    /** A place in the colony's own dimension. */
    Candle look(IColony colony, BlockPos at);

    void light(IColony colony, BlockPos at);
}
