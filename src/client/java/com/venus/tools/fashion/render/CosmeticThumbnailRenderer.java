package com.venus.tools.fashion.render;

import com.geckolib.cache.model.BakedGeoModel;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.venus.tools.ToolsClient;
import com.venus.tools.fashion.cosmetic.CosmeticCategory;
import com.venus.tools.fashion.cosmetic.CosmeticDefinition;
import com.venus.tools.fashion.cosmetic.CosmeticResourceId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 时装 3D 立体缩略图渲染器。
 *
 * <p>旧版衣柜界面直接把整张 {@code texture.png} UV 贴图平铺到卡片方块上，导致大量纯底色/小 UV 块的时装
 * 显示成毫无辨识度的纯色方块。本类复用生产几何渲染路径 {@link GeoModelRenderer} 收集模型的全部四边形，
 * 结合 {@link NativeImage} 在 CPU 侧执行 Z-buffer 透视软光栅化（含 Alpha Cutout、方向光照与自发光叠加），
 * 生成透明背景的 MC 等轴测 3D 立体模型图并注册为 {@link DynamicTexture}。
 */
public final class CosmeticThumbnailRenderer {

    private static final int CARD_SIZE = 72;
    private static final int PREVIEW_SIZE = 128;
    private static final int ALPHA_CUTOUT = 26;
    private static final double DEFAULT_PITCH_DEG = 18.0;
    private static final double FOV_Y_DEG = 30.0;
    private static final double MARGIN = 1.18;

    private static final Map<String, Identifier> CARD_THUMBS = new ConcurrentHashMap<>();
    private static final Set<String> FAILED_IDS = ConcurrentHashMap.newKeySet();
    private static final Set<Identifier> REGISTERED_TEXTURES = ConcurrentHashMap.newKeySet();
    private static final Object LOCK = new Object();

    /** 右侧交互预览旋转用的复用纹理 ID（覆写同一槽位防止频繁旋转导致显存泄漏）。 */
    private static final Identifier PREVIEW_DYNAMIC_ID =
            Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, "ui/preview_3d_active");

    private CosmeticThumbnailRenderer() {
    }

    /**
     * 获取或烘焙一件时装的 3D 卡片缩略图；失败返回 {@code null}（调用方可安全退回原始贴图）。
     */
    public static Identifier getCardThumbnail(CosmeticDefinition definition, CosmeticAssets.Entry assets) {
        if (definition == null || assets == null || assets.model() == null) {
            return null;
        }
        String key = definition.id();
        Identifier cached = CARD_THUMBS.get(key);
        if (cached != null) {
            return cached;
        }
        if (FAILED_IDS.contains(key)) {
            return null;
        }
        try {
            double defaultYaw = defaultYawFor(definition);
            NativeImage rendered = renderToImage(definition, assets.model(), CARD_SIZE, defaultYaw, DEFAULT_PITCH_DEG);
            if (rendered == null) {
                FAILED_IDS.add(key);
                return null;
            }
            Identifier id = Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID,
                    CosmeticResourceId.pathFor(definition.packId(), definition.localId(), "thumb3d"));
            if (!registerTexture(id, rendered, "vmtools/thumb3d/" + key)) {
                FAILED_IDS.add(key);
                return null;
            }
            CARD_THUMBS.put(key, id);
            return id;
        } catch (Throwable t) {
            FAILED_IDS.add(key);
            ToolsClient.LOGGER.debug("烘焙时装 {} 的 3D 缩略图失败（已降级回退）: {}", key, t.toString());
            return null;
        }
    }

    /**
     * 按指定偏航角渲染右侧大预览图的 3D 模型纹理（支持拖动旋转 360°）。
     *
     * @return 成功返回 {@link #PREVIEW_DYNAMIC_ID}，失败返回 {@code null}
     */
    public static Identifier renderPreview(CosmeticDefinition definition, CosmeticAssets.Entry assets,
                                           double yawDegrees, double pitchDegrees) {
        if (definition == null || assets == null || assets.model() == null) {
            return null;
        }
        try {
            NativeImage rendered = renderToImage(definition, assets.model(), PREVIEW_SIZE, yawDegrees, pitchDegrees);
            if (rendered == null) {
                return null;
            }
            if (!registerTexture(PREVIEW_DYNAMIC_ID, rendered, "vmtools/preview3d")) {
                return null;
            }
            return PREVIEW_DYNAMIC_ID;
        } catch (Throwable t) {
            ToolsClient.LOGGER.debug("渲染时装 {} 的 3D 预览图失败: {}", definition.id(), t.toString());
            return null;
        }
    }

    /** 根据分类与骨骼给出最直观的默认观察角。 */
    public static double defaultYawFor(CosmeticDefinition definition) {
        if (definition == null) {
            return 35.0;
        }
        CosmeticCategory cat = definition.category();
        if (cat == CosmeticCategory.WINGS || cat == CosmeticCategory.CAPE || cat == CosmeticCategory.BACK) {
            // 翅膀/披风/背饰通常背向 +Z，用斜后视角能看清主造型与立体感
            return 145.0;
        }
        return 35.0;
    }

    /** 清空全部缩略图缓存并释放已注册动态纹理。 */
    public static void invalidate() {
        CARD_THUMBS.clear();
        FAILED_IDS.clear();
        synchronized (LOCK) {
            if (REGISTERED_TEXTURES.isEmpty()) {
                return;
            }
            Set<Identifier> released = new java.util.HashSet<>();
            try {
                Minecraft mc = Minecraft.getInstance();
                TextureManager tm = mc == null ? null : mc.getTextureManager();
                if (tm != null) {
                    for (Identifier id : REGISTERED_TEXTURES) {
                        try {
                            tm.release(id);
                            released.add(id);
                        } catch (Throwable t) {
                            ToolsClient.LOGGER.debug("释放 3D 缩略图纹理失败 {}: {}", id, t.toString());
                        }
                    }
                }
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("获取 TextureManager 失败: {}", t.toString());
            } finally {
                REGISTERED_TEXTURES.removeAll(released);
            }
        }
    }

    private static boolean registerTexture(Identifier id, NativeImage image, String debugName) {
        synchronized (LOCK) {
            boolean registered = false;
            try {
                Minecraft mc = Minecraft.getInstance();
                TextureManager tm = mc == null ? null : mc.getTextureManager();
                if (tm == null) {
                    return false;
                }
                if (REGISTERED_TEXTURES.contains(id)) {
                    tm.release(id);
                }
                tm.register(id, new DynamicTexture(() -> debugName, image));
                registered = true;
                REGISTERED_TEXTURES.add(id);
                return true;
            } catch (Throwable t) {
                return false;
            } finally {
                if (!registered) {
                    image.close();
                }
            }
        }
    }

    // ==================== 几何收集与 CPU 软光栅化 ====================

    /**
     * 纯 CPU 光栅渲染一件时装的模型为 {@link NativeImage}（不触发 GL 纹理上传，方便单元测试与离线检验）。
     */
    public static NativeImage renderImage(CosmeticDefinition def, BakedGeoModel model,
                                        int size, double yawDeg, double pitchDeg) {
        return renderToImage(def, model, size, yawDeg, pitchDeg);
    }

    private static NativeImage renderToImage(CosmeticDefinition def, BakedGeoModel model,
                                             int size, double yawDeg, double pitchDeg) {
        if (def == null || model == null || size <= 0) {
            return null;
        }
        Path texFile = def.textureFile();
        if (texFile == null || !Files.exists(texFile)) {
            return null;
        }

        // 1) 收集全模型几何（复用生产级 GeoModelRenderer，保证骨骼 pivot/旋转/缩放完全还原）
        QuadCollector collector = new QuadCollector();
        PoseStack rootStack = new PoseStack();
        GeoModelRenderer.render(model, rootStack.last(), collector, 0xF000F0, 0, 0xFFFFFFFF);
        if (collector.quads.isEmpty()) {
            return null;
        }

        // 2) 读取主贴图与可选自发光贴图（先校验 PNG IHDR 尺寸，防止解压炸弹 OOM）
        NativeImage texImg = null;
        NativeImage emImg = null;
        try {
            texImg = CosmeticAssets.readValidatedPng(texFile, CosmeticAssets.MAX_TEXTURE_PIXELS);
            int tw = texImg.getWidth();
            int th = texImg.getHeight();
            int[] texPixels = new int[tw * th];
            for (int y = 0; y < th; y++) {
                for (int x = 0; x < tw; x++) {
                    texPixels[y * tw + x] = texImg.getPixel(x, y);
                }
            }

            int[] emPixels = null;
            int ew = 0;
            int eh = 0;
            Path emFile = def.emissiveFile();
            if (emFile != null && Files.exists(emFile)) {
                try {
                    emImg = CosmeticAssets.readValidatedPng(emFile, CosmeticAssets.MAX_TEXTURE_PIXELS);
                    ew = emImg.getWidth();
                    eh = emImg.getHeight();
                    emPixels = new int[ew * eh];
                    for (int y = 0; y < eh; y++) {
                        for (int x = 0; x < ew; x++) {
                            emPixels[y * ew + x] = emImg.getPixel(x, y);
                        }
                    }
                } catch (Throwable ignored) {
                    emPixels = null;
                }
            }

            return rasterize(collector.quads, size, yawDeg, pitchDeg,
                    texPixels, tw, th, emPixels, ew, eh);
        } catch (Throwable t) {
            return null;
        } finally {
            if (texImg != null) {
                texImg.close();
            }
            if (emImg != null) {
                emImg.close();
            }
        }
    }

    private static NativeImage rasterize(List<Quad> quads, int size, double yawDeg, double pitchDeg,
                                         int[] tex, int tw, int th,
                                         int[] emTex, int ew, int eh) {
        // 计算顶点精确包围盒（去掉完全纯透明四面体会影响居中的情况较少，直接按所有几何顶点居中）
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        List<double[]> allPts = new ArrayList<>(quads.size() * 4);
        for (Quad q : quads) {
            for (int i = 0; i < 4; i++) {
                double px = q.x[i], py = q.y[i], pz = q.z[i];
                if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) {
                    continue;
                }
                if (px < minX) minX = px;
                if (py < minY) minY = py;
                if (pz < minZ) minZ = pz;
                if (px > maxX) maxX = px;
                if (py > maxY) maxY = py;
                if (pz > maxZ) maxZ = pz;
                allPts.add(new double[]{px, py, pz});
            }
        }
        if (allPts.isEmpty() || minX > maxX) {
            return null;
        }

        double cx = (minX + maxX) * 0.5;
        double cy = (minY + maxY) * 0.5;
        double cz = (minZ + maxZ) * 0.5;

        // 相机朝向向量：由中心指向相机
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(pitchDeg);
        double cosP = Math.cos(pitchRad);
        double[] dirToEye = new double[]{
                Math.sin(yawRad) * cosP,
                Math.sin(pitchRad),
                -Math.cos(yawRad) * cosP
        };
        double[] forward = new double[]{-dirToEye[0], -dirToEye[1], -dirToEye[2]};
        double[] worldUp = Math.abs(dirToEye[1]) > 0.95 ? new double[]{0.0, 0.0, -1.0} : new double[]{0.0, 1.0, 0.0};
        double[] right = normalize(cross(forward, worldUp));
        double[] up = normalize(cross(right, forward));

        double tanV = Math.tan(Math.toRadians(FOV_Y_DEG) * 0.5);
        double tanH = tanV;

        double dist = 0.5;
        for (double[] p : allPts) {
            double rx = p[0] - cx;
            double ry = p[1] - cy;
            double rz = p[2] - cz;
            double camX = rx * right[0] + ry * right[1] + rz * right[2];
            double camY = rx * up[0] + ry * up[1] + rz * up[2];
            double camF = rx * forward[0] + ry * forward[1] + rz * forward[2];
            dist = Math.max(dist, Math.abs(camX) / tanH - camF);
            dist = Math.max(dist, Math.abs(camY) / tanV - camF);
        }
        dist = Math.max(dist * MARGIN, 0.4);

        double eyeX = cx + dirToEye[0] * dist;
        double eyeY = cy + dirToEye[1] * dist;
        double eyeZ = cz + dirToEye[2] * dist;

        // 相机随动双方向打光
        double[] keyLight = normalize(new double[]{
                -0.25 * right[0] + 0.65 * up[0] - 0.95 * forward[0],
                -0.25 * right[1] + 0.65 * up[1] - 0.95 * forward[1],
                -0.25 * right[2] + 0.65 * up[2] - 0.95 * forward[2]
        });
        double[] fillLight = normalize(new double[]{
                0.45 * right[0] + 0.15 * up[0] - 0.60 * forward[0],
                0.45 * right[1] + 0.15 * up[1] - 0.60 * forward[1],
                0.45 * right[2] + 0.15 * up[2] - 0.60 * forward[2]
        });

        int[] buf = new int[size * size];
        float[] zbuf = new float[size * size];
        java.util.Arrays.fill(zbuf, Float.POSITIVE_INFINITY);

        double[] sx = new double[4], sy = new double[4], sz = new double[4];
        for (Quad q : quads) {
            boolean behind = false;
            for (int i = 0; i < 4; i++) {
                double rx = q.x[i] - eyeX;
                double ry = q.y[i] - eyeY;
                double rz = q.z[i] - eyeZ;
                double camZ = rx * forward[0] + ry * forward[1] + rz * forward[2];
                if (camZ <= 0.02) {
                    behind = true;
                    break;
                }
                double camX = rx * right[0] + ry * right[1] + rz * right[2];
                double camY = rx * up[0] + ry * up[1] + rz * up[2];
                double ndcX = camX / (camZ * tanH);
                double ndcY = camY / (camZ * tanV);
                sx[i] = (ndcX * 0.5 + 0.5) * size;
                sy[i] = (0.5 - ndcY * 0.5) * size;
                sz[i] = camZ;
            }
            if (behind) {
                continue;
            }

            // 计算面照明系数（双面兜底取绝对值或背面微压暗）
            double ndotl1 = Math.max(0.0, q.nx * keyLight[0] + q.ny * keyLight[1] + q.nz * keyLight[2]);
            double ndotl2 = Math.max(0.0, q.nx * fillLight[0] + q.ny * fillLight[1] + q.nz * fillLight[2]);
            double backFallback = Math.max(0.0, -(q.nx * keyLight[0] + q.ny * keyLight[1] + q.nz * keyLight[2])) * 0.45;
            double lightFactor = Math.min(1.0, 0.48 + 0.40 * Math.max(ndotl1, backFallback) + 0.16 * ndotl2);

            drawTriangle(buf, zbuf, size,
                    sx[0], sy[0], sz[0], q.u[0], q.v[0],
                    sx[1], sy[1], sz[1], q.u[1], q.v[1],
                    sx[2], sy[2], sz[2], q.u[2], q.v[2],
                    lightFactor, tex, tw, th, emTex, ew, eh);
            drawTriangle(buf, zbuf, size,
                    sx[0], sy[0], sz[0], q.u[0], q.v[0],
                    sx[2], sy[2], sz[2], q.u[2], q.v[2],
                    sx[3], sy[3], sz[3], q.u[3], q.v[3],
                    lightFactor, tex, tw, th, emTex, ew, eh);
        }

        // 检查是否有任何可见像素（如果整张贴图透明则返回 null 触发安全降级）
        boolean anyVisible = false;
        for (int p : buf) {
            if ((p >>> 24) != 0) {
                anyVisible = true;
                break;
            }
        }
        if (!anyVisible) {
            return null;
        }

        NativeImage out = new NativeImage(size, size, true);
        for (int y = 0; y < size; y++) {
            int row = y * size;
            for (int x = 0; x < size; x++) {
                int argb = buf[row + x];
                if (argb != 0) {
                    out.setPixel(x, y, argb);
                }
            }
        }
        return out;
    }

    private static void drawTriangle(int[] buf, float[] zbuf, int size,
                                     double x0, double y0, double z0, float u0, float v0,
                                     double x1, double y1, double z1, float u1, float v1,
                                     double x2, double y2, double z2, float u2, float v2,
                                     double light, int[] tex, int tw, int th,
                                     int[] emTex, int ew, int eh) {
        double area = edge(x0, y0, x1, y1, x2, y2);
        if (Math.abs(area) < 1.0e-5) {
            return;
        }
        double invArea = 1.0 / area;

        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(size - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(size - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));

        double invZ0 = 1.0 / z0, invZ1 = 1.0 / z1, invZ2 = 1.0 / z2;
        double uOverZ0 = u0 * invZ0, vOverZ0 = v0 * invZ0;
        double uOverZ1 = u1 * invZ1, vOverZ1 = v1 * invZ1;
        double uOverZ2 = u2 * invZ2, vOverZ2 = v2 * invZ2;

        for (int py = minY; py <= maxY; py++) {
            double sampleY = py + 0.5;
            for (int px = minX; px <= maxX; px++) {
                double sampleX = px + 0.5;
                double w0 = edge(x1, y1, x2, y2, sampleX, sampleY) * invArea;
                double w1 = edge(x2, y2, x0, y0, sampleX, sampleY) * invArea;
                double w2 = edge(x0, y0, x1, y1, sampleX, sampleY) * invArea;
                if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) {
                    continue;
                }
                double invZ = w0 * invZ0 + w1 * invZ1 + w2 * invZ2;
                if (invZ <= 0.0) {
                    continue;
                }
                float z = (float) (1.0 / invZ);
                int idx = py * size + px;
                if (z >= zbuf[idx] - 1.0e-4f) {
                    continue;
                }

                float u = (float) ((w0 * uOverZ0 + w1 * uOverZ1 + w2 * uOverZ2) * z);
                float v = (float) ((w0 * vOverZ0 + w1 * vOverZ1 + w2 * vOverZ2) * z);

                int tx = clampTexCoord(u, tw);
                int ty = clampTexCoord(v, th);
                int sample = tex[ty * tw + tx];
                int alpha = (sample >>> 24) & 0xFF;
                if (alpha < ALPHA_CUTOUT) {
                    continue;
                }

                zbuf[idx] = z;

                double lf = light;
                if (emTex != null) {
                    int ex = clampTexCoord(u, ew);
                    int ey = clampTexCoord(v, eh);
                    int emSample = emTex[ey * ew + ex];
                    if (((emSample >>> 24) & 0xFF) >= ALPHA_CUTOUT) {
                        // 自发光区域满亮（优先混合 emissive 色）
                        sample = emSample;
                        lf = 1.0;
                    }
                }

                int r = Math.min(255, (int) Math.round(((sample >>> 16) & 0xFF) * lf));
                int g = Math.min(255, (int) Math.round(((sample >>> 8) & 0xFF) * lf));
                int b = Math.min(255, (int) Math.round((sample & 0xFF) * lf));
                buf[idx] = (alpha << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }

    private static int clampTexCoord(float uv, int size) {
        if (!Float.isFinite(uv) || size <= 1) {
            return 0;
        }
        int c = (int) Math.floor(uv * size);
        return c < 0 ? 0 : (c >= size ? size - 1 : c);
    }

    private static double edge(double ax, double ay, double bx, double by, double cx, double cy) {
        return (cx - ax) * (by - ay) - (cy - ay) * (bx - ax);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]
        };
    }

    private static double[] normalize(double[] v) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1e-9) {
            return new double[]{0.0, 0.0, 1.0};
        }
        return new double[]{v[0] / len, v[1] / len, v[2] / len};
    }

    // ==================== Quad 录制数据结构 ====================

    private static final class Quad {
        final float[] x = new float[4];
        final float[] y = new float[4];
        final float[] z = new float[4];
        final float[] u = new float[4];
        final float[] v = new float[4];
        double nx, ny, nz;
    }

    private static final class QuadCollector implements VertexConsumer {
        final List<Quad> quads = new ArrayList<>();
        private Quad current;
        private int count;

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v,
                              int overlay, int light, float nx, float ny, float nz) {
            if (current == null) {
                current = new Quad();
                count = 0;
            }
            int i = count;
            current.x[i] = x;
            current.y[i] = y;
            current.z[i] = z;
            current.u[i] = u;
            current.v[i] = v;
            current.nx = nx;
            current.ny = ny;
            current.nz = nz;
            count++;
            if (count == 4) {
                quads.add(current);
                current = null;
                count = 0;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (current == null || count >= 4) {
                current = new Quad();
                count = 0;
            }
            current.x[count] = x;
            current.y[count] = y;
            current.z[count] = z;
            count++;
            if (count == 4) {
                quads.add(current);
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (current != null && count > 0) {
                int idx = count - 1;
                current.u[idx] = u;
                current.v[idx] = v;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            if (current != null) {
                current.nx = nx;
                current.ny = ny;
                current.nz = nz;
            }
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
