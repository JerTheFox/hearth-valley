package me.bytefox.hearthvalley.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** {@code box-look}: the outline of a gift box, open and tied up, turned every way, and what flies off it when it is hit and broken. */
final class BoxLook {
    private static final String HOLIDAY = "hearthvalley:gift_box";
    private static final String ANY_DAY = "hearthvalley:present_box";

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(20, 60, () -> { });
    private BlockPos at;
    private String block = HOLIDAY;

    BoxLook() {
        steps.scene("outline", this::outline);
        steps.scene("breaks", this::breaks);
        steps.scene("present", this::present);
        steps.scene("not-yours", this::notYours);
        steps.scene("tooltip", this::tooltip);
    }

    private void server(String command) {
        minecraft.player.connection.sendCommand(command);
    }

    private void place(String state, Vec3 from) {
        steps.add(() -> {
            if (at == null) {
                // High over the houses, on a floor of its own.
                at = minecraft.player.blockPosition().atY(150);
                server("gamerule sendCommandFeedback false");
                server("gamemode creative");
                server("time set noon");
                server("gamerule doDaylightCycle false");
                server("fill " + where(at.offset(-4, -1, -4)) + " " + where(at.offset(4, -1, 4)) + " minecraft:stone");
            }
            server("setblock " + where(at) + " air");
            // One no holiday signed drops as an item.
            server("kill @e[type=item,distance=..40]");
            server("setblock " + where(at) + " " + block + "[" + state + "]");
            server("tp @s " + (at.getX() + 0.5 + from.x) + " " + (at.getY() + from.y) + " " + (at.getZ() + 0.5 + from.z));
            minecraft.player.getAbilities().flying = from.y > 0;
            return true;
        });
        steps.add(() -> {
            minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(at).add(0, 0.3, 0));
            minecraft.gui.getChat().clearMessages(false);
            return minecraft.level.getBlockState(at).toString().contains("gift_box") || minecraft.level.getBlockState(at).toString().contains("present_box");
        });
        steps.add(() -> minecraft.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(at));
    }

    private static String where(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }

    private void outline() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean full : new boolean[] {false, true}) {
                String state = "facing=" + facing.getName() + ",full=" + full;
                String name = facing.getName() + (full ? "-closed" : "-open");
                place(state, new Vec3(1.2, 0, 1.4));
                steps.snap(name + "-1");
                place(state, new Vec3(-1.2, 0, -1.4));
                steps.snap(name + "-2");
            }
        }
    }

    private void breaks() {
        steps.calm();
        for (boolean full : new boolean[] {false, true}) {
            String name = full ? "closed" : "open";
            place("facing=south,full=" + full, new Vec3(0, 0, 2));
            steps.add(() -> {
                for (int i = 0; i < 8; i++) {
                    minecraft.particleEngine.addBlockHitEffects(at, (BlockHitResult) minecraft.hitResult);
                }
                return true;
            });
            steps.film(name + "-hit", 5, 1, () -> true);
            place("facing=south,full=" + full, new Vec3(0, 0, 2));
            steps.add(() -> {
                LiveRunsClient.report("particles before: {}", minecraft.particleEngine.countParticles());
                return true;
            });
            steps.film(name + "-broken", 6, 1, () -> {
                minecraft.gameMode.destroyBlock(at);
                return true;
            });
            steps.add(() -> {
                LiveRunsClient.report("particles: {}", minecraft.particleEngine.countParticles());
                return minecraft.level.getBlockState(at).isAir();
            });
        }
    }

    /** A gift box for any day before the player, in survival, with so many things in hand. */
    private void anyDay(String item) {
        steps.add(() -> {
            block = ANY_DAY;
            return true;
        });
        steps.calm();
        place("facing=south,full=false", new Vec3(0, 0, 3.5));
        steps.add(() -> {
            server("gamemode survival");
            server("clear @s");
            server("item replace entity @s hotbar.0 with " + item);
            minecraft.player.getInventory().selected = 0;
            return true;
        });
        steps.add(() -> !minecraft.player.getMainHandItem().isEmpty());
    }

    private boolean tied() {
        return minecraft.level.getBlockState(at).getValue(me.bytefox.hearthvalley.box.GiftBoxes.FULL);
    }

    private void click() {
        minecraft.gameMode.useItemOn(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(at.getCenter(), Direction.UP, at, false));
    }

    private boolean flies() {
        return !minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(3)).isEmpty();
    }

    private void present() {
        anyDay("minecraft:diamond 5");
        steps.shot("empty");
        steps.add(() -> {
            click();
            return true;
        });
        steps.add(this::tied);
        steps.shot("tied");
        steps.add(() -> {
            if (minecraft.player.getMainHandItem().getCount() != 4) {
                steps.fail("in the hand " + minecraft.player.getMainHandItem());
            }
            click();
            return true;
        });
        steps.film("flies", 45, 60, this::flies);
        steps.shot("lies");
        steps.add(() -> {
            if (tied() || !flies()) {
                steps.fail("open " + !tied() + ", the thing lies there " + flies());
            }
            return true;
        });
    }

    private void notYours() {
        anyDay("minecraft:diamond 5");
        steps.add(() -> {
            minecraft.player.connection.sendChat(PresentTricks.ASK + where(at));
            minecraft.player.getInventory().selected = 4;
            return true;
        });
        steps.add(this::tied);
        // The server hears that they sneak a tick later.
        steps.add(() -> {
            minecraft.options.keyShift.setDown(true);
            return minecraft.player.isShiftKeyDown();
        });
        steps.add(() -> true);
        steps.shot("hint", () -> {
            minecraft.options.keyShift.setDown(true);
            click();
            return true;
        });
        steps.add(() -> {
            minecraft.options.keyShift.setDown(false);
            if (!tied() || flies()) {
                steps.fail("a stranger's box opened");
            }
            return true;
        });
    }

    private void tooltip() {
        anyDay(ANY_DAY + " 3");
        steps.shot("words", () -> {
            if (!(minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) {
                minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
            }
            var screen = (net.minecraft.client.gui.screens.inventory.InventoryScreen) minecraft.screen;
            var slot = screen.getMenu().getSlot(36);
            BookDriver.point(minecraft, screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
            return true;
        });
        steps.add(() -> {
            minecraft.setScreen(null);
            BookDriver.noMouse(minecraft);
            return true;
        });
    }

    boolean tick() {
        return steps.tick();
    }
}
