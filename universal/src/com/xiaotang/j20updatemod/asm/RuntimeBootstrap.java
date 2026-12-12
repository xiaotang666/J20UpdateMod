package com.xiaotang.j20updatemod.asm;

import com.xiaotang.j20updatemod.J20Core;

import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 壳运行时自举（三个转换平台共用）：解析游戏目录与 MC 版本组 → 懒加载 j20/ 数据 → 提供类节点补丁。
 * 类替换在类加载期由各平台转换器调用 {@link #patchNode}；任何环节失败软降级（不补丁、不崩）。
 */
public final class RuntimeBootstrap {

    private static volatile AsmDataStore store;
    private static volatile boolean loaded;

    private RuntimeBootstrap() {
    }

    /** 懒加载并缓存 asm 数据仓库（首次调用扫描 mods/ 与 j20/ 求交集）。 */
    public static AsmDataStore store() {
        if (!loaded) {
            synchronized (RuntimeBootstrap.class) {
                if (!loaded) {
                    try {
                        Path gameDir = gameDir();
                        if (!com.xiaotang.j20updatemod.config.J20Config.load(gameDir).enableHardcodedPatch) {
                            store = AsmDataStore.empty();
                        } else {
                            String group = J20Core.versionGroup(detectMcVersion(gameDir));
                            store = AsmDataStore.load(gameDir, group, ModIdScanner.scan(gameDir));
                        }
                    } catch (Throwable t) {
                        store = AsmDataStore.empty();
                    }
                    loaded = true;
                }
            }
        }
        return store;
    }

    /**
     * 从转换服务面拉起更新器（FML 4.0.x 会把带 META-INF/services 的 jar 提前当服务提供者拿走，
     * 不进 mod 列表、@Mod 从不构造——VP 同款处境，故启动必须挂在这里；@Mod dispatcher 仅作备用入口）。
     * J20Core.start 幂等，多面重复调用安全。
     */
    public static void startUpdater(String loader) {
        try {
            if (!isClientish()) {
                return;
            }
            J20Core.start(null, null, loader);
        } catch (Throwable ignored) {
            // 软失败：更新器拉起失败不影响转换管线
        }
    }

    /** 客户端环境探测：Minecraft 客户端类可加载 → 客户端；仅服务端类 → 服务端；都不行按客户端处理。 */
    private static boolean isClientish() {
        ClassLoader cl = J20Core.class.getClassLoader();
        try {
            Class.forName("net.minecraft.client.Minecraft", false, cl);
            return true;
        } catch (Throwable ignored) {
        }
        try {
            Class.forName("net.minecraft.server.MinecraftServer", false, cl);
            return false;
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static final java.util.concurrent.atomic.AtomicLong PATCHED = new java.util.concurrent.atomic.AtomicLong();

    /** 对类节点按 j20/ 数据做字面量替换（软失败）；每 50 个类输出一行命中统计便于对账。 */
    public static void patchNode(String classInternalName, ClassNode node) {
        try {
            AsmDataStore s = store();
            if (!s.isEmpty()) {
                PatchCore.patchNode(node, s.pairsFor(classInternalName));
                long n = PATCHED.incrementAndGet();
                if (n % 50 == 1) {
                    org.apache.logging.log4j.LogManager.getLogger("j20UpdateMod")
                            .info("[j20] asm命中统计（{} 个类已处理）: {}", n, PatchCore.stats());
                }
            }
        } catch (Throwable ignored) {
        }
    }

    static Path gameDir() {
        String prop = System.getProperty("j20.gameDir");
        if (prop != null && !prop.isEmpty()) {
            return Paths.get(prop).toAbsolutePath().normalize();
        }
        return Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
    }

    /** 版本探测（转换期比 mod 初始化更早，走反射 + 版本目录名回退链）。 */
    static String detectMcVersion(Path gameDir) {
        String v = J20Core.detectMcVersion();
        if (v != null && !v.isEmpty()) {
            return v;
        }
        try {
            Class<?> fl = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object inst = fl.getMethod("getInstance").invoke(null);
            Object cont = fl.getMethod("getModContainer", String.class).invoke(inst, "minecraft");
            Object optCont = cont;
            Object opt = optCont.getClass().getMethod("orElse", Object.class).invoke(optCont, (Object) null);
            if (opt != null) {
                Object meta = opt.getClass().getMethod("getMetadata").invoke(opt);
                Object ver = meta.getClass().getMethod("getVersion").invoke(meta);
                if (ver != null) {
                    return ver.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            // 版本隔离实例目录名回退：1.21.4-NeoForge_21.4.161 → 1.21.4
            String dirName = gameDir.getFileName().toString();
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^(\\d+\\.\\d+(?:\\.\\d+)?)").matcher(dirName);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
