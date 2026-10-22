package Tequilacat.KaleidoscopeSculk.item;

import com.github.ysbbbbbb.kaleidoscopecookery.api.event.SickleHarvestEvent;
import com.github.ysbbbbbb.kaleidoscopecookery.block.crop.RiceCropBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.block.crop.TeaTreeBlock;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModEnchantments;
import com.github.ysbbbbbb.kaleidoscopecookery.init.tag.TagMod;
import com.github.ysbbbbbb.kaleidoscopecookery.item.SickleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.SimpleTier;
import Tequilacat.KaleidoscopeSculk.register.ModItems;

import java.util.List;

public class SculkBoneSickleItem extends SickleItem {
    private static final Tier SCULK_BONE_SICKLE_TIER = new SimpleTier(
            BlockTags.INCORRECT_FOR_STONE_TOOL,
            3000,
            5.0F,
            0.0F,
            12,
            () -> Ingredient.of(ModItems.ANCIENT_BONE_FRAGMENT.get())
    );

    private static final int HARVEST_RADIUS_XZ = 4;
    private static final int HARVEST_HEIGHT = 3;
    /** Max level of the Cookery Sweep enchantment used to widen the harvest area. */
    private static final int MAX_SWEEP_LEVEL = 3;

    public SculkBoneSickleItem() {
        super(SCULK_BONE_SICKLE_TIER,
                new Item.Properties()
                        .durability(3000)
                        .attributes(SwordItem.createAttributes(SCULK_BONE_SICKLE_TIER, 6.0F, -1.6F)));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return super.useOn(context);
        }
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }

        BlockPos clickedPos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();

        // Cookery 1.6+: the Sweep enchantment widens the harvest area, same as the vanilla Cookery sickle.
        int sweepLevel = Math.min(getSweepLevel(level, stack), MAX_SWEEP_LEVEL);
        int radiusXZ = HARVEST_RADIUS_XZ + sweepLevel;

        int centerX = clickedPos.getX();
        int centerY = clickedPos.getY();
        int centerZ = clickedPos.getZ();

        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        for (int x = -radiusXZ; x <= radiusXZ; x++) {
            for (int y = 0; y <= HARVEST_HEIGHT; y++) {
                for (int z = -radiusXZ; z <= radiusXZ; z++) {
                    mutablePos.set(centerX + x, centerY + y, centerZ + z);
                    harvest(level, player, stack, mutablePos);
                }
            }
        }

        serverLevel.playSound(null,
                player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(),
                1.0F, 1.0F);
        player.sweepAttack();
        stack.hurtAndBreak(durabilityCost(sweepLevel), player, EquipmentSlot.MAINHAND);
        player.getCooldowns().addCooldown(this, 7);
        return InteractionResult.SUCCESS;
    }

    /**
     * Cookery 1.6+: the Sweep enchantment costs a fixed durability amount per level (1 / 2 / 4 / 8),
     * independent of how many blocks were actually harvested.
     */
    private static int durabilityCost(int sweepLevel) {
        return switch (sweepLevel) {
            case 1 -> 2;
            case 2 -> 4;
            case 3 -> 8;
            default -> 1;
        };
    }

    /**
     * Reads the level of the Cookery Sweep enchantment from the held sickle.
     */
    private static int getSweepLevel(Level level, ItemStack stack) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (enchantments.isEmpty()) {
            return 0;
        }
        return level.registryAccess()
                .registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(ModEnchantments.SWEEP)
                .map(enchantments::getLevel)
                .orElse(0);
    }

    private boolean harvest(Level level, Player player, ItemStack stack, BlockPos pos) {
        BlockState blockState = level.getBlockState(pos);
        if (blockState.isAir()) {
            return false;
        }
        if (!level.mayInteract(player, pos)) {
            return false;
        }
        if (blockState.is(TagMod.SICKLE_HARVEST_BLACKLIST)) {
            return false;
        }

        Block block = blockState.getBlock();
        BlockPos targetPos = pos.immutable();

        SickleHarvestEvent event = new SickleHarvestEvent(player, stack, targetPos, blockState);
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
            return event.isCostDurability();
        }

        if (block instanceof TeaTreeBlock teaTreeBlock) {
            if (teaTreeBlock.isMaxAge(blockState)) {
                teaTreeBlock.playerDestroy(level, player, targetPos, blockState, null, ItemStack.EMPTY);
                level.setBlock(targetPos, teaTreeBlock.getStateForAge(0), Block.UPDATE_ALL);
                level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, targetPos, Block.getId(blockState));
                return true;
            }
            return false;
        }

        if (block instanceof CropBlock cropBlock) {
            if (block instanceof RiceCropBlock) {
                int position = blockState.getValue(RiceCropBlock.LOCATION);
                targetPos = targetPos.below(position);
                blockState = level.getBlockState(targetPos);
            }
            if (cropBlock.isMaxAge(blockState)) {
                cropBlock.playerDestroy(level, player, targetPos, blockState, null, ItemStack.EMPTY);
                BlockState stateForAge = cropBlock.getStateForAge(0);
                BooleanProperty waterlogged = BlockStateProperties.WATERLOGGED;
                if (stateForAge.hasProperty(waterlogged)) {
                    stateForAge = stateForAge.setValue(waterlogged, blockState.getValue(waterlogged));
                }
                level.setBlock(targetPos, stateForAge, Block.UPDATE_ALL);
                level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, targetPos, Block.getId(blockState));
                return true;
            }
            return false;
        }

        if (block instanceof BushBlock && player instanceof ServerPlayer serverPlayer) {
            serverPlayer.gameMode.destroyBlock(targetPos);
            level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, targetPos, Block.getId(blockState));
            return true;
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.kaleidoscope_sculk.sculk_bone_sickle").withStyle(ChatFormatting.GRAY));
    }
}
