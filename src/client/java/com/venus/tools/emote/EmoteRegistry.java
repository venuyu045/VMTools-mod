package com.venus.tools.emote;

import com.mojang.blaze3d.platform.NativeImage;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 表情注册表（#7）：
 * <ul>
 *   <li>预置 8 款高辨识度基础表情（优先读取资源包 {@code assets/vmtools/textures/gui/emotes/<id>.png}，缺失时程序化生成抗锯齿 64×64 RGBA 气泡贴图）；</li>
 *   <li>自动扫描 {@code config/toolsmod/emotes/*.png} 用户自定义表情（支持静态图与纵向等宽序列帧精灵图）。</li>
 * </ul>
 */
public final class EmoteRegistry {

    private static final int BUILTIN_TEX_SIZE = 64;
    private static final int ATLAS_CELL_SIZE = BUILTIN_TEX_SIZE;
    private static final int ATLAS_CELL_PAD = 2;
    private static final int ATLAS_STRIDE = ATLAS_CELL_SIZE + ATLAS_CELL_PAD * 2;
    private static final int MAX_ATLAS_DIM = 2048;
    private static final int DEFAULT_FRAME_DURATION_MS = 140;
    private static final Identifier ATLAS_TEX_ID = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "dynamic_emote/atlas");

    public record EmoteDef(
            String id,
            String displayName,
            String badgeSymbol,
            int accentColor,
            Path customFile,
            int frameCount,
            int frameDurationMs
    ) {
        public boolean isCustom() {
            return customFile != null;
        }
    }

    public record ResolvedTexture(
            Identifier textureId,
            int frameCount,
            int frameDurationMs,
            int atlasWidth,
            int atlasHeight,
            int cellSize,
            int[] frameSrcX,
            int[] frameSrcY
    ) {
        public ResolvedTexture(Identifier textureId, int frameCount, int frameDurationMs) {
            this(textureId,
                    Math.max(1, frameCount),
                    frameDurationMs,
                    1,
                    Math.max(1, frameCount),
                    1,
                    zeros(Math.max(1, frameCount)),
                    sequential(Math.max(1, frameCount)));
        }

        private static int[] zeros(int n) {
            return new int[n];
        }

        private static int[] sequential(int n) {
            int[] ys = new int[n];
            for (int i = 0; i < n; i++) {
                ys[i] = i;
            }
            return ys;
        }

        public int frameIndex(long ageMs) {
            if (frameCount <= 1) {
                return 0;
            }
            int step = Math.max(40, frameDurationMs);
            return (int) ((ageMs / step) % frameCount);
        }

        public int srcX(int frameIdx) {
            if (frameSrcX == null || frameSrcX.length == 0) {
                return 0;
            }
            return frameSrcX[Math.max(0, Math.min(frameSrcX.length - 1, frameIdx))];
        }

        public int srcY(int frameIdx) {
            if (frameSrcY == null || frameSrcY.length == 0) {
                return 0;
            }
            return frameSrcY[Math.max(0, Math.min(frameSrcY.length - 1, frameIdx))];
        }

        public float uMin(int frameIdx) {
            if (atlasWidth <= 1) {
                return 0f;
            }
            return (srcX(frameIdx) + 0.25f) / (float) atlasWidth;
        }

        public float uMax(int frameIdx) {
            if (atlasWidth <= 1) {
                return 1f;
            }
            return (srcX(frameIdx) + cellSize - 0.25f) / (float) atlasWidth;
        }

        public float vMin(int frameIdx) {
            if (atlasHeight <= 0) {
                return 0f;
            }
            if (atlasWidth <= 1) {
                return frameCount <= 1 ? 0f : (frameIdx / (float) frameCount);
            }
            return (srcY(frameIdx) + 0.25f) / (float) atlasHeight;
        }

        public float vMax(int frameIdx) {
            if (atlasHeight <= 0) {
                return 1f;
            }
            if (atlasWidth <= 1) {
                return frameCount <= 1 ? 1f : ((frameIdx + 1) / (float) frameCount);
            }
            return (srcY(frameIdx) + cellSize - 0.25f) / (float) atlasHeight;
        }
    }

    private record StagedAtlas(
            long epoch,
            NativeImage image,
            Map<String, ResolvedTexture> entries
    ) {
    }

    private static final List<EmoteDef> BUILTINS = List.of(
            new EmoteDef("wave", "打招呼", "HI", 0xFF34D399, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("heart", "比心", "♥", 0xFFF43F5E, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("happy", "开心", ":)", 0xFFFBBF24, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("clap", "点赞", "+1", 0xFF38BDF8, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("question", "疑惑", "?", 0xFFA78BFA, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("angry", "生气", "!", 0xFFEF4444, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("gg", "GG", "GG", 0xFF22D3EE, null, 1, DEFAULT_FRAME_DURATION_MS),
            new EmoteDef("sleep", "摸鱼", "Zzz", 0xFF94A3B8, null, 1, DEFAULT_FRAME_DURATION_MS)
    );

    private volatile List<EmoteDef> allEmotes = BUILTINS;
    private volatile Map<String, EmoteDef> byId = Map.of();
    private final Map<String, ResolvedTexture> textureCache = new ConcurrentHashMap<>();
    private final Set<Identifier> registeredDynamicIds = ConcurrentHashMap.newKeySet();
    private final AtomicLong reloadEpoch = new AtomicLong(0L);
    private final AtomicBoolean preloadInFlight = new AtomicBoolean(false);
    private volatile StagedAtlas stagedAtlas;

    private static final EmoteRegistry INSTANCE = new EmoteRegistry();

    private EmoteRegistry() {
        rebuildIndex(BUILTINS);
    }

    public static EmoteRegistry getInstance() {
        return INSTANCE;
    }

    public List<EmoteDef> all() {
        return allEmotes;
    }

    public EmoteDef find(String emoteId) {
        if (emoteId == null || emoteId.isBlank()) {
            return null;
        }
        return byId.get(emoteId.trim().toLowerCase(Locale.ROOT));
    }

    /** 扫描 {@code config/toolsmod/emotes/} 刷新自定义表情列表（可在非 GL 线程/单测调用）。 */
    public synchronized int reload() {
        return reloadFromDir(ToolsPaths.emotesDir());
    }

    /** 从指定目录扫描自定义表情（便于单元测试直接传入临时目录）。 */
    public synchronized int reloadFromDir(Path customDir) {
        List<EmoteDef> merged = new ArrayList<>(BUILTINS);
        if (customDir != null) {
            try {
                Files.createDirectories(customDir);
            } catch (IOException ignored) {
            }
            if (Files.isDirectory(customDir)) {
                List<Path> pngs = new ArrayList<>();
                try (var stream = Files.list(customDir)) {
                    stream.filter(p -> Files.isRegularFile(p)
                                    && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                            .forEach(pngs::add);
                } catch (IOException e) {
                    ToolsClient.LOGGER.warn("扫描自定义表情目录失败: {}", e.toString());
                }
                pngs.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
                java.util.Set<String> usedIds = new java.util.HashSet<>();
                for (EmoteDef b : BUILTINS) {
                    usedIds.add(b.id());
                }
                for (Path file : pngs) {
                    String rawName = file.getFileName().toString();
                    String baseName = rawName.substring(0, rawName.length() - 4);
                    String id = sanitizeId(baseName);
                    if (id.isEmpty()) {
                        continue;
                    }
                    // 不允许自定义文件覆盖内置 id，加 custom_ 前缀避免碰撞
                    if (isBuiltinId(id)) {
                        id = "custom_" + id;
                    }
                    String uniqueId = id;
                    int suffix = 2;
                    while (!usedIds.add(uniqueId)) {
                        uniqueId = id + "_" + suffix++;
                    }
                    id = uniqueId;
                    int frames = detectVerticalFrames(file);
                    merged.add(new EmoteDef(id, baseName, baseName.substring(0, Math.min(3, baseName.length())),
                            0xFF60A5FA, file, frames, DEFAULT_FRAME_DURATION_MS));
                }
            }
        }
        this.allEmotes = Collections.unmodifiableList(merged);
        rebuildIndex(merged);
        reloadEpoch.incrementAndGet();
        discardStagedAtlas();
        return merged.size();
    }

    /** 释放已上传的动态纹理（F3+T 重载与客户端退出时调用）。 */
    public synchronized void invalidateTextures() {
        reloadEpoch.incrementAndGet();
        discardStagedAtlas();
        textureCache.clear();
        if (registeredDynamicIds.isEmpty()) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            TextureManager tm = mc == null ? null : mc.getTextureManager();
            if (tm != null) {
                for (Identifier id : registeredDynamicIds) {
                    tm.release(id);
                }
            }
        } catch (Throwable t) {
            ToolsClient.LOGGER.debug("释放表情动态纹理失败（忽略）: {}", t.toString());
        } finally {
            registeredDynamicIds.clear();
        }
    }

    /**
     * 后台线程预解码并打包全部表情到单一纹理图集（#9 收尾），完成后切回主线程单次上传 GPU，
     * 消除首次打开表情托盘或队友发表情时的主线程解码卡顿。
     */
    public void preloadAsync() {
        long epoch = reloadEpoch.get();
        List<EmoteDef> snapshot = this.allEmotes;
        if (snapshot.isEmpty() || !preloadInFlight.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            StagedAtlas built = null;
            try {
                built = buildStagedAtlas(snapshot, epoch);
                if (built == null) {
                    return;
                }
                StagedAtlas prev;
                boolean stale;
                synchronized (this) {
                    stale = epoch != reloadEpoch.get();
                    if (stale) {
                        prev = null;
                    } else {
                        prev = this.stagedAtlas;
                        this.stagedAtlas = built;
                        built = null;
                    }
                }
                if (stale) {
                    built.image().close();
                    built = null;
                    return;
                }
                if (prev != null && prev.image() != null) {
                    prev.image().close();
                }
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    mc.execute(() -> uploadStagedAtlasIfReady(epoch));
                }
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("后台预构建表情图集失败（将自动回退按需加载）: {}", t.toString());
                if (built != null && built.image() != null) {
                    try {
                        built.image().close();
                    } catch (Throwable ignored) {
                    }
                }
            } finally {
                preloadInFlight.set(false);
            }
        });
    }

    /**
     * 获取或懒加载上传指定表情的渲染纹理（必须在客户端主/渲染线程调用）。
     */
    public ResolvedTexture ensureTexture(String emoteId) {
        if (emoteId == null || emoteId.isBlank()) {
            return null;
        }
        String key = emoteId.trim().toLowerCase(Locale.ROOT);
        if (this.stagedAtlas != null) {
            uploadStagedAtlasIfReady(reloadEpoch.get());
        }
        ResolvedTexture cached = textureCache.get(key);
        if (cached != null) {
            return cached;
        }
        EmoteDef def = byId.get(key);
        if (def == null) {
            // 未知远端自定义表情 ID 时，用 question 兜底显示，避免隐身
            def = BUILTINS.get(4);
            ResolvedTexture fallback = textureCache.get(def.id());
            if (fallback != null) {
                textureCache.put(key, fallback);
                return fallback;
            }
        }
        ResolvedTexture resolved = loadOrGenerateTexture(def);
        if (resolved != null) {
            textureCache.put(def.id().toLowerCase(Locale.ROOT), resolved);
            textureCache.put(key, resolved);
        }
        return resolved;
    }

    private synchronized void uploadStagedAtlasIfReady(long expectedEpoch) {
        StagedAtlas staged = this.stagedAtlas;
        if (staged == null) {
            return;
        }
        if (staged.epoch() != expectedEpoch || staged.epoch() != reloadEpoch.get()) {
            this.stagedAtlas = null;
            try {
                staged.image().close();
            } catch (Throwable ignored) {
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        TextureManager tm = mc == null ? null : mc.getTextureManager();
        if (tm == null) {
            return;
        }
        this.stagedAtlas = null;
        boolean registered = false;
        try {
            if (tm.getTexture(ATLAS_TEX_ID) != null) {
                tm.release(ATLAS_TEX_ID);
            }
            tm.register(ATLAS_TEX_ID, new DynamicTexture(() -> "vmtools/emote_atlas", staged.image()));
            registered = true;
            registeredDynamicIds.add(ATLAS_TEX_ID);
            textureCache.putAll(staged.entries());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("上传表情统一图集失败: {}", t.toString());
        } finally {
            if (!registered && staged.image() != null) {
                try {
                    staged.image().close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private synchronized void discardStagedAtlas() {
        StagedAtlas prev = this.stagedAtlas;
        this.stagedAtlas = null;
        if (prev != null && prev.image() != null) {
            try {
                prev.image().close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static StagedAtlas buildStagedAtlas(List<EmoteDef> defs, long epoch) {
        int totalCells = 0;
        for (EmoteDef def : defs) {
            totalCells += Math.max(1, def.frameCount());
        }
        if (totalCells <= 0) {
            return null;
        }
        int cols = Math.max(1, (int) Math.ceil(Math.sqrt(totalCells)));
        int rows = (totalCells + cols - 1) / cols;
        int atlasW = cols * ATLAS_STRIDE;
        int atlasH = rows * ATLAS_STRIDE;
        if (atlasW > MAX_ATLAS_DIM || atlasH > MAX_ATLAS_DIM) {
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        NativeImage atlas = new NativeImage(NativeImage.Format.RGBA, atlasW, atlasH, true);
        boolean ownershipTransferred = false;
        try {
            Map<String, ResolvedTexture> entries = new LinkedHashMap<>(defs.size() * 2);
            int cellIdx = 0;
            for (EmoteDef def : defs) {
                NativeImage src = readOrGenerateImage(mc, def);
                if (src == null) {
                    continue;
                }
                try {
                    int srcW = Math.max(1, src.getWidth());
                    int srcH = Math.max(1, src.getHeight());
                    int frames = (def.frameCount() > 1 && srcH > srcW && srcH % srcW == 0)
                            ? Math.min(def.frameCount(), srcH / srcW) : 1;
                    int srcFrameH = Math.max(1, srcH / frames);
                    int[] fx = new int[frames];
                    int[] fy = new int[frames];
                    for (int f = 0; f < frames; f++) {
                        int col = cellIdx % cols;
                        int row = cellIdx / cols;
                        int dstX = col * ATLAS_STRIDE + ATLAS_CELL_PAD;
                        int dstY = row * ATLAS_STRIDE + ATLAS_CELL_PAD;
                        copyResampledFrame(src, 0, f * srcFrameH, srcW, srcFrameH, atlas, dstX, dstY, ATLAS_CELL_SIZE);
                        fx[f] = dstX;
                        fy[f] = dstY;
                        cellIdx++;
                    }
                    entries.put(def.id().toLowerCase(Locale.ROOT), new ResolvedTexture(
                            ATLAS_TEX_ID, frames, def.frameDurationMs(),
                            atlasW, atlasH, ATLAS_CELL_SIZE, fx, fy));
                } finally {
                    src.close();
                }
            }
            ownershipTransferred = true;
            return new StagedAtlas(epoch, atlas, Collections.unmodifiableMap(entries));
        } finally {
            if (!ownershipTransferred) {
                atlas.close();
            }
        }
    }

    private static NativeImage readOrGenerateImage(Minecraft mc, EmoteDef def) {
        if (!def.isCustom() && mc != null && mc.getResourceManager() != null) {
            Identifier bundledId = Identifier.fromNamespaceAndPath(
                    ToolsClient.MOD_ID, "textures/gui/emotes/" + def.id() + ".png");
            try {
                Optional<Resource> res = mc.getResourceManager().getResource(bundledId);
                if (res.isPresent()) {
                    try (InputStream in = res.get().open()) {
                        return NativeImage.read(in);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (def.isCustom() && Files.isRegularFile(def.customFile())) {
            try (InputStream in = Files.newInputStream(def.customFile())) {
                return NativeImage.read(in);
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("后台解码自定义表情 {} 失败: {}", def.id(), t.toString());
                return null;
            }
        }
        return generateBuiltinBubble(def);
    }

    private static void copyResampledFrame(NativeImage src, int srcX0, int srcY0, int srcW, int srcH,
                                           NativeImage dst, int dstX0, int dstY0, int targetSize) {
        if (srcW == targetSize && srcH == targetSize && srcX0 == 0 && srcY0 + srcH <= src.getHeight()) {
            for (int y = 0; y < targetSize; y++) {
                for (int x = 0; x < targetSize; x++) {
                    dst.setPixel(dstX0 + x, dstY0 + y, src.getPixel(x, srcY0 + y));
                }
            }
            return;
        }
        for (int y = 0; y < targetSize; y++) {
            float v = (y + 0.5f) * srcH / (float) targetSize - 0.5f;
            int y0 = Math.max(0, Math.min(srcH - 1, (int) Math.floor(v)));
            int y1 = Math.max(0, Math.min(srcH - 1, y0 + 1));
            float ty = Math.max(0f, Math.min(1f, v - y0));
            for (int x = 0; x < targetSize; x++) {
                float u = (x + 0.5f) * srcW / (float) targetSize - 0.5f;
                int x0 = Math.max(0, Math.min(srcW - 1, (int) Math.floor(u)));
                int x1 = Math.max(0, Math.min(srcW - 1, x0 + 1));
                float tx = Math.max(0f, Math.min(1f, u - x0));

                int c00 = src.getPixel(srcX0 + x0, srcY0 + y0);
                int c10 = src.getPixel(srcX0 + x1, srcY0 + y0);
                int c01 = src.getPixel(srcX0 + x0, srcY0 + y1);
                int c11 = src.getPixel(srcX0 + x1, srcY0 + y1);
                int top = lerpArgb(c00, c10, tx);
                int bot = lerpArgb(c01, c11, tx);
                dst.setPixel(dstX0 + x, dstY0 + y, lerpArgb(top, bot, ty));
            }
        }
    }

    // ==================== 内部实现 ====================

    private void rebuildIndex(List<EmoteDef> defs) {
        Map<String, EmoteDef> map = new LinkedHashMap<>();
        for (EmoteDef def : defs) {
            map.put(def.id().toLowerCase(Locale.ROOT), def);
        }
        this.byId = Collections.unmodifiableMap(map);
    }

    private static boolean isBuiltinId(String id) {
        for (EmoteDef def : BUILTINS) {
            if (def.id().equalsIgnoreCase(id)) {
                return true;
            }
        }
        return false;
    }

    public static String sanitizeId(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length() && sb.length() < 48; i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            } else if (c == ' ') {
                sb.append('_');
            }
        }
        return sb.toString();
    }

    /**
     * 读取 PNG IHDR 头尺寸（纯 Java 字节解析，不依赖 NativeImage/GL 上下文）。
     * 若 {@code height > width && height % width == 0} 则自动判定为纵向序列帧动画。
     */
    public static int detectVerticalFrames(Path pngFile) {
        try {
            byte[] header = new byte[24];
            try (InputStream in = Files.newInputStream(pngFile)) {
                int read = in.readNBytes(header, 0, 24);
                if (read < 24) {
                    return 1;
                }
            }
            // PNG 签名校验 + IHDR chunk
            if ((header[0] & 0xFF) != 0x89 || header[1] != 'P' || header[2] != 'N' || header[3] != 'G'
                    || header[12] != 'I' || header[13] != 'H' || header[14] != 'D' || header[15] != 'R') {
                return 1;
            }
            ByteBuffer buf = ByteBuffer.wrap(header);
            int w = buf.getInt(16);
            int h = buf.getInt(20);
            if (w > 0 && h > w && h % w == 0) {
                return Math.min(32, h / w);
            }
        } catch (Throwable ignored) {
        }
        return 1;
    }

    private ResolvedTexture loadOrGenerateTexture(EmoteDef def) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }
        // 1) 资源包内现成贴图优先（内置表情可通过资源包或 Phase 4 皮肤覆盖）
        if (!def.isCustom()) {
            Identifier bundledId = Identifier.fromNamespaceAndPath(
                    ToolsClient.MOD_ID, "textures/gui/emotes/" + def.id() + ".png");
            try {
                Optional<Resource> res = mc.getResourceManager().getResource(bundledId);
                if (res.isPresent()) {
                    return new ResolvedTexture(bundledId, 1, def.frameDurationMs());
                }
            } catch (Throwable ignored) {
            }
        }

        // 2) 动态上传（用户磁盘 PNG 或内置程序化抗锯齿气泡）
        Identifier dynId = Identifier.fromNamespaceAndPath(
                ToolsClient.MOD_ID, "dynamic_emote/" + def.id());
        NativeImage image = null;
        boolean registered = false;
        try {
            if (def.isCustom() && Files.isRegularFile(def.customFile())) {
                try (InputStream in = Files.newInputStream(def.customFile())) {
                    image = NativeImage.read(in);
                }
            } else {
                image = generateBuiltinBubble(def);
            }
            TextureManager tm = mc.getTextureManager();
            if (tm == null) {
                return null;
            }
            if (tm.getTexture(dynId) != null) {
                tm.release(dynId);
            }
            tm.register(dynId, new DynamicTexture(() -> "vmtools/emote/" + def.id(), image));
            registered = true;
            registeredDynamicIds.add(dynId);
            return new ResolvedTexture(dynId, Math.max(1, def.frameCount()), def.frameDurationMs());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("加载表情贴图 {} 失败: {}", def.id(), t.toString());
            return null;
        } finally {
            if (!registered && image != null) {
                image.close();
            }
        }
    }

    // ==================== 程序化 64×64 抗锯齿气泡图标 ====================

    private static NativeImage generateBuiltinBubble(EmoteDef def) {
        int size = BUILTIN_TEX_SIZE;
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, true);
        int accent = def.accentColor();
        int bgTop = 0xEE181E29;
        int bgBot = 0xEE10141D;
        int borderColor = withAlpha(accent, 0xE6);

        // 圆角气泡主体（[4..59, 4..51]）+ 底部居中指向小三角
        drawBubbleBase(img, size, bgTop, bgBot, borderColor);

        // 绘制中央矢量表情图案
        switch (def.id()) {
            case "wave" -> drawWaveGlyph(img, accent);
            case "heart" -> drawHeartGlyph(img, accent);
            case "happy" -> drawHappyGlyph(img, accent);
            case "clap" -> drawThumbsUpGlyph(img, accent);
            case "question" -> drawQuestionGlyph(img, accent);
            case "angry" -> drawAngryGlyph(img, accent);
            case "gg" -> drawStarGlyph(img, accent);
            case "sleep" -> drawSleepGlyph(img, accent);
            default -> drawStarGlyph(img, accent);
        }
        return img;
    }

    private static void drawBubbleBase(NativeImage img, int size, int bgTop, int bgBot, int border) {
        int x0 = 5, y0 = 4, x1 = size - 6, y1 = size - 13, radius = 11;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean inRect = x >= x0 && x <= x1 && y >= y0 && y <= y1;
                boolean inTail = y > y1 && y <= size - 4 && Math.abs(x - size / 2) <= Math.max(0, (size - 4 - y) * 7 / 9);
                float dist = signedRoundedBoxDist(x + 0.5f, y + 0.5f,
                        (x0 + x1 + 1) * 0.5f, (y0 + y1 + 1) * 0.5f,
                        (x1 - x0 + 1) * 0.5f, (y1 - y0 + 1) * 0.5f, radius);
                if (dist <= 0f || (inTail && !inRect)) {
                    float t = Math.max(0f, Math.min(1f, (y - y0) / (float) (y1 - y0)));
                    int fill = lerpArgb(bgTop, bgBot, t);
                    boolean onBorder = (!inTail && dist >= -2.2f)
                            || (inTail && Math.abs(x - size / 2) >= Math.max(0, (size - 4 - y) * 7 / 9 - 1));
                    img.setPixel(x, y, onBorder ? border : fill);
                } else if (dist > 0f && dist < 1.3f) {
                    float aa = 1f - (dist / 1.3f);
                    img.setPixel(x, y, scaleAlpha(border, aa));
                }
            }
        }
    }

    private static void drawHeartGlyph(NativeImage img, int color) {
        for (int y = 14; y <= 44; y++) {
            for (int x = 16; x <= 48; x++) {
                float nx = (x - 32f) / 11.5f;
                float ny = -(y - 28f) / 11.5f;
                float a = nx * nx + ny * ny - 1f;
                float v = a * a * a - nx * nx * ny * ny * ny;
                if (v <= 0.02f) {
                    img.setPixel(x, y, v < -0.05f ? color : scaleAlpha(color, 0.7f));
                }
            }
        }
    }

    private static void drawHappyGlyph(NativeImage img, int color) {
        fillCircle(img, 32f, 28f, 13f, withAlpha(color, 0x44));
        strokeCircle(img, 32f, 28f, 13f, 2.2f, color);
        fillCircle(img, 27f, 24.5f, 2.1f, color);
        fillCircle(img, 37f, 24.5f, 2.1f, color);
        // 微笑弧线
        for (int y = 27; y <= 38; y++) {
            for (int x = 23; x <= 41; x++) {
                float dx = x - 32f;
                float dy = y - 28.5f;
                float d = (float) Math.hypot(dx, dy);
                if (dy > 1.5f && Math.abs(d - 6.8f) <= 1.3f) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static void drawWaveGlyph(NativeImage img, int color) {
        // 简洁挥手手掌 + 动感波纹弧
        fillRoundedRect(img, 24, 24, 38, 39, 5, color);
        fillRoundedRect(img, 23, 15, 26, 26, 1.5f, color);
        fillRoundedRect(img, 28, 13, 31, 25, 1.5f, color);
        fillRoundedRect(img, 33, 14, 36, 25, 1.5f, color);
        fillRoundedRect(img, 38, 18, 41, 27, 1.5f, color);
        fillRoundedRect(img, 18, 26, 25, 30, 1.5f, color);
        strokeArcRight(img, 42f, 24f, 6.5f, 1.6f, withAlpha(color, 0xCC));
        strokeArcRight(img, 43f, 24f, 10.5f, 1.5f, withAlpha(color, 0x99));
    }

    private static void drawThumbsUpGlyph(NativeImage img, int color) {
        fillRoundedRect(img, 19, 25, 25, 39, 2, withAlpha(color, 0xBB));
        fillRoundedRect(img, 26, 23, 42, 39, 4, color);
        fillRoundedRect(img, 28, 14, 34, 25, 3, color);
    }

    private static void drawQuestionGlyph(NativeImage img, int color) {
        for (int y = 13; y <= 33; y++) {
            for (int x = 22; x <= 42; x++) {
                float d = (float) Math.hypot(x - 32f, y - 21f);
                if (y <= 27 && Math.abs(d - 6.5f) <= 2.0f && !(x < 31 && y > 22)) {
                    img.setPixel(x, y, color);
                }
            }
        }
        fillRoundedRect(img, 30, 27, 34, 34, 1.5f, color);
        fillCircle(img, 32f, 39f, 2.3f, color);
    }

    private static void drawAngryGlyph(NativeImage img, int color) {
        // 怒气十字角标 + 感叹号
        for (int i = 0; i < 4; i++) {
            float sx = (i % 2 == 0) ? -1f : 1f;
            float sy = (i < 2) ? -1f : 1f;
            for (int t = 0; t <= 12; t++) {
                float u = t / 12f;
                float cx = 32f + sx * (3.5f + u * 8f);
                float cy = 28f + sy * (3.5f + (1f - u) * 8f);
                fillCircle(img, cx, cy, 1.6f, color);
            }
        }
    }

    private static void drawStarGlyph(NativeImage img, int color) {
        for (int y = 13; y <= 43; y++) {
            for (int x = 17; x <= 47; x++) {
                float dx = Math.abs(x - 32f);
                float dy = Math.abs(y - 28f);
                if (dx / 13f + dy / 4.2f <= 1f || dy / 13f + dx / 4.2f <= 1f || Math.hypot(dx, dy) <= 5.2f) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static void drawSleepGlyph(NativeImage img, int color) {
        // Zzz 阶梯字母
        drawZ(img, 20, 27, 9, color);
        drawZ(img, 30, 20, 8, withAlpha(color, 0xDD));
        drawZ(img, 38, 14, 7, withAlpha(color, 0xAA));
    }

    private static void drawZ(NativeImage img, int x, int y, int s, int color) {
        fillRoundedRect(img, x, y, x + s, y + 2, 0.5f, color);
        fillRoundedRect(img, x, y + s - 2, x + s, y + s, 0.5f, color);
        for (int i = 0; i <= s; i++) {
            fillCircle(img, x + s - i, y + i, 1.1f, color);
        }
    }

    private static float signedRoundedBoxDist(float px, float py, float cx, float cy, float hx, float hy, float r) {
        float qx = Math.abs(px - cx) - (hx - r);
        float qy = Math.abs(py - cy) - (hy - r);
        float ox = Math.max(qx, 0f);
        float oy = Math.max(qy, 0f);
        return (float) Math.hypot(ox, oy) + Math.min(Math.max(qx, qy), 0f) - r;
    }

    private static void fillCircle(NativeImage img, float cx, float cy, float r, int color) {
        int minX = Math.max(0, (int) Math.floor(cx - r));
        int maxX = Math.min(img.getWidth() - 1, (int) Math.ceil(cx + r));
        int minY = Math.max(0, (int) Math.floor(cy - r));
        int maxY = Math.min(img.getHeight() - 1, (int) Math.ceil(cy + r));
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (Math.hypot(x - cx, y - cy) <= r) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static void strokeCircle(NativeImage img, float cx, float cy, float r, float thickness, int color) {
        int minX = Math.max(0, (int) Math.floor(cx - r - thickness));
        int maxX = Math.min(img.getWidth() - 1, (int) Math.ceil(cx + r + thickness));
        int minY = Math.max(0, (int) Math.floor(cy - r - thickness));
        int maxY = Math.min(img.getHeight() - 1, (int) Math.ceil(cy + r + thickness));
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                float d = (float) Math.hypot(x - cx, y - cy);
                if (Math.abs(d - r) <= thickness * 0.5f) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static void strokeArcRight(NativeImage img, float cx, float cy, float r, float thickness, int color) {
        int minX = Math.max(0, (int) Math.floor(cx));
        int maxX = Math.min(img.getWidth() - 1, (int) Math.ceil(cx + r + thickness));
        int minY = Math.max(0, (int) Math.floor(cy - r - thickness));
        int maxY = Math.min(img.getHeight() - 1, (int) Math.ceil(cy + r + thickness));
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                float d = (float) Math.hypot(x - cx, y - cy);
                if (x >= cx + r * 0.25f && Math.abs(d - r) <= thickness * 0.5f) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static void fillRoundedRect(NativeImage img, int x0, int y0, int x1, int y1, float r, int color) {
        float cx = (x0 + x1) * 0.5f;
        float cy = (y0 + y1) * 0.5f;
        float hx = (x1 - x0) * 0.5f;
        float hy = (y1 - y0) * 0.5f;
        for (int y = Math.max(0, y0); y <= Math.min(img.getHeight() - 1, y1); y++) {
            for (int x = Math.max(0, x0); x <= Math.min(img.getWidth() - 1, x1); x++) {
                if (signedRoundedBoxDist(x + 0.5f, y + 0.5f, cx, cy, hx, hy, r) <= 0f) {
                    img.setPixel(x, y, color);
                }
            }
        }
    }

    private static int withAlpha(int argb, int alphaByte) {
        return ((alphaByte & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int lerpArgb(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int oa = Math.round(aa + (ba - aa) * t);
        int or = Math.round(ar + (br - ar) * t);
        int og = Math.round(ag + (bg - ag) * t);
        int ob = Math.round(ab + (bb - ab) * t);
        return (oa << 24) | (or << 16) | (og << 8) | ob;
    }
}
