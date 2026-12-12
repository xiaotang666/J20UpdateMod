package com.xiaotang.j20updatemod.asm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * j20/ asm 替换数据仓库：扫描 j20/&lt;modid&gt;/&lt;mc版本组&gt;/ 建立 类→替换表 索引。
 * 仅消费 mods/ 已安装 mod 的交集（按需拉取）；单文件失败软跳过。
 */
public final class AsmDataStore {

    private static final Logger LOGGER = LogManager.getLogger("j20UpdateMod");

    private final Map<String, Map<String, String>> byClass = new LinkedHashMap<>();
    private final Map<String, Path> filesRoots = new LinkedHashMap<>();

    protected AsmDataStore() {
    }

    /** 空仓库（加载失败占位）。 */
    public static AsmDataStore empty() {
        return new AsmDataStore();
    }

    public static AsmDataStore load(Path gameDir, String mcGroup, Set<String> installedModIds) {
        AsmDataStore store = new AsmDataStore();
        Path root = gameDir.resolve("j20");
        if (mcGroup == null || mcGroup.isEmpty() || !Files.isDirectory(root)) {
            return store;
        }
        try (Stream<Path> mods = Files.list(root)) {
            mods.filter(Files::isDirectory).forEach(modDir -> {
                String modId = modDir.getFileName().toString();
                if (!installedModIds.contains(modId)
                        && !installedModIds.contains(ModIdScanner.normalize(modId))) {
                    return;
                }
                Path groupDir = modDir.resolve(mcGroup);
                if (!Files.isDirectory(groupDir)) {
                    return;
                }
                store.loadGroup(groupDir);
            });
        } catch (Throwable ignored) {
        }
        store.selfCheck(mcGroup);
        return store;
    }

    private void loadGroup(Path groupDir) {
        Path filesDir = groupDir.resolve("files");
        if (Files.isDirectory(filesDir)) {
            filesRoots.put(groupDir.getParent().getFileName().toString(), filesDir);
        }
        try (Stream<Path> walk = Files.walk(groupDir)) {
            walk.filter(p -> p.toString().endsWith(".json"))
                    .filter(p -> !p.getFileName().toString().equals("_meta.json"))
                    .filter(p -> !p.startsWith(groupDir.resolve("files")))
                    // FIX: 以版本组目录（j20/<modid>/<mc组>）为相对根——此前误以 modid
                    // 目录为根，键带上 "1.21/" 前缀，与真实类名永不匹配（asm 零命中）。
                    .forEach(json -> loadClassFile(groupDir, json));
        } catch (Throwable ignored) {
        }
    }

    private void loadClassFile(Path groupDir, Path json) {
        try {
            String rel = groupDir.relativize(json).toString().replace('\\', '/');
            String internalName = rel.substring(0, rel.length() - ".json".length());
            if (internalName.isEmpty() || internalName.contains("..")) {
                return;
            }
            JsonObject obj = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonArray pairs = obj.getAsJsonArray("pairs");
            if (pairs == null) {
                return;
            }
            Map<String, String> map = byClass.computeIfAbsent(internalName, k -> new LinkedHashMap<>());
            for (JsonElement el : pairs) {
                try {
                    JsonObject p = el.getAsJsonObject();
                    String key = p.get("key").getAsString();
                    String value = p.get("value").getAsString();
                    if (!key.isEmpty() && !value.isEmpty()) {
                        map.putIfAbsent(key, value);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (map.isEmpty()) {
                byClass.remove(internalName);
            }
        } catch (Throwable ignored) {
            // 软失败：单个数据文件坏不影响其余
        }
    }

    /** 加载后自检：类键不得带版本组前缀（回归防线，键形状错=零命中）。 */
    private void selfCheck(String mcGroup) {
        for (String key : byClass.keySet()) {
            if (key.startsWith(mcGroup + "/") || key.startsWith(mcGroup + ".")) {
                LOGGER.warn("[j20] asm 类键自检异常：{} 带版本组前缀（应为 com/foo/Bar 形态）——替换将零命中", key);
            }
        }
    }

    public boolean isEmpty() {
        return byClass.isEmpty() && filesRoots.isEmpty();
    }

    /** 目标类清单（internal 形式 com/foo/Bar）。 */
    public Set<String> classTargets() {
        return new LinkedHashSet<>(byClass.keySet());
    }

    public Map<String, String> pairsFor(String internalName) {
        Map<String, String> m = byClass.get(internalName);
        if (m == null && internalName != null) {
            m = byClass.get(internalName.replace('.', '/'));
        }
        return m == null ? Map.of() : m;
    }

    /** modid → files/ 树根目录。 */
    public Map<String, Path> filesRoots() {
        return filesRoots;
    }

    public int classCount() {
        return byClass.size();
    }
}
