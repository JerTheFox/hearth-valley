package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** "Needed: Ink Sac ×6": neither the name nor the number may break off at the end of a line. */
class NeedTest {
    @Test
    void theNameAndTheNumberStayTogether() throws Exception {
        together(Need.THING);
        together(Need.TARGET);
    }

    private void together(String key) throws Exception {
        var words = (TranslatableContents) new Need(key, Component.literal("Ink Sac"), 6, ItemStack.EMPTY).words().getContents();
        assertArrayEquals(new Object[] {"Ink\u00a0Sac", 6, 0}, words.getArgs());
        for (String code : new String[] {"en_us", "ru_ru"}) {
            try (var in = getClass().getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json")) {
                String text = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().get(words.getKey()).getAsString();
                String thing = text.substring(text.indexOf("%1$s"));
                assertTrue(thing.contains("×%2$s"), code);
                assertFalse(thing.contains(" "), code + ": " + text);
                assertEquals(1, text.chars().filter(letter -> letter == ' ').count(), code);
            }
        }
    }

    @Test
    void ofSeveralNamesEachStaysWhole() {
        var words = (TranslatableContents) Need.who("Anna B. Smith, Bert C. Jones").words().getContents();
        assertEquals("Anna\u00a0B.\u00a0Smith, Bert\u00a0C.\u00a0Jones", words.getArgs()[0]);
    }

    /** Several things that don't stack are one icon with a number, and the window is sent and saved with it. */
    @Test
    void severalThatDontStackCanBeSent() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var ops = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY)
                .createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        Need need = Need.thing(new ItemStack(net.minecraft.world.item.Items.MILK_BUCKET, 3));
        Need read = Need.CODEC.parse(ops, Need.CODEC.encodeStart(ops, need).getOrThrow()).getOrThrow();
        assertEquals(3, read.count());
        assertEquals(3, read.icon().getCount());
    }
}
