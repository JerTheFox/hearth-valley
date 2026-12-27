package me.bytefox.hearthvalley.care;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** What a friend's care does in the world, all on the spot: hearts, a cure, a meal, armour mended, an effect. */
class CareHandsTest {
    private static final CareTable.Effect HASTE = new CareTable.Effect("minecraft:haste", 1);
    private static final int MINUTE = 1200;

    private final CareHands hands = new CareHands();
    private final FoodData food = new FoodData();
    private ServerPlayer player;
    private ICitizenData kim;

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        player = mock(ServerPlayer.class);
        when(player.getMaxHealth()).thenReturn(20f);
        when(player.getFoodData()).thenReturn(food);
        when(player.getActiveEffects()).thenReturn(List.of());
        when(player.canBeAffected(any())).thenReturn(true);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            when(player.getItemBySlot(slot)).thenReturn(ItemStack.EMPTY);
        }
        kim = mock(ICitizenData.class);
        when(kim.getName()).thenReturn("Kim Lee");
    }

    private boolean help(Help help) {
        return hands.help(player, kim, help);
    }

    /** The line over the hotbar names the helper and says what they did. */
    private void told(String kind) {
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(player).displayClientMessage(message.capture(), eq(true));
        TranslatableContents contents = (TranslatableContents) message.getValue().getContents();
        assertEquals("hearthvalley.care." + kind, contents.getKey());
        assertEquals("Kim Lee", contents.getArgs()[0]);
    }

    private void has(Holder<MobEffect> effect, int ticks, int amplifier) {
        when(player.getEffect(effect)).thenReturn(new MobEffectInstance(effect, ticks, amplifier));
    }

    @Test
    void heartsComeBack() {
        assertTrue(help(new Help("heal", 4, false, null, 0)));
        verify(player).heal(8f);
        told("heal");
    }

    @Test
    void withMoreThanTenHeartsTheShareIsTheSame() {
        when(player.getMaxHealth()).thenReturn(60f);
        help(new Help("bandage", 1, false, null, 0));
        verify(player).heal(6f);
    }

    @Test
    void withFewerHeartsAHeartIsAHeart() {
        when(player.getMaxHealth()).thenReturn(10f);
        help(new Help("potion", 2, false, null, 0));
        verify(player).heal(4f);
    }

    @Test
    void aHealerCuresAllTheGamesHarmButNotAnotherMods() {
        Holder<MobEffect> curse = Holder.direct(new MobEffect(MobEffectCategory.HARMFUL, 0) {
        });
        when(player.getActiveEffects()).thenReturn(List.of(new MobEffectInstance(MobEffects.POISON, 200),
                new MobEffectInstance(MobEffects.WEAKNESS, 200), new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200),
                new MobEffectInstance(curse, 200)));
        assertTrue(help(new Help("cure", 4, true, null, 0)));
        verify(player).removeEffect(MobEffects.POISON);
        verify(player).removeEffect(MobEffects.WEAKNESS);
        verify(player, never()).removeEffect(MobEffects.MOVEMENT_SPEED);
        verify(player, never()).removeEffect(curse);
        verify(player).heal(8f);
        told("cure");
    }

    @Test
    void anotherCureTakesPoisonAndWitherOnly() {
        when(player.getActiveEffects()).thenReturn(List.of(new MobEffectInstance(MobEffects.POISON, 200),
                new MobEffectInstance(MobEffects.WITHER, 200), new MobEffectInstance(MobEffects.WEAKNESS, 200)));
        assertTrue(help(new Help("cure", 0, false, null, 0)));
        verify(player).removeEffect(MobEffects.POISON);
        verify(player).removeEffect(MobEffects.WITHER);
        verify(player, never()).removeEffect(MobEffects.WEAKNESS);
        verify(player, never()).heal(anyFloat());
        told("cure");
    }

    @Test
    void witherIsNoPoison() {
        when(player.hasEffect(MobEffects.WITHER)).thenReturn(true);
        when(player.getActiveEffects()).thenReturn(List.of(new MobEffectInstance(MobEffects.WITHER, 200)));
        help(new Help("cure", 0, false, null, 0));
        told("wither");
    }

    @Test
    void theLineNamesTheEffectAndHowLongItLasts() {
        help(Help.effect("cheer", new CareTable.Effect("minecraft:jump_boost", 2), 8));
        ArgumentCaptor<Component> message = ArgumentCaptor.forClass(Component.class);
        verify(player).displayClientMessage(message.capture(), eq(true));
        TranslatableContents contents = (TranslatableContents) message.getValue().getContents();
        assertEquals("hearthvalley.care.cheer", contents.getKey());
        assertEquals("Kim Lee", contents.getArgs()[0]);
        assertEquals("Jump Boost II", ((Component) contents.getArgs()[1]).getString());
        assertEquals(8, contents.getArgs()[2]);
    }

    @Test
    void aMealIsEatenOnTheSpot() {
        food.setFoodLevel(6);
        food.setSaturation(1);
        assertTrue(help(Help.of("food")));
        assertEquals(14, food.getFoodLevel());
        assertEquals(1f, food.getSaturationLevel());
        verify(player, never()).getInventory();
        told("food");
        food.setFoodLevel(15);
        help(Help.of("food"));
        assertEquals(20, food.getFoodLevel());
        assertFalse(help(Help.of("food")), "full");
    }

    private ItemStack wears(EquipmentSlot slot, net.minecraft.world.item.Item item, double wear) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue((int) (stack.getMaxDamage() * wear));
        when(player.getItemBySlot(slot)).thenReturn(stack);
        return stack;
    }

    @Test
    void aSmithMendsWornArmourALittle() {
        ItemStack chest = wears(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE, 0.5);
        int before = chest.getDamageValue();
        ItemStack helmet = wears(EquipmentSlot.HEAD, Items.IRON_HELMET, 0.05);
        ItemStack boots = wears(EquipmentSlot.FEET, Items.IRON_BOOTS, 0);
        ItemStack sword = wears(EquipmentSlot.MAINHAND, Items.IRON_SWORD, 0.5);
        int blade = sword.getDamageValue();
        assertTrue(help(Help.of("repair")));
        assertEquals(before - (int) Math.ceil(chest.getMaxDamage() * 0.1), chest.getDamageValue(), "a tenth of the wear");
        assertEquals(0, helmet.getDamageValue(), "all of it while they are at it");
        assertEquals(0, boots.getDamageValue());
        assertEquals(blade, sword.getDamageValue(), "armour only");
        told("repair");
    }

    @Test
    void aSmithLeavesScratchesAndWingsAlone() {
        ItemStack helmet = wears(EquipmentSlot.HEAD, Items.IRON_HELMET, 0.2);
        int scratches = helmet.getDamageValue();
        ItemStack wings = wears(EquipmentSlot.CHEST, Items.ELYTRA, 0.9);
        int torn = wings.getDamageValue();
        assertFalse(help(Help.of("repair")));
        assertEquals(scratches, helmet.getDamageValue());
        assertEquals(torn, wings.getDamageValue());
        verify(player, never()).displayClientMessage(any(Component.class), anyBoolean());
    }

    private MobEffectInstance given() {
        ArgumentCaptor<MobEffectInstance> given = ArgumentCaptor.forClass(MobEffectInstance.class);
        verify(player).addEffect(given.capture());
        return given.getValue();
    }

    @Test
    void anEffectLastsAsLongAsSaid() {
        assertTrue(help(Help.effect("boost", new CareTable.Effect("minecraft:jump_boost", 2), 5)));
        assertTrue(given().is(MobEffects.JUMP));
        assertEquals(5 * MINUTE, given().getDuration());
        assertEquals(1, given().getAmplifier(), "the second level");
    }

    @Test
    void theSameEffectWithAMinuteLeftIsEnough() {
        has(MobEffects.DIG_SPEED, MINUTE, 0);
        assertFalse(hands.takes(player, HASTE));
        assertFalse(help(Help.effect("boost", HASTE, 5)));
        has(MobEffects.DIG_SPEED, MobEffectInstance.INFINITE_DURATION, 0);
        assertFalse(help(Help.effect("boost", HASTE, 5)));
        verify(player, never()).addEffect(any());
        has(MobEffects.DIG_SPEED, MINUTE - 1, 0);
        assertTrue(hands.takes(player, HASTE));
        assertTrue(help(Help.effect("boost", HASTE, 5)), "it runs out soon");
    }

    /** The game answers false when it keeps ours for after the stronger one. */
    @Test
    void aBeaconsStrongerEffectIsNoHindrance() {
        has(MobEffects.DIG_SPEED, 340, 1);
        when(player.addEffect(any())).thenReturn(false);
        assertTrue(help(Help.effect("boost", HASTE, 5)));
        verify(player).addEffect(any());
    }

    @Test
    void whatTheGameOrAModRefusesIsNotGiven() {
        when(player.canBeAffected(any())).thenReturn(false);
        assertFalse(hands.takes(player, HASTE));
        assertFalse(help(Help.effect("boost", HASTE, 5)));
        assertFalse(help(Help.effect("boost", new CareTable.Effect("nomod:luck", 1), 5)), "an effect nobody knows");
        verify(player, never()).addEffect(any());
    }

    @Test
    void whoIsNearIsMeasuredFromTheirBodies() {
        IColony colony = mock(IColony.class, Mockito.RETURNS_DEEP_STUBS);
        ICitizenData near = body(3, 4, true);
        ICitizenData dead = body(1, 1, false);
        ICitizenData away = mock(ICitizenData.class);
        when(away.getEntity()).thenReturn(Optional.empty());
        when(colony.getCitizenManager().getCitizens()).thenReturn(List.of(near, dead, away));
        List<Care.Near> found = CareHands.nearby(colony, player);
        assertEquals(1, found.size(), "the dead and the unloaded aren't near");
        assertEquals(near, found.get(0).citizen());
        assertEquals(5.0, found.get(0).distance(), 1e-9);
        assertFalse(found.get(0).sees().getAsBoolean(), "a wall between them");
        when(near.getEntity().orElseThrow().hasLineOfSight(player)).thenReturn(true);
        assertTrue(found.get(0).sees().getAsBoolean());
    }

    private ICitizenData body(double dx, double dz, boolean alive) {
        AbstractEntityCitizen entity = mock(AbstractEntityCitizen.class);
        when(entity.isAlive()).thenReturn(alive);
        when(entity.distanceToSqr(player)).thenReturn(dx * dx + dz * dz);
        ICitizenData citizen = mock(ICitizenData.class);
        Mockito.<Optional<? extends AbstractEntityCitizen>>when(citizen.getEntity()).thenReturn(Optional.of(entity));
        return citizen;
    }
}
