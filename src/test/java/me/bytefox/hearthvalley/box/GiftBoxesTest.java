package me.bytefox.hearthvalley.box;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

/** The box's outline goes by its model, whichever way it is turned. */
class GiftBoxesTest {
    private static final String ASSETS = "/assets/hearthvalley/";

    private static JsonObject read(String path) throws Exception {
        try (var in = new InputStreamReader(GiftBoxesTest.class.getResourceAsStream(ASSETS + path + ".json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    /** What the model is made of but for its bow, two sheets set askew. */
    private static VoxelShape model(String name, int turned) throws Exception {
        VoxelShape shape = Shapes.empty();
        for (JsonElement one : read("models/block/" + name).getAsJsonArray("elements")) {
            JsonObject element = one.getAsJsonObject();
            if (element.has("rotation")) {
                continue;
            }
            double[] box = new double[6];
            JsonArray from = element.getAsJsonArray("from");
            JsonArray to = element.getAsJsonArray("to");
            for (int i = 0; i < 3; i++) {
                box[i] = from.get(i).getAsDouble();
                box[i + 3] = to.get(i).getAsDouble();
            }
            for (int quarter = 0; quarter < turned / 90; quarter++) {
                box = new double[] {16 - box[5], box[1], box[0], 16 - box[2], box[4], box[3]};
            }
            shape = Shapes.or(shape, Shapes.box(box[0] / 16, box[1] / 16, box[2] / 16, box[3] / 16, box[4] / 16, box[5] / 16));
        }
        return shape;
    }

    @Test
    void theOutlineIsTheModels() throws Exception {
        JsonObject variants = read("blockstates/gift_box").getAsJsonObject("variants");
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean full : new boolean[] {false, true}) {
                String state = "facing=" + facing.getName() + ",full=" + full;
                JsonObject variant = variants.getAsJsonObject(state);
                VoxelShape model = model(variant.get("model").getAsString().replace("hearthvalley:block/", ""), variant.has("y") ? variant.get("y").getAsInt() : 0);
                assertFalse(Shapes.joinIsNotEmpty(model, GiftBoxes.shape(facing, full), BooleanOp.NOT_SAME), state);
            }
        }
    }

    @Test
    void itsCrumbsAreCardboard() throws Exception {
        for (String name : new String[] {"gift_box_open", "gift_box_closed"}) {
            String particle = read("models/block/" + name).getAsJsonObject("textures").get("particle").getAsString();
            var image = ImageIO.read(GiftBoxesTest.class.getResourceAsStream(ASSETS + "textures/" + particle.replace("hearthvalley:", "") + ".png"));
            assertEquals(16, image.getWidth());
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    int color = image.getRGB(x, y);
                    assertEquals(255, color >>> 24, "see-through at " + x + " " + y);
                    // Neither the ribbon nor the dark inside.
                    assertTrue((color >> 8 & 255) > 100, "not cardboard at " + x + " " + y);
                }
            }
        }
    }
}
