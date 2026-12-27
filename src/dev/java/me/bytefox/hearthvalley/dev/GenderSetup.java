package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.book.MayorBookItem;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The server's part of {@link GenderCheck}, apart from it: a server can't load a class with client fields. */
final class GenderSetup {
    static final String COUPLE = "[live run] couple: ";
    private static final double DISTANCE = 6;
    private static final double APART = 5;

    private GenderSetup() {
    }

    /** A grown man and a grown woman held side by side in front of the player, the book in the player's hand. */
    static Runnable start(ServerPlayer player, IColony colony) {
        ICitizenData man = someone(colony, false);
        ICitizenData woman = someone(colony, true);
        if (man == null || woman == null) {
            LiveRuns.report("FAIL, no man or no woman loaded");
            return () -> { };
        }
        player.getInventory().setItem(player.getInventory().selected, new ItemStack(MayorBookItem.BOOK.get()));
        Vec3 look = player.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 middle = player.position().add(look.scale(DISTANCE));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, middle.add(0, 2, 0));
        LiveRuns.report("man {} {}, woman {} {}", man.getId(), man.getName(), woman.getId(), woman.getName());
        player.sendSystemMessage(Component.literal(COUPLE + man.getId() + "|" + man.getName() + "|" + woman.getId() + "|" + woman.getName()));
        int[] wait = {0};
        return () -> {
            if (wait[0]++ % 5 == 0) {
                hold(man, middle.add(side.scale(-APART / 2)));
                hold(woman, middle.add(side.scale(APART / 2)));
            }
        };
    }

    private static ICitizenData someone(IColony colony, boolean female) {
        return colony.getCitizenManager().getCitizens().stream()
                .filter(c -> c.isFemale() == female && !c.isChild() && c.getEntity().isPresent()).findFirst().orElse(null);
    }

    private static void hold(ICitizenData citizen, Vec3 at) {
        citizen.getEntity().ifPresent(body -> {
            body.getNavigation().stop();
            if (body.position().distanceTo(at) > 0.3) {
                body.teleportTo(at.x, at.y, at.z);
            }
        });
    }
}
