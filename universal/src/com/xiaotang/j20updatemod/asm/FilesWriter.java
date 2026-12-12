package com.xiaotang.j20updatemod.asm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * files/ 树写入器（启动早期执行）：把 j20/&lt;modid&gt;/&lt;mc版本组&gt;/files/ 镜像写入游戏根。
 * 版本戳防覆盖用户手改：记录"我方写入内容的哈希"，目标文件被用户改过（哈希不符）则跳过不覆盖。
 */
public final class FilesWriter {

    private static final Logger LOGGER = LogManager.getLogger("j20UpdateMod");
    private static final String STATE_FILE = ".files-state.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private FilesWriter() {
    }

    /** 应用全部 files/ 树；返回写入文件数。 */
    public static int apply(Path gameDir, AsmDataStore store) {
        if (store.filesRoots().isEmpty()) {
            return 0;
        }
        Path statePath = gameDir.resolve("j20").resolve(STATE_FILE);
        Map<String, String> state = loadState(statePath);
        int written = 0;
        for (Map.Entry<String, Path> root : store.filesRoots().entrySet()) {
            try (Stream<Path> walk = Files.walk(root.getValue())) {
                for (Path src : (Iterable<Path>) walk.filter(f -> Files.isRegularFile(f))::iterator) {
                    // 落点 = files/ 树内部镜像的游戏根相对路径
                    String gameRel = root.getValue().relativize(src).toString().replace('\\', '/');
                    Path target = gameDir.resolve(gameRel).normalize();
                    if (!target.startsWith(gameDir)) {
                        continue;
                    }
                    written += writeOne(src, target, gameRel, state) ? 1 : 0;
                }
            } catch (Throwable t) {
                LOGGER.warn("[j20] files/ 树写入失败 {}: {}", root.getKey(), t.toString());
            }
        }
        saveState(statePath, state);
        return written;
    }

    private static boolean writeOne(Path src, Path target, String rel, Map<String, String> state) {
        try {
            byte[] data = Files.readAllBytes(src);
            String newHash = hash(data);
            if (!Files.exists(target)) {
                Files.createDirectories(target.getParent());
                Files.write(target, data);
                state.put(rel, newHash);
                LOGGER.info("[j20] 写入游戏根文件: {}", rel);
                return true;
            }
            String curHash = hash(Files.readAllBytes(target));
            String recorded = state.get(rel);
            if (recorded == null || !recorded.equals(curHash)) {
                LOGGER.info("[j20] 跳过 {}（本地已有且非我方上次写入内容，尊重用户修改）", rel);
                return false;
            }
            if (curHash.equals(newHash)) {
                return false;
            }
            Files.write(target, data);
            state.put(rel, newHash);
            LOGGER.info("[j20] 更新游戏根文件: {}", rel);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[j20] 文件写入失败 {}: {}", rel, t.toString());
            return false;
        }
    }

    private static Map<String, String> loadState(Path statePath) {
        try {
            if (Files.exists(statePath)) {
                Map<String, String> m = GSON.fromJson(Files.readString(statePath, StandardCharsets.UTF_8),
                        new TypeToken<LinkedHashMap<String, String>>() {
                        }.getType());
                if (m != null) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return new LinkedHashMap<>();
    }

    private static void saveState(Path statePath, Map<String, String> state) {
        try {
            Files.createDirectories(statePath.getParent());
            Files.writeString(statePath, GSON.toJson(state), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }

    private static String hash(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(data)) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return String.valueOf(data.length);
        }
    }
}
