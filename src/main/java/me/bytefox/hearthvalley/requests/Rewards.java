package me.bytefox.hearthvalley.requests;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** What a request is worth besides the friendship: settled as it is asked, given as it is handed in. */
public interface Rewards {
    Rewards NONE = new Rewards() {
        @Override
        public CompoundTag promise(Request request, ICitizenData author) {
            return new CompoundTag();
        }

        @Override
        public void give(Request request, ICitizenData author, ServerPlayer player) {
        }
    };

    /** What is promised; kept with the request as {@link Request#reward}. */
    CompoundTag promise(Request request, ICitizenData author);

    /** Called once for a request, after its state says it is handed in. */
    void give(Request request, ICitizenData author, ServerPlayer player);
}
