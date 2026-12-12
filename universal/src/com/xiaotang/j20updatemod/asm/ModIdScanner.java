package com.xiaotang.j20updatemod.asm;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 扫描 mods/ 下 jar 的元数据，收集已安装 mod 的 modid（fabric.mod.json 的 id /
 * mods.toml / neoforge.mods.toml 的 modId）。用于 j20/ 数据的"按需拉取"交集判定。
 */
public final class ModIdScanner {

    private static final Pattern MOD_ID = Pattern.compile("modId\\s*=\\s*\"([^\"]+)\"");

    private ModIdScanner() {
    }

    /** 收集 mods/ 内所有 modid（小写、- 与 _ 归一后另存一份等价键）。单个 jar 失败跳过。 */
    public static Set<String> scan(Path gameDir) {
        Set<String> ids = new LinkedHashSet<>();
        Path mods = gameDir.resolve("mods");
        if (!Files.isDirectory(mods)) {
            return ids;
        }
        try (var stream = Files.list(mods)) {
            stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .forEach(p -> {
                        try {
                            scanJar(p, ids);
                        } catch (Throwable ignored) {
                        }
                    });
        } catch (Throwable ignored) {
        }
        return ids;
    }

    private static void scanJar(Path jar, Set<String> ids) throws Exception {
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            ZipEntry fabric = zf.getEntry("fabric.mod.json");
            if (fabric != null) {
                try (InputStream in = zf.getInputStream(fabric)) {
                    JsonObject obj = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    if (obj.has("id")) {
                        add(ids, obj.get("id").getAsString());
                    }
                } catch (Throwable ignored) {
                }
            }
            for (String meta : new String[]{"META-INF/mods.toml", "META-INF/neoforge.mods.toml"}) {
                ZipEntry e = zf.getEntry(meta);
                if (e == null) {
                    continue;
                }
                try (InputStream in = zf.getInputStream(e)) {
                    String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    Matcher m = MOD_ID.matcher(text);
                    while (m.find()) {
                        add(ids, m.group(1));
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void add(Set<String> ids, String id) {
        if (id != null && !id.isEmpty()) {
            ids.add(id);
            ids.add(normalize(id));
        }
    }

    /** modid 归一：小写、-/_ 等价（eternal_cultivation 与 eternal-cultivation 同键）。 */
    public static String normalize(String id) {
        return id.toLowerCase(Locale.ROOT).replace('-', '_');
    }
}
