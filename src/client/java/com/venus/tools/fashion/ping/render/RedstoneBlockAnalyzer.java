package com.venus.tools.fashion.ping.render;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ComparatorMode;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 红石元件参数与高亮色解析器（#5）。
 *
 * <p>识别红石粉、中继器、比较器、侦测器、活塞、发射/投掷器、漏斗、红石灯、
 * 标靶、合成器、铜灯泡、红石火把、拉杆、按钮、压力板、绊线等元件，提取实时状态文本与主题色。
 */
public final class RedstoneBlockAnalyzer {

    /** 激活/充能状态红石高亮色（亮红橙）。 */
    public static final int COLOR_ACTIVE = 0xFFFF4A3D;
    /** 未激活状态红石高亮色（暗琥珀红）。 */
    public static final int COLOR_INACTIVE = 0xFFD97724;

    public static final RedstoneInfo NONE = new RedstoneInfo(false, false, "", 0);
    private static final int MAX_STATE_CACHE = 512;
    private static final Map<BlockState, RedstoneInfo> STATE_CACHE = new ConcurrentHashMap<>();

    private RedstoneBlockAnalyzer() {
    }

    public record RedstoneInfo(
            boolean redstone,
            boolean active,
            String summary,
            int highlightColor
    ) {
    }

    public static RedstoneInfo analyze(BlockState state) {
        if (state == null || state.isAir()) {
            return NONE;
        }
        RedstoneInfo cached = STATE_CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        RedstoneInfo computed = analyzeUncached(state);
        if (STATE_CACHE.size() < MAX_STATE_CACHE) {
            STATE_CACHE.putIfAbsent(state, computed);
        }
        return computed;
    }

    private static RedstoneInfo analyzeUncached(BlockState state) {
        Block block = state.getBlock();

        if (block instanceof RedstoneWireBlock) {
            int power = state.hasProperty(RedstoneWireBlock.POWER)
                    ? state.getValue(RedstoneWireBlock.POWER) : 0;
            return make(power > 0, "信号强度 " + power);
        }

        if (block instanceof RepeaterBlock) {
            boolean powered = state.hasProperty(RepeaterBlock.POWERED) && state.getValue(RepeaterBlock.POWERED);
            boolean locked = state.hasProperty(RepeaterBlock.LOCKED) && state.getValue(RepeaterBlock.LOCKED);
            int delay = state.hasProperty(RepeaterBlock.DELAY) ? state.getValue(RepeaterBlock.DELAY) : 1;
            Direction outDir = state.hasProperty(RepeaterBlock.FACING)
                    ? state.getValue(RepeaterBlock.FACING).getOpposite()
                    : Direction.NORTH;
            String text = "延迟 " + delay + "t · 朝" + directionLabel(outDir) + (locked ? " · 锁定" : "");
            return make(powered, text);
        }

        if (block instanceof ComparatorBlock) {
            boolean powered = state.hasProperty(ComparatorBlock.POWERED) && state.getValue(ComparatorBlock.POWERED);
            ComparatorMode mode = state.hasProperty(ComparatorBlock.MODE)
                    ? state.getValue(ComparatorBlock.MODE) : ComparatorMode.COMPARE;
            Direction outDir = state.hasProperty(ComparatorBlock.FACING)
                    ? state.getValue(ComparatorBlock.FACING).getOpposite()
                    : Direction.NORTH;
            String modeText = mode == ComparatorMode.SUBTRACT ? "减法模式" : "比较模式";
            return make(powered, modeText + " · 朝" + directionLabel(outDir));
        }

        if (block instanceof ObserverBlock) {
            boolean powered = state.hasProperty(ObserverBlock.POWERED) && state.getValue(ObserverBlock.POWERED);
            Direction faceDir = state.hasProperty(ObserverBlock.FACING)
                    ? state.getValue(ObserverBlock.FACING) : Direction.NORTH;
            return make(powered, "检测面 朝" + directionLabel(faceDir) + (powered ? " · 脉冲中" : ""));
        }

        if (block instanceof PistonBaseBlock) {
            boolean extended = state.hasProperty(PistonBaseBlock.EXTENDED) && state.getValue(PistonBaseBlock.EXTENDED);
            Direction facing = state.hasProperty(PistonBaseBlock.FACING)
                    ? state.getValue(PistonBaseBlock.FACING) : Direction.NORTH;
            return make(extended, (extended ? "已伸出" : "已收回") + " · 朝" + directionLabel(facing));
        }

        if (block instanceof PistonHeadBlock || block instanceof MovingPistonBlock) {
            Direction facing = state.hasProperty(BlockStateProperties.FACING)
                    ? state.getValue(BlockStateProperties.FACING) : Direction.NORTH;
            return make(true, "已伸出 · 朝" + directionLabel(facing));
        }

        if (block instanceof DispenserBlock) {
            boolean triggered = state.hasProperty(DispenserBlock.TRIGGERED) && state.getValue(DispenserBlock.TRIGGERED);
            Direction facing = state.hasProperty(DispenserBlock.FACING)
                    ? state.getValue(DispenserBlock.FACING) : Direction.NORTH;
            return make(triggered, (triggered ? "已触发" : "待命") + " · 朝" + directionLabel(facing));
        }

        if (block instanceof HopperBlock) {
            boolean enabled = !state.hasProperty(HopperBlock.ENABLED) || state.getValue(HopperBlock.ENABLED);
            Direction facing = state.hasProperty(HopperBlock.FACING)
                    ? state.getValue(HopperBlock.FACING) : Direction.DOWN;
            return make(!enabled, (enabled ? "传输中" : "红石锁定") + " · 朝" + directionLabel(facing));
        }

        if (block instanceof RedstoneLampBlock) {
            boolean lit = state.hasProperty(RedstoneLampBlock.LIT) && state.getValue(RedstoneLampBlock.LIT);
            return make(lit, lit ? "点亮" : "熄灭");
        }

        if (block instanceof CopperBulbBlock) {
            boolean lit = state.hasProperty(CopperBulbBlock.LIT) && state.getValue(CopperBulbBlock.LIT);
            boolean powered = state.hasProperty(CopperBulbBlock.POWERED) && state.getValue(CopperBulbBlock.POWERED);
            return make(lit || powered, (lit ? "亮" : "灭") + (powered ? " · 受充能" : ""));
        }

        if (block instanceof TargetBlock) {
            int power = state.hasProperty(BlockStateProperties.POWER)
                    ? state.getValue(BlockStateProperties.POWER) : 0;
            return make(power > 0, "信号强度 " + power);
        }

        if (block instanceof CrafterBlock) {
            boolean crafting = state.hasProperty(CrafterBlock.CRAFTING) && state.getValue(CrafterBlock.CRAFTING);
            boolean triggered = state.hasProperty(CrafterBlock.TRIGGERED) && state.getValue(CrafterBlock.TRIGGERED);
            return make(crafting || triggered, crafting ? "合成中" : (triggered ? "已触发" : "待命"));
        }

        if (block instanceof RedstoneTorchBlock) {
            boolean lit = !state.hasProperty(RedstoneTorchBlock.LIT) || state.getValue(RedstoneTorchBlock.LIT);
            return make(lit, lit ? "点亮输出" : "熄灭抑制");
        }

        if (block instanceof LeverBlock || block instanceof ButtonBlock || block instanceof TripWireBlock) {
            boolean powered = state.hasProperty(BlockStateProperties.POWERED)
                    && state.getValue(BlockStateProperties.POWERED);
            return make(powered, powered ? "激活" : "未激活");
        }

        if (block instanceof TripWireHookBlock) {
            boolean powered = state.hasProperty(TripWireHookBlock.POWERED)
                    && state.getValue(TripWireHookBlock.POWERED);
            boolean attached = state.hasProperty(TripWireHookBlock.ATTACHED)
                    && state.getValue(TripWireHookBlock.ATTACHED);
            return make(powered, (powered ? "触发" : (attached ? "已连接" : "未连接")));
        }

        if (block instanceof BasePressurePlateBlock) {
            int power = state.hasProperty(BlockStateProperties.POWER)
                    ? state.getValue(BlockStateProperties.POWER) : 0;
            boolean powered = state.hasProperty(BlockStateProperties.POWERED)
                    && state.getValue(BlockStateProperties.POWERED);
            boolean active = power > 0 || powered;
            String text = state.hasProperty(BlockStateProperties.POWER)
                    ? ("信号强度 " + power)
                    : (active ? "踩下激活" : "未触发");
            return make(active, text);
        }

        if (block instanceof DaylightDetectorBlock) {
            int power = state.hasProperty(DaylightDetectorBlock.POWER)
                    ? state.getValue(DaylightDetectorBlock.POWER) : 0;
            boolean inverted = state.hasProperty(DaylightDetectorBlock.INVERTED)
                    && state.getValue(DaylightDetectorBlock.INVERTED);
            return make(power > 0, (inverted ? "夜光 · " : "日光 · ") + "信号强度 " + power);
        }

        if (block instanceof SculkSensorBlock) {
            int power = state.hasProperty(SculkSensorBlock.POWER)
                    ? state.getValue(SculkSensorBlock.POWER) : 0;
            return make(power > 0, "信号强度 " + power);
        }

        if (block instanceof NoteBlock) {
            boolean powered = state.hasProperty(NoteBlock.POWERED) && state.getValue(NoteBlock.POWERED);
            int note = state.hasProperty(NoteBlock.NOTE) ? state.getValue(NoteBlock.NOTE) : 0;
            return make(powered, "音高 " + note + (powered ? " · 充能" : ""));
        }

        if (block instanceof LecternBlock) {
            boolean powered = state.hasProperty(LecternBlock.POWERED) && state.getValue(LecternBlock.POWERED);
            boolean hasBook = state.hasProperty(LecternBlock.HAS_BOOK) && state.getValue(LecternBlock.HAS_BOOK);
            return make(powered, (hasBook ? "有书" : "空讲台") + (powered ? " · 输出中" : ""));
        }

        return NONE;
    }

    /** 根据激活态选择高亮色（纯函数，便于单测）。 */
    public static int highlightColor(boolean active) {
        return active ? COLOR_ACTIVE : COLOR_INACTIVE;
    }

    /** 方向中文标签（纯函数，便于单测）。 */
    public static String directionLabel(Direction direction) {
        if (direction == null) {
            return "未知";
        }
        return switch (direction) {
            case NORTH -> "北";
            case SOUTH -> "南";
            case WEST -> "西";
            case EAST -> "东";
            case UP -> "上";
            case DOWN -> "下";
        };
    }

    private static RedstoneInfo make(boolean active, String summary) {
        return new RedstoneInfo(true, active, summary, highlightColor(active));
    }
}
