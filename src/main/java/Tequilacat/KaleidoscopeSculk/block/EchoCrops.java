package Tequilacat.KaleidoscopeSculk.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import Tequilacat.KaleidoscopeSculk.register.ModBlocks;
import Tequilacat.KaleidoscopeSculk.register.ModItems;

import java.util.ArrayList;
import java.util.List;

/**
 * Echo crop: {@link Bottom} is the crop body planted on a sculk catalyst,
 * {@link Top} is the crown that grows once mature (invisible; used for checks and secondary breaking).
 */
public final class EchoCrops {

    private EchoCrops() {
    }

    /**
     * Harvest loot shared by both halves of a mature plant: 1-2 echo seeds plus one sculk pineapple.
     * Breaking either the lower block or the upper block yields the same drops.
     */
    private static List<ItemStack> matureDrops(Level level) {
        int seedCount = 1 + level.random.nextInt(2);
        List<ItemStack> drops = new ArrayList<>();
        drops.add(new ItemStack(ModItems.ECHO_SEED.get(), seedCount));
        drops.add(new ItemStack(ModItems.SCULK_PINAPPLE.get()));
        return drops;
    }

    public static class Bottom extends CropBlock {

        public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 7);
        private static final int MATURE_AGE = 7;
        private static final int RESET_AGE = 0;

        /**
         * Follows the vanilla crop / Cookery rice convention: the outline grows with the age and only
         * reaches the full block height once mature, so young plants can be walked through.
         * The footprint stays 0-16 because the Blockbench model is a pair of 45-degree crossed planes
         * that span the block corner to corner.
         */
        private static final VoxelShape[] SHAPE_BY_AGE = new VoxelShape[]{
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 2.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 4.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 6.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 8.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 10.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 12.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 14.0D, 16.0D),
                Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D)
        };

        public Bottom(Properties properties) {
            super(properties);
            this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
        }

        @Override
        public IntegerProperty getAgeProperty() {
            return AGE;
        }

        @Override
        public int getMaxAge() {
            return MATURE_AGE;
        }

        @Override
        protected ItemLike getBaseSeedId() {
            return ModItems.ECHO_SEED.get();
        }

        @Override
        public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos,
                                           Player player) {
            return new ItemStack(ModItems.SCULK_PINAPPLE.get());
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(AGE);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE_BY_AGE[state.getValue(this.getAgeProperty())];
        }

        @Override
        protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
            return state.is(Blocks.SCULK_CATALYST);
        }

        private static boolean isOnValidSoil(BlockGetter level, BlockPos pos) {
            return level.getBlockState(pos.below()).is(Blocks.SCULK_CATALYST);
        }

        private static void destroyTopIfPresent(Level level, BlockPos pos) {
            BlockPos abovePos = pos.above();
            if (level.getBlockState(abovePos).getBlock() instanceof Top) {
                level.destroyBlock(abovePos, false);
            }
        }

        @Override
        public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            return isOnValidSoil(level, pos);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                    BlockPos neighborPos, boolean isMoving) {
            if (!isOnValidSoil(level, pos)) {
                destroyPlant(level, pos, state);
            }
            super.neighborChanged(state, level, pos, neighborBlock, neighborPos, isMoving);
        }

        @Override
        public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (!isOnValidSoil(level, pos)) {
                destroyPlant(level, pos, state);
                return;
            }

            int currentAge = state.getValue(AGE);

            if (currentAge < MATURE_AGE) {
                float growthChance = getGrowthSpeed(state, level, pos);
                if (random.nextInt((int) (25.0F / growthChance) + 1) == 0) {
                    int newAge = currentAge + 1;
                    level.setBlock(pos, state.setValue(AGE, newAge), 2);

                    if (newAge >= MATURE_AGE) {
                        createTopBlock(level, pos);
                    }
                }
            }
        }

        private void createTopBlock(ServerLevel level, BlockPos pos) {
            BlockPos abovePos = pos.above();
            if (level.isEmptyBlock(abovePos)) {
                level.setBlock(abovePos, ModBlocks.ECHO_CROP_TOP.get().defaultBlockState()
                        .setValue(Top.AGE, MATURE_AGE), Block.UPDATE_ALL);
            }
        }

        private void destroyPlant(Level level, BlockPos pos, BlockState state) {
            destroyTopIfPresent(level, pos);
            level.destroyBlock(pos, true);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                  Player player, InteractionHand hand, BlockHitResult hitResult) {
            if (stack.is(Items.BONE_MEAL)) {
                int currentAge = state.getValue(AGE);

                if (currentAge >= MATURE_AGE) {
                    return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
                }

                if (!level.isClientSide) {
                    ServerLevel serverLevel = (ServerLevel) level;
                    RandomSource random = serverLevel.getRandom();

                    int newAge = Math.min(currentAge + random.nextInt(3) + 1, MATURE_AGE);
                    serverLevel.setBlock(pos, state.setValue(AGE, newAge), Block.UPDATE_ALL);
                    serverLevel.levelEvent(2005, pos, 0);

                    if (newAge >= MATURE_AGE) {
                        createTopBlock(serverLevel, pos);
                    }

                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                }
                return ItemInteractionResult.SUCCESS;
            }

            return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
        }

        @Override
        public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hitResult) {
            int age = state.getValue(AGE);
            if (age < MATURE_AGE) {
                return super.useWithoutItem(state, level, pos, player, hitResult);
            }

            if (!level.isClientSide) {
                int seedCount = 1 + level.random.nextInt(2);
                popResource(level, pos, new ItemStack(ModItems.ECHO_SEED.get(), seedCount));
                popResource(level, pos, new ItemStack(ModItems.SCULK_PINAPPLE.get()));

                level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS,
                        1.0F, 0.8F + level.random.nextFloat() * 0.4F);

                destroyTopIfPresent(level, pos);
                level.setBlock(pos, state.setValue(AGE, RESET_AGE), Block.UPDATE_ALL);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
            if (state.getValue(AGE) >= MATURE_AGE) {
                return matureDrops(builder.getLevel());
            }
            return List.of();
        }

        @Override
        public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                                  BlockEntity blockEntity, ItemStack tool) {
            super.playerDestroy(level, player, pos, state, blockEntity, tool);
            destroyTopIfPresent(level, pos);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
            if (!newState.is(this)) {
                destroyTopIfPresent(level, pos);
            }
            super.onRemove(state, level, pos, newState, isMoving);
        }
    }

    public static class Top extends Block {

        public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 7);
        private static final int MATURE_AGE = 7;
        /** Age the plant falls back to after harvesting the ripe fruit from the upper block. */
        private static final int HARVEST_RESET_AGE = 3;

        /**
         * Same as the Cookery rice {@code BASE_SHAPE}: a narrow centred column rather than a full block.
         * This block is invisible, so a full-block outline would silently swallow the whole space above
         * the plant (no placing blocks, no right-clicking, mobs pathing around nothing).
         */
        private static final VoxelShape SHAPE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 16.0D, 14.0D);
        private static final VoxelShape EMPTY_SHAPE = Shapes.empty();

        public Top(Properties properties) {
            super(properties);
            this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                            CollisionContext context) {
            return EMPTY_SHAPE;
        }

        @Override
        public net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
            return net.minecraft.world.level.block.RenderShape.INVISIBLE;
        }

        @Override
        public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos,
                                           Player player) {
            return new ItemStack(ModItems.SCULK_PINAPPLE.get());
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(AGE);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
            // Harvesting the ripe fruit from the upper block yields a single sculk pineapple.
            if (state.getValue(AGE) >= MATURE_AGE) {
                return List.of(new ItemStack(ModItems.SCULK_PINAPPLE.get()));
            }
            return List.of();
        }

        @Override
        public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                                  BlockEntity blockEntity, ItemStack tool) {
            super.playerDestroy(level, player, pos, state, blockEntity, tool);

            if (!level.isClientSide && state.getValue(AGE) >= MATURE_AGE) {
                BlockPos belowPos = pos.below();
                BlockState belowState = level.getBlockState(belowPos);
                if (belowState.getBlock() instanceof Bottom) {
                    // Fall back to the third growth stage instead of restarting from a seedling.
                    ((ServerLevel) level).setBlock(belowPos,
                            belowState.setValue(Bottom.AGE, HARVEST_RESET_AGE), Block.UPDATE_ALL);
                }
            }
        }

        private static boolean hasCropBelow(BlockGetter level, BlockPos pos) {
            return level.getBlockState(pos.below()).getBlock() instanceof Bottom;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
            super.onPlace(state, level, pos, oldState, isMoving);

            if (!hasCropBelow(level, pos)) {
                // No drops: self-removal must not hand out a free harvest.
                level.destroyBlock(pos, false);
            }
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                    BlockPos neighborPos, boolean isMoving) {
            if (!hasCropBelow(level, pos)) {
                // No drops: self-removal must not hand out a free harvest.
                level.destroyBlock(pos, false);
            }
            super.neighborChanged(state, level, pos, neighborBlock, neighborPos, isMoving);
        }
    }
}
