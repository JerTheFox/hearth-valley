package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.mojang.serialization.MapCodec;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.calendar.HolidayBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlockEntity;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** HV-25: a holiday's block with nothing but what all of them share, for {@link BuilderCheck} and {@link BlockCheck}; the mod itself has none yet. */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class SignedBlock extends HolidayBlock {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "dev_signed");
    static SignedBlock block;
    private static BlockEntityType<HolidayBlockEntity> type;

    private SignedBlock(Properties properties) {
        super(properties);
    }

    /** Its item. */
    private static final class Signed extends BlockItem implements HolidayItem {
        private Signed() {
            super(block, new Properties().stacksTo(1));
        }
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> {
            block = new SignedBlock(BlockBehaviour.Properties.of().instabreak());
            helper.register(ID, block);
        });
        event.register(Registries.ITEM, helper -> helper.register(ID, new Signed()));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> {
            type = BlockEntityType.Builder.of((pos, state) -> new HolidayBlockEntity(type, pos, state), block).build(null);
            helper.register(ID, type);
        });
    }

    /** Only by whoever put it down, as a gift's box. */
    @Override
    protected boolean breaks(Player player, HolidayNote note) {
        return player.getUUID().equals(note.mayor());
    }

    @Override
    public List<Component> label(BlockState state, HolidayNote note) {
        return List.of(Component.literal(note.name("name")), note.date().copy().withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SignedBlock::new);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HolidayBlockEntity(type, pos, state);
    }
}
