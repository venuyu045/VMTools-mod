package com.venus.tools.fashion.ping.render;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * 多方块结构解析器（#5）。
 *
 * <p>将以下多方块合并为无缝的联合 {@link VoxelShape}：
 * <ul>
 *   <li>大箱子 / 陷阱箱 / 铜箱子（{@link ChestBlock} 的 {@code LEFT/RIGHT} 与 {@code FACING}）；</li>
 *   <li>床（{@link AbstractBedBlock} 的 {@code HEAD/FOOT} 与 {@code FACING}）；</li>
 *   <li>门 / 双格高植物等（{@link BlockStateProperties#DOUBLE_BLOCK_HALF}）；</li>
 *   <li>伸出状态的活塞（{@link PistonBaseBlock} {@code EXTENDED=true} 与前方 {@link PistonHeadBlock} 联动）。</li>
 * </ul>
 */
public final class MultiBlockResolver {

    private MultiBlockResolver() {
    }

    /** 解析结果（{@code shape} 已相对于 {@code anchorPos} 局部坐标系）。 */
    public record ResolvedBlock(
            BlockPos anchorPos,
            BlockState anchorState,
            BlockPos partnerPos,
            BlockState partnerState,
            VoxelShape shape,
            boolean multiBlock
    ) {
    }

    public static ResolvedBlock resolve(BlockGetter level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return null;
        }
        VoxelShape baseShape = state.getShape(level, pos);
        if (baseShape.isEmpty()) {
            baseShape = Shapes.block();
        }

        // 1. 大箱子 / 陷阱箱 / 铜箱子（均继承 ChestBlock）
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            Direction dir = ChestBlock.getConnectedDirection(state);
            BlockPos otherPos = pos.relative(dir);
            BlockState otherState = level.getBlockState(otherPos);
            if (otherState.getBlock() instanceof ChestBlock
                    && otherState.hasProperty(ChestBlock.TYPE)
                    && otherState.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && otherState.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)) {
                VoxelShape merged = mergeShapes(baseShape, otherState.getShape(level, otherPos), dir);
                return new ResolvedBlock(pos.immutable(), state, otherPos.immutable(), otherState, merged, true);
            }
        }

        // 2. 床（BedBlock 继承 AbstractBedBlock）
        if (state.getBlock() instanceof AbstractBedBlock
                && state.hasProperty(AbstractBedBlock.PART)) {
            Direction dir = AbstractBedBlock.getConnectedDirection(state);
            BlockPos otherPos = pos.relative(dir);
            if (isLoaded(level, otherPos)) {
                BlockState otherState = level.getBlockState(otherPos);
                if (otherState.getBlock() instanceof AbstractBedBlock
                        && otherState.hasProperty(AbstractBedBlock.PART)
                        && otherState.getValue(AbstractBedBlock.PART) != state.getValue(AbstractBedBlock.PART)
                        && (!state.hasProperty(AbstractBedBlock.FACING)
                            || (otherState.hasProperty(AbstractBedBlock.FACING)
                                && otherState.getValue(AbstractBedBlock.FACING) == state.getValue(AbstractBedBlock.FACING)))) {
                    VoxelShape merged = mergeShapes(baseShape, otherState.getShape(level, otherPos), dir);
                    return new ResolvedBlock(pos.immutable(), state, otherPos.immutable(), otherState, merged, true);
                }
            }
        }

        // 3. 门 / 双格高方块（UPPER / LOWER）
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            Direction dir = half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
            BlockPos otherPos = pos.relative(dir);
            BlockState otherState = level.getBlockState(otherPos);
            if (otherState.getBlock() == state.getBlock()
                    && otherState.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && otherState.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != half) {
                VoxelShape merged = mergeShapes(baseShape, otherState.getShape(level, otherPos), dir);
                return new ResolvedBlock(pos.immutable(), state, otherPos.immutable(), otherState, merged, true);
            }
        }

        // 4. 伸出状态的活塞（底座 ↔ 活塞头双向合并）
        if (state.getBlock() instanceof PistonBaseBlock
                && state.hasProperty(PistonBaseBlock.EXTENDED)
                && state.getValue(PistonBaseBlock.EXTENDED)
                && state.hasProperty(PistonBaseBlock.FACING)) {
            Direction facing = state.getValue(PistonBaseBlock.FACING);
            BlockPos headPos = pos.relative(facing);
            BlockState headState = level.getBlockState(headPos);
            if (headState.getBlock() instanceof PistonHeadBlock
                    && headState.hasProperty(PistonHeadBlock.FACING)
                    && headState.getValue(PistonHeadBlock.FACING) == facing) {
                VoxelShape merged = mergeShapes(baseShape, headState.getShape(level, headPos), facing);
                return new ResolvedBlock(pos.immutable(), state, headPos.immutable(), headState, merged, true);
            }
        }
        if (state.getBlock() instanceof PistonHeadBlock
                && state.hasProperty(PistonHeadBlock.FACING)) {
            Direction facing = state.getValue(PistonHeadBlock.FACING);
            Direction toBase = facing.getOpposite();
            BlockPos basePos = pos.relative(toBase);
            BlockState baseState = level.getBlockState(basePos);
            if (baseState.getBlock() instanceof PistonBaseBlock
                    && baseState.hasProperty(PistonBaseBlock.EXTENDED)
                    && baseState.getValue(PistonBaseBlock.EXTENDED)
                    && baseState.hasProperty(PistonBaseBlock.FACING)
                    && baseState.getValue(PistonBaseBlock.FACING) == facing) {
                VoxelShape merged = mergeShapes(baseShape, baseState.getShape(level, basePos), toBase);
                return new ResolvedBlock(pos.immutable(), state, basePos.immutable(), baseState, merged, true);
            }
        }

        return new ResolvedBlock(pos.immutable(), state, null, null, baseShape, false);
    }

    private static boolean isLoaded(BlockGetter level, BlockPos pos) {
        if (level instanceof net.minecraft.world.level.LevelReader reader) {
            return reader.hasChunkAt(pos);
        }
        return true;
    }

    private static VoxelShape mergeShapes(VoxelShape anchorShape, VoxelShape partnerShape, Direction offsetDir) {
        if (partnerShape == null || partnerShape.isEmpty()) {
            return anchorShape;
        }
        VoxelShape shifted = partnerShape.move(
                offsetDir.getStepX(),
                offsetDir.getStepY(),
                offsetDir.getStepZ());
        return Shapes.or(anchorShape, shifted).optimize();
    }

    /**
     * 纯几何辅助：将两个沿指定轴邻接或重叠的 {@link AABB} 合并为单一无中缝包围盒（便于单测与快速包络计算）。
     */
    public static List<AABB> mergeAlignedBoxes(List<AABB> boxes) {
        if (boxes == null || boxes.size() <= 1) {
            return boxes == null ? List.of() : List.copyOf(boxes);
        }
        List<AABB> working = new ArrayList<>(boxes);
        boolean mergedAny;
        do {
            mergedAny = false;
            for (int i = 0; i < working.size() && !mergedAny; i++) {
                for (int j = i + 1; j < working.size(); j++) {
                    AABB a = working.get(i);
                    AABB b = working.get(j);
                    AABB combined = tryMergePair(a, b);
                    if (combined != null) {
                        working.set(i, combined);
                        working.remove(j);
                        mergedAny = true;
                        break;
                    }
                }
            }
        } while (mergedAny);
        return working;
    }

    private static AABB tryMergePair(AABB a, AABB b) {
        final double eps = 1e-4d;
        boolean sameY = approx(a.minY, b.minY, eps) && approx(a.maxY, b.maxY, eps);
        boolean sameZ = approx(a.minZ, b.minZ, eps) && approx(a.maxZ, b.maxZ, eps);
        if (sameY && sameZ && intervalsTouchOrOverlap(a.minX, a.maxX, b.minX, b.maxX, eps)) {
            return new AABB(Math.min(a.minX, b.minX), a.minY, a.minZ,
                    Math.max(a.maxX, b.maxX), a.maxY, a.maxZ);
        }
        boolean sameX = approx(a.minX, b.minX, eps) && approx(a.maxX, b.maxX, eps);
        if (sameX && sameZ && intervalsTouchOrOverlap(a.minY, a.maxY, b.minY, b.maxY, eps)) {
            return new AABB(a.minX, Math.min(a.minY, b.minY), a.minZ,
                    a.maxX, Math.max(a.maxY, b.maxY), a.maxZ);
        }
        if (sameX && sameY && intervalsTouchOrOverlap(a.minZ, a.maxZ, b.minZ, b.maxZ, eps)) {
            return new AABB(a.minX, a.minY, Math.min(a.minZ, b.minZ),
                    a.maxX, a.maxY, Math.max(a.maxZ, b.maxZ));
        }
        return null;
    }

    private static boolean approx(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    private static boolean intervalsTouchOrOverlap(double minA, double maxA, double minB, double maxB, double eps) {
        return maxA >= minB - eps && maxB >= minA - eps;
    }
}
