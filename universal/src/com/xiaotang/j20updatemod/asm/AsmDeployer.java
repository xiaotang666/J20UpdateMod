package com.xiaotang.j20updatemod.asm;

import com.xiaotang.j20updatemod.download.Manifest;
import com.xiaotang.j20updatemod.download.PackDownloader;
import com.xiaotang.j20updatemod.download.Sources;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * asm 替换数据部署（更新工具侧，仅负责把数据放到 j20/）：
 * 下载 asm-data-{组}.zip → 整体解压到 .minecraft/j20/（zip 根即 modid）。
 * 路径穿越校验照旧；旧 VP 时代残留（vaultpatcher/modules、cache）直接清理（VP 已退役）。
 */
public final class AsmDeployer {

    private static final Logger LOGGER = LogManager.getLogger("j20UpdateMod");

    public record Result(boolean changed, int fileCount) {
    }

    private AsmDeployer() {
    }

    /** 部署 asm 替换数据到 j20/；manifest 无 asm_packages 条目时跳过（汉化库尚未发布）。 */
    public static Result deploy(Path gameDir, Path cacheDir, Manifest manifest, String mcGroup,
                                String version, List<Sources.Source> ordered) {
        Manifest.AssetEntry entry = manifest.findAsmPack(mcGroup);
        if (entry == null) {
            LOGGER.info("[j20] manifest 暂无 asm 替换数据条目（asm_packages），跳过");
            return new Result(false, 0);
        }
        LOGGER.info("[j20] asm 替换数据: {}（{} 字节）", entry.assetName, entry.size);
        try {
            Path zip = PackDownloader.ensureAsmData(cacheDir, entry, version, ordered).file();
            return extract(zip, gameDir.resolve("j20"));
        } catch (IOException e) {
            LOGGER.warn("[j20] asm 替换数据部署失败（下次启动重试）: {}", e.toString());
            return new Result(false, 0);
        }
    }

    /**
     * 解压 asm-data zip 到 j20/：zip 根即 modid（&lt;modid&gt;/&lt;mc版本组&gt;/…）。
     * 路径穿越（.. / 绝对路径）一律拒收；目标文件内容一致跳过写；每 &lt;modid&gt;/&lt;组&gt;/ 以 zip 为准同步。
     */
    static Result extract(Path zip, Path targetRoot) throws IOException {
        int count = 0;
        boolean changed = false;
        Set<String> seen = new LinkedHashSet<>();
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().replace('\\', '/');
                if (entry.isDirectory() || name.endsWith("/")) {
                    continue;
                }
                if (name.startsWith("/") || name.contains("..") || name.contains(":")) {
                    throw new IOException("asm 包含非法路径，拒收: " + name);
                }
                Path target = targetRoot.resolve(name).normalize();
                if (!target.startsWith(targetRoot)) {
                    throw new IOException("asm 包含路径穿越条目，拒收: " + name);
                }
                seen.add(name);
                byte[] data;
                try (InputStream in = zf.getInputStream(entry)) {
                    data = in.readAllBytes();
                }
                if (Files.exists(target) && Arrays.equals(Files.readAllBytes(target), data)) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                Path tmp = target.resolveSibling(target.getFileName() + ".j20tmp");
                Files.write(tmp, data);
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                changed = true;
                count++;
            }
        }
        // zip 未再携带的旧数据清理（仅限本 zip 涉及的 <modid>/<组>/ 子树，防陈旧替换表残留）
        changed |= pruneStale(targetRoot, seen);
        return new Result(changed, count);
    }

    private static boolean pruneStale(Path targetRoot, Set<String> seen) throws IOException {
        // 只在 zip 携带的 <modid>/<组>/ 前缀子树内清理（不动其他组/其他 modid/状态文件）
        Set<String> prefixes = new LinkedHashSet<>();
        for (String name : seen) {
            String[] parts = name.split("/");
            if (parts.length >= 3) {
                prefixes.add(parts[0] + "/" + parts[1]);
            }
        }
        boolean pruned = false;
        for (String prefix : prefixes) {
            Path sub = targetRoot.resolve(prefix);
            if (!Files.isDirectory(sub)) {
                continue;
            }
            try (var walk = Files.walk(sub)) {
                for (Path p : (Iterable<Path>) walk.filter(f -> Files.isRegularFile(f))::iterator) {
                    String rel = targetRoot.relativize(p).toString().replace('\\', '/');
                    if (!seen.contains(rel)) {
                        Files.deleteIfExists(p);
                        LOGGER.info("[j20] 清理陈旧 asm 数据: {}", rel);
                        pruned = true;
                    }
                }
            }
        }
        return pruned;
    }

    /**
     * 清理 VP 时代残留（VP 已退役）：vaultpatcher/modules（旧模块 JSON）与 vaultpatcher/cache（旧转换缓存）。
     * 返回是否清了东西（供提示）。vaultpatcher/ 本身含用户配置时不动，提示可手动删。
     */
    public static boolean cleanupLegacyVp(Path gameDir) {
        Path vp = gameDir.resolve("vaultpatcher");
        if (!Files.isDirectory(vp)) {
            return false;
        }
        boolean deleted = deleteTree(vp.resolve("modules")) | deleteTree(vp.resolve("cache"));
        return deleted || Files.isDirectory(vp);
    }

    private static boolean deleteTree(Path root) {
        if (!Files.isDirectory(root)) {
            return false;
        }
        try (var walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
