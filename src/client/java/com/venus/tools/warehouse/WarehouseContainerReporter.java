package com.venus.tools.warehouse;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 仓库动态增量同步监听器（Plan A 客户端侧）。
 *
 * <p>玩家在主世界右键打开任意容器（箱子 / 陷阱箱 / 木桶 / 潜影盒 / 漏斗 / 发射器 / 投掷器 / 熔炉）
 * 并关闭界面时，采集容器自身槽位（排除玩家背包 36 格，自动递归展开潜影盒）的物品聚合快照，
 * 异步上报到 VMTools 网站 {@code POST /api/warehouses/containers/report}。
 *
 * <p>大箱子坐标统一按字典序规范化为 {@code (anchor <= partner)}，并随请求附带 {@code partner}
 * 坐标，便于后端合并历史扫描中可能存在的双半格重复记录。
 */
public final class WarehouseContainerReporter {

    public record ReportedItem(String itemId, String displayName, int count) {
    }

    private record PendingContainer(
            int anchorX, int anchorY, int anchorZ,
            Integer partnerX, Integer partnerY, Integer partnerZ,
            String dimension,
            ContainerKind kind,
            long interactAtMs
    ) {
    }

    private enum ContainerKind {
        CHEST,
        SHULKER_BOX,
        HOPPER,
        DISPENSER,
        FURNACE
    }

    private static final long INTERACT_TTL_MS = 15_000L;
    private static final long SAME_POS_THROTTLE_MS = 1500L;
    private static final int MAX_SHULKER_DEPTH = 2;

    private static volatile PendingContainer pending;
    private static String lastReportKey = "";
    private static int lastReportHash = 0;
    private static long lastReportAtMs = 0L;

    private WarehouseContainerReporter() {
    }

    public static void reset() {
        pending = null;
        lastReportKey = "";
        lastReportHash = 0;
        lastReportAtMs = 0L;
    }

    /** 是否启用开箱自动上报。 */
    public static boolean isEnabled() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        return cfg != null && cfg.getTechnical().isWarehouseAutoReportEnabled();
    }

    /** 由 {@code ContainerInteractMixin} 在玩家右键方块时调用。 */
    public static void recordInteract(Level level, BlockPos pos) {
        if (!isEnabled() || level == null || pos == null) {
            return;
        }
        String dim = level.dimension().identifier().toString();
        if (!isOverworld(dim)) {
            pending = null;
            return;
        }
        BlockState state = level.getBlockState(pos);
        ContainerKind kind = kindOfBlock(state.getBlock());
        if (kind == null) {
            // 右键了非托管方块（如末影箱/工作台/模组容器），立即清空 pending，防止后续关闭该界面时误报到旧箱子坐标
            pending = null;
            return;
        }

        BlockPos anchor = pos.immutable();
        BlockPos partner = null;
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            Direction dir = ChestBlock.getConnectedDirection(state);
            BlockPos other = pos.relative(dir);
            if (level.getBlockState(other).getBlock() == state.getBlock()) {
                if (comparePos(other, anchor) < 0) {
                    partner = anchor;
                    anchor = other.immutable();
                } else {
                    partner = other.immutable();
                }
            }
        }

        pending = new PendingContainer(
                anchor.getX(), anchor.getY(), anchor.getZ(),
                partner == null ? null : partner.getX(),
                partner == null ? null : partner.getY(),
                partner == null ? null : partner.getZ(),
                dim,
                kind,
                System.currentTimeMillis());
    }

    /** 由 {@code ContainerScreenCloseMixin} 在容器界面关闭时调用。 */
    public static void onContainerClosed(AbstractContainerScreen<?> screen) {
        PendingContainer target = pending;
        pending = null;
        if (target == null || !isEnabled()) {
            return;
        }
        if (screen == null || screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (System.currentTimeMillis() - target.interactAtMs() > INTERACT_TTL_MS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Player player = mc == null ? null : mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        // 只上报主世界
        String currentDim = mc.level.dimension().identifier().toString();
        if (!target.dimension().equals(currentDim) || !isOverworld(currentDim)) {
            return;
        }

        AbstractContainerMenu menu = screen.getMenu();
        if (menu == null || !matchesMenuKind(menu, target.kind())) {
            return;
        }

        Map<String, ReportedItem> agg = new LinkedHashMap<>();
        int containerSlotCount = 0;
        for (Slot slot : menu.slots) {
            if (slot == null || slot.container == player.getInventory()) {
                continue;
            }
            containerSlotCount++;
            ItemStack stack = slot.getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            collectStack(stack, agg, 0);
        }
        // 排除工作台/附魔台等无真实存储槽的界面
        if (containerSlotCount == 0) {
            return;
        }

        List<ReportedItem> items = new ArrayList<>(agg.values());
        String key = target.anchorX() + "," + target.anchorY() + "," + target.anchorZ();
        int hash = items.hashCode();
        long now = System.currentTimeMillis();
        if (key.equals(lastReportKey) && hash == lastReportHash && (now - lastReportAtMs) < SAME_POS_THROTTLE_MS) {
            return;
        }
        lastReportKey = key;
        lastReportHash = hash;
        lastReportAtMs = now;

        WarehouseSearchClient.getInstance().reportContainer(
                target.anchorX(), target.anchorY(), target.anchorZ(),
                target.partnerX(), target.partnerY(), target.partnerZ(),
                target.dimension(),
                items
        );
    }

    private static void collectStack(ItemStack stack, Map<String, ReportedItem> agg, int depth) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return;
        }
        String itemId = id.toString();
        int count = stack.getCount();
        if (count <= 0) {
            return;
        }
        String name;
        try {
            name = stack.getHoverName().getString();
        } catch (Throwable ignored) {
            name = id.getPath();
        }

        // 若是潜影盒且有内部容器内容，递归展开内部物品（不重复把潜影盒外壳计为普通材料）
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null && depth < MAX_SHULKER_DEPTH && itemId.endsWith("shulker_box")) {
            contents.nonEmptyItemCopyStream().forEach(inner -> collectStack(inner, agg, depth + 1));
            return;
        }

        ReportedItem prev = agg.get(itemId);
        if (prev == null) {
            agg.put(itemId, new ReportedItem(itemId, name, count));
        } else {
            agg.put(itemId, new ReportedItem(itemId, prev.displayName(), prev.count() + count));
        }
    }

    private static ContainerKind kindOfBlock(Block block) {
        if (block instanceof ChestBlock || block instanceof BarrelBlock) {
            return ContainerKind.CHEST;
        }
        if (block instanceof ShulkerBoxBlock) {
            return ContainerKind.SHULKER_BOX;
        }
        if (block instanceof HopperBlock) {
            return ContainerKind.HOPPER;
        }
        if (block instanceof DispenserBlock) {
            return ContainerKind.DISPENSER;
        }
        if (block instanceof AbstractFurnaceBlock) {
            return ContainerKind.FURNACE;
        }
        return null;
    }

    private static boolean matchesMenuKind(AbstractContainerMenu menu, ContainerKind kind) {
        if (kind == null) {
            return false;
        }
        return switch (kind) {
            case CHEST -> menu instanceof net.minecraft.world.inventory.ChestMenu;
            case SHULKER_BOX -> menu instanceof net.minecraft.world.inventory.ShulkerBoxMenu;
            case HOPPER -> menu instanceof net.minecraft.world.inventory.HopperMenu;
            case DISPENSER -> menu instanceof net.minecraft.world.inventory.DispenserMenu;
            case FURNACE -> menu instanceof net.minecraft.world.inventory.AbstractFurnaceMenu;
        };
    }

    private static boolean isOverworld(String dim) {
        return "minecraft:overworld".equals(dim) || "overworld".equals(dim);
    }

    /** 字典序比较方块坐标，确保大箱子两端永远得出同一个主格坐标。 */
    public static int comparePos(BlockPos a, BlockPos b) {
        int c = Integer.compare(a.getX(), b.getX());
        if (c != 0) {
            return c;
        }
        c = Integer.compare(a.getY(), b.getY());
        if (c != 0) {
            return c;
        }
        return Integer.compare(a.getZ(), b.getZ());
    }
}
