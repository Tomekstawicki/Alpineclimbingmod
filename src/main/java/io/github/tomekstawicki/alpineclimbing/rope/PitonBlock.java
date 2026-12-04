package io.github.tomekstawicki.alpineclimbing.rope;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import io.github.tomekstawicki.alpineclimbing.climbing.ClimbingSurfaces;

/**
 * A piton driven into rock or ice: the point a rope runs through. FACING points away from the block it
 * sits in. Each caught fall wears it; a piton worn beyond {@link #MAX_WEAR} pulls out.
 */
public class PitonBlock extends Block {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	public static final int MAX_WEAR = 2;
	public static final IntegerProperty WEAR = IntegerProperty.create("wear", 0, MAX_WEAR);

	public PitonBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(WEAR, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, WEAR);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		// Nothing can be hammered into a ceiling.
		return facing != Direction.DOWN
				&& ClimbingSurfaces.holdsPiton(level, pos.relative(facing.getOpposite()), facing);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction directionToNeighbour, BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
		if (directionToNeighbour == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}

		return super.updateShape(state, level, ticks, pos, directionToNeighbour, neighbourPos, neighbourState, random);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(FACING)) {
			case NORTH -> Block.box(5, 5, 10, 11, 11, 16);
			case SOUTH -> Block.box(5, 5, 0, 11, 11, 6);
			case WEST -> Block.box(10, 5, 5, 16, 11, 11);
			case EAST -> Block.box(0, 5, 5, 6, 11, 11);
			case UP, DOWN -> Block.box(5, 0, 5, 11, 6, 11);
		};
	}

	/** A damaged piton is only scrap, so breaking and placing it again does not repair it. */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return List.of(new ItemStack(state.getValue(WEAR) == 0 ? asItem() : Items.IRON_NUGGET));
	}
}
