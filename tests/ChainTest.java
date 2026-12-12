import com.xiaotang.j20updatemod.J20Core;
import com.xiaotang.j20updatemod.download.Manifest;
import com.xiaotang.j20updatemod.download.ManifestFetcher;
import com.xiaotang.j20updatemod.download.MirrorSelector;
import com.xiaotang.j20updatemod.download.PackDownloader;
import com.xiaotang.j20updatemod.download.Sources;
import com.xiaotang.j20updatemod.util.MD5Util;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** j20UpdateMod 核心链路冒烟测试（真实网络 + 真实汉化库接口）。 */
public class ChainTest {

    static int passed = 0;
    static int failed = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("[PASS] " + name + (detail.isEmpty() ? "" : "  <- " + detail));
        } else {
            failed++;
            System.out.println("[FAIL] " + name + "  <- " + detail);
        }
    }

    static void deleteRecursively(Path p) throws IOException {
        if (!Files.exists(p)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(p)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                try {
                    Files.delete(f);
                } catch (IOException ignored) {
                }
            });
        }
    }

    public static void main(String[] args) throws Exception {
        Path base = Path.of("C:/Users/Administrator/AppData/Local/hermes/cache/scratch/j20test");
        Path cacheDir = base.resolve("j20update-cache");
        Path gameDir = base.resolve("game");
        // 清场：固定目录会被上一次运行的缓存/部署残留污染（空包容错场景曾因此误报）
        deleteRecursively(cacheDir);
        deleteRecursively(gameDir);
        deleteRecursively(base.resolve("game2"));
        Files.createDirectories(cacheDir);
        Files.createDirectories(gameDir);

        // ---- 1. 内置 sources.json + 镜像源排序 ----
        Sources sources = Sources.loadBuiltin();
        List<Sources.Source> cnFirst = MirrorSelector.order(sources.sources, true);
        List<Sources.Source> globalFirst = MirrorSelector.order(sources.sources, false);
        check("sources 内置加载", sources.sources.size() >= 2, sources.sources.size() + " 个源");
        check("zh_cn 时国内源优先", cnFirst.get(0).isCn(), cnFirst.get(0).id);
        check("非中文时 GitHub 优先", !globalFirst.get(0).isCn(), globalFirst.get(0).id);

        String url = MirrorSelector.assetUrl(cnFirst.get(0), "2026.10.03-004", "pack-1.21-neoforge.zip",
                "https://github.com/x/y/releases/download/v/pack-1.21-neoforge.zip");
        check("asset_url_template 占位符展开",
                url.contains("pack-1.21-neoforge.zip") && url.contains("github.com/x/y/releases/download/v/pack-1.21-neoforge.zip"), url);

        // ---- 2. manifest 获取 + 冻结接口校验 ----
        Manifest manifest = ManifestFetcher.fetch(cacheDir, cnFirst, "1.21", "neoforge");
        check("manifest 获取成功", manifest != null && manifest.latest != null, "版本 " + manifest.latest.version);
        check("版本号格式 YYYY.MM.DD-NNN", Manifest.VERSION_PATTERN.matcher(manifest.latest.version).matches(),
                manifest.latest.version);
        check("清单缓存写入", Files.exists(cacheDir.resolve("manifest.json")), cacheDir.resolve("manifest.json").toString());

        Manifest.PackEntry pack = manifest.findPack("1.21", "neoforge");
        check("按版本组/加载器定位资源包（fo 共用）", pack != null && "pack-1.21-forge.zip".equals(pack.assetName),
                pack == null ? "未找到" : pack.assetName + " md5=" + pack.md5);
        Manifest.PackEntry faPack = manifest.findPack("1.21", "fabric");
        check("fabric 资产独立", faPack != null && "pack-1.21-fabric.zip".equals(faPack.assetName),
                faPack == null ? "未找到" : faPack.assetName);
        check("校验器拒绝未知版本组", manifest.validate("9.9", "neoforge") != null, manifest.validate("9.9", "neoforge"));

        // ---- 2b. J20Core.versionGroup：MC 版本 → manifest mc_version 键（回归：曾误用 1.21.1 当组键）----
        check("版本组映射 1.21.4→1.21", "1.21".equals(J20Core.versionGroup("1.21.4")), J20Core.versionGroup("1.21.4"));
        check("版本组映射 1.21.1→1.21", "1.21".equals(J20Core.versionGroup("1.21.1")), J20Core.versionGroup("1.21.1"));
        check("版本组映射 1.20.1→1.20", "1.20".equals(J20Core.versionGroup("1.20.1")), J20Core.versionGroup("1.20.1"));
        check("版本组映射 26.1.2→26.1", "26.1".equals(J20Core.versionGroup("26.1.2")), J20Core.versionGroup("26.1.2"));
        check("版本组映射 26.2→26.2", "26.2".equals(J20Core.versionGroup("26.2")), J20Core.versionGroup("26.2"));
        check("版本组映射 26.4→26.4（MC 26.4 适配）", "26.4".equals(J20Core.versionGroup("26.4")), J20Core.versionGroup("26.4"));
        check("版本组映射 26.4.1→26.4", "26.4".equals(J20Core.versionGroup("26.4.1")), J20Core.versionGroup("26.4.1"));
        check("版本识别失败时组为空（不乱猜最新组，回归：曾误找 26.4 资源包）", "".equals(J20Core.versionGroup("")), J20Core.versionGroup(""));
        check("实例目录名回退 1.21.1-NeoForge_21.1.268→1.21.1", "1.21.1".equals(
                J20Core.versionFromDirName(java.nio.file.Paths.get("x/1.21.1-NeoForge_21.1.268"))),
                J20Core.versionFromDirName(java.nio.file.Paths.get("x/1.21.1-NeoForge_21.1.268")));
        for (String v : new String[]{"1.21.4", "1.20.1", "26.1.2", "26.2", "26.3"}) {
            Manifest.PackEntry mapped = manifest.findPack(J20Core.versionGroup(v), "neoforge");
            check("映射键可命中清单: " + v, mapped != null, String.valueOf(mapped));
        }

        // ---- 3. 资源包下载 + MD5 校验 ----
        PackDownloader.Downloaded dl = PackDownloader.ensureResourcePack(cacheDir, pack, manifest.latest.version, cnFirst);
        Path packZip = dl.file();
        String md5 = MD5Util.fileMd5Hex(packZip);
        check("资源包下载并 MD5 校验通过", MD5Util.matches(pack.md5, md5), "实际 md5=" + md5 + " 大小=" + Files.size(packZip));
        check("缓存文件名 = asset_name", packZip.getFileName().toString().equals(pack.assetName), packZip.toString());

        // ---- 4. 二次调用命中缓存（不再下载） ----
        long t0 = System.currentTimeMillis();
        PackDownloader.Downloaded dl2 = PackDownloader.ensureResourcePack(cacheDir, pack, manifest.latest.version, cnFirst);
        long elapsed = System.currentTimeMillis() - t0;
        check("二次调用直接命中缓存", dl2.file().equals(packZip) && MD5Util.matches(pack.md5, MD5Util.fileMd5Hex(dl2.file())),
                "耗时 " + elapsed + "ms（无下载则应远小于下载耗时）");

        // ---- 5. 缓存损坏 → 检测不匹配 → 自动重新下载 ----
        Files.writeString(packZip, "corrupted-garbage", StandardCharsets.UTF_8);
        PackDownloader.Downloaded dl3 = PackDownloader.ensureResourcePack(cacheDir, pack, manifest.latest.version, cnFirst);
        String md5After = MD5Util.fileMd5Hex(dl3.file());
        check("损坏缓存被检测并重新下载", MD5Util.matches(pack.md5, md5After), "修复后 md5=" + md5After);
        check("无 .part 残留", !Files.exists(cacheDir.resolve(pack.assetName + ".part")), "");

        // ---- 5a. 断点续传：.part 残留前缀 → 跨请求续传完成（慢链路大包关键路径）----
        byte[] full = Files.readAllBytes(packZip);
        Files.delete(packZip);
        Path partFile = cacheDir.resolve(pack.assetName + ".part");
        Files.write(partFile, java.util.Arrays.copyOf(full, Math.min(full.length, 32_768)));
        PackDownloader.Downloaded dlR = PackDownloader.ensureResourcePack(cacheDir, pack, manifest.latest.version, cnFirst);
        check(".part 断点续传完成且 MD5 通过", MD5Util.matches(pack.md5, MD5Util.fileMd5Hex(dlR.file())),
                "续传后大小=" + Files.size(dlR.file()));
        check("续传完成后 .part 已清", !Files.exists(partFile), "");

        // ---- 5b. 清单版本防护：缓存新于在线来源 → 用缓存（防 jsDelivr 等 CDN 旧清单顶掉新缓存）----
        Path mf = cacheDir.resolve("manifest.json");
        String originalMf = Files.readString(mf, StandardCharsets.UTF_8);
        String bumped = originalMf
                .replaceFirst("\"version\"\\s*:\\s*\"[^\"]+\"", "\"version\": \"2099.01.01-001\"");
        Files.writeString(mf, bumped, StandardCharsets.UTF_8);
        Manifest newerCache = ManifestFetcher.fetch(cacheDir, cnFirst, "1.21", "neoforge");
        check("缓存版本新于来源 → 用缓存（防旧 CDN 清单）", "2099.01.01-001".equals(newerCache.latest.version),
                newerCache.latest.version);
        Files.writeString(mf, originalMf, StandardCharsets.UTF_8);

        // ---- 5c. 发布替换：旧包被 zipfs 占用（游戏加载中）也要能替换（回归：ATOMIC_MOVE 被拒后未降级）----
        Path rpDir = gameDir.resolve("resourcepacks");
        Files.createDirectories(rpDir);
        Path held = rpDir.resolve("j20-lang-26.2-neoforge.zip");
        try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(held))) {
            zo.putNextEntry(new ZipEntry("a.txt"));
            zo.write("old-content".getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        Path newPack = cacheDir.resolve("pack-locktest.zip");
        try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(newPack))) {
            zo.putNextEntry(new ZipEntry("a.txt"));
            zo.write("new-content-not-same-size!!".getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        java.nio.file.FileSystem heldFs = java.nio.file.FileSystems.newFileSystem(held, java.util.Collections.emptyMap());
        try {
            Class<?> core = Class.forName("com.xiaotang.j20updatemod.J20Core");
            java.lang.reflect.Field loaderField = core.getDeclaredField("LOADER");
            loaderField.setAccessible(true);
            loaderField.set(null, "neoforge");
            java.lang.reflect.Method pub = core.getDeclaredMethod("publishToResourcepacks", Path.class, Path.class, String.class);
            pub.setAccessible(true);
            Object result = pub.invoke(null, newPack, gameDir, "26.2");
            check("占用中旧包仍被替换（降级普通替换）", Files.size(held) > 0 && !result.toString().contains("changed=false"),
                    result.toString() + " size=" + Files.size(held));
            check("无 .j20tmp 残留", !Files.exists(rpDir.resolve("j20-lang-26.2-neoforge.zip.j20tmp")), "");
        } finally {
            heldFs.close();
            Files.deleteIfExists(held);
            Files.deleteIfExists(newPack);
        }

        // ---- 6c. ModIdScanner（mods/ 元数据交集；VP 检测已随 VP 退役移除）----
        Path modsDir = gameDir.resolve("mods");
        Files.createDirectories(modsDir);
        check("mods 为空 → 无 modid", com.xiaotang.j20updatemod.asm.ModIdScanner.scan(gameDir).isEmpty(), "");
        Path fakeMod = modsDir.resolve("eternal_cultivation-1.0.jar");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(fakeMod))) {
            zos.putNextEntry(new ZipEntry("fabric.mod.json"));
            zos.write("{\"id\":\"eternal_cultivation\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        check("fabric.mod.json 的 id 被收录", com.xiaotang.j20updatemod.asm.ModIdScanner.scan(gameDir)
                .contains("eternal_cultivation"), "");
        check("mods.toml 的 modId 被收录（归一键等价）", com.xiaotang.j20updatemod.asm.ModIdScanner
                .normalize("Eternal-Cultivation").equals("eternal_cultivation"), "");
        Files.delete(fakeMod);

        // ---- 6d. 进服聊天提醒：无 MC 环境下静默降级（不抛错、立即完成）----
        com.xiaotang.j20updatemod.util.ChatNotifier.notifyInGameAsync("测试提醒");
        java.lang.reflect.Method trySend = com.xiaotang.j20updatemod.util.ChatNotifier.class
                .getDeclaredMethod("trySend", String.class);
        trySend.setAccessible(true);
        check("聊天提醒无 MC 环境进入重试等待（不提前放弃）", Boolean.FALSE.equals(trySend.invoke(null, "t")), "");

        // ---- 6e. notice.txt 累计写（回归：重启提示曾覆盖 VP 提示）----
        java.lang.reflect.Method writeNotice = com.xiaotang.j20updatemod.J20Core.class
                .getDeclaredMethod("writeNotice", Path.class, String.class);
        writeNotice.setAccessible(true);
        writeNotice.invoke(null, gameDir, "提示甲");
        writeNotice.invoke(null, gameDir, "提示乙");
        String noticeBody = Files.readString(gameDir.resolve("j20update-cache").resolve("notice.txt"), StandardCharsets.UTF_8);
        check("两个提示共存不互相覆盖", noticeBody.contains("提示甲") && noticeBody.contains("提示乙"), noticeBody);

        // ---- 9. asm 替换数据：清单识别 + 解压 j20/ + 路径穿越拦截 + 陈旧清理 ----
        Path asmZip = cacheDir.resolve("asm-data-1.21.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(asmZip))) {
            zos.putNextEntry(new ZipEntry("eternal_cultivation/1.21/_meta.json"));
            zos.write("{\"name\":\"t\",\"mod_version\":\"1.0\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("eternal_cultivation/1.21/com/foo/Bar.json"));
            zos.write("{\"pairs\":[{\"key\":\"\u539f\u6587ABC\",\"value\":\"\u8bd1\u6587XYZ\"}]}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("eternal_cultivation/1.21/files/config/demo.txt"));
            zos.write("hello".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Manifest asmManifest = new Manifest();
        asmManifest.schemaVersion = 1;
        asmManifest.latest = new Manifest.Latest();
        asmManifest.latest.version = manifest.latest.version;
        asmManifest.latest.packages = manifest.latest.packages;
        Manifest.AssetEntry asmEntry = new Manifest.AssetEntry();
        asmEntry.mcVersion = "1.21";
        asmEntry.assetName = "asm-data-1.21.zip";
        asmEntry.releaseUrl = "https://example.invalid/asm-data-1.21.zip";
        asmEntry.md5 = MD5Util.fileMd5Hex(asmZip);
        asmManifest.latest.asmPackages = List.of(asmEntry);
        check("manifest 识别 asm_packages 条目", asmManifest.findAsmPack("1.21") != null, "");
        Manifest.AssetEntry liveAsm = manifest.findAsmPack("1.21");
        check("asm 条目按需可缺省（有则识别、无则空）", liveAsm == null || liveAsm.assetName.equals("asm-data-1.21.zip"),
                liveAsm == null ? "null" : liveAsm.assetName);

        com.xiaotang.j20updatemod.asm.AsmDeployer.Result asmRes = com.xiaotang.j20updatemod.asm.AsmDeployer.deploy(
                gameDir, cacheDir, asmManifest, "1.21", asmManifest.latest.version, cnFirst);
        Path j20Root = gameDir.resolve("j20");
        check("asm 数据解压到 j20/<modid>/<组>/", asmRes.changed()
                && Files.exists(j20Root.resolve("eternal_cultivation/1.21/com/foo/Bar.json")), asmRes.toString());

        Path evilZip = cacheDir.resolve("asm-evil-test.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(evilZip))) {
            zos.putNextEntry(new ZipEntry("../escape.txt"));
            zos.write("bad".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        java.lang.reflect.Method extract = com.xiaotang.j20updatemod.asm.AsmDeployer.class
                .getDeclaredMethod("extract", Path.class, Path.class);
        extract.setAccessible(true);
        boolean rejected = false;
        try {
            extract.invoke(null, evilZip, j20Root);
        } catch (java.lang.reflect.InvocationTargetException e) {
            rejected = e.getCause() instanceof IOException;
        }
        check("asm 包路径穿越条目被拒收", rejected && !Files.exists(gameDir.resolve("escape.txt")) && !Files.exists(base.resolve("escape.txt")), "");

        Path stale = j20Root.resolve("eternal_cultivation/1.21/old/Stale.json");
        Files.createDirectories(stale.getParent());
        Files.writeString(stale, "{}", StandardCharsets.UTF_8);
        com.xiaotang.j20updatemod.asm.AsmDeployer.deploy(gameDir, cacheDir, asmManifest, "1.21",
                asmManifest.latest.version, cnFirst);
        check("zip 未携带的旧数据被清理（防陈旧替换表）", !Files.exists(stale), "");

        // ---- 10. PatchCore：真类字面量替换（LDC + 拼接模板 indy）----
        Path fxDir = base.resolve("fixture-src");
        Files.createDirectories(fxDir);
        Path fxSrc = fxDir.resolve("Fixture.java");
        Files.writeString(fxSrc,
                "public class Fixture {\n"
                        + "  public static String hello() { return \"\u539f\u6587ABC\"; }\n"
                        + "  public static String tpl(String a) { return \"\u524D\" + a + \"\u540E\"; }\n"
                        + "}\n", StandardCharsets.UTF_8);
        javax.tools.JavaCompiler jc = javax.tools.ToolProvider.getSystemJavaCompiler();
        check("测试环境有 JDK 编译器", jc != null, "");
        jc.run(null, null, null, "-d", fxDir.toString(), fxSrc.toString());
        byte[] clsBytes = Files.readAllBytes(fxDir.resolve("Fixture.class"));
        org.objectweb.asm.tree.ClassNode node = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(clsBytes).accept(node, 0);
        java.util.Map<String, String> pairs = new java.util.HashMap<>();
        pairs.put("\u539f\u6587ABC", "\u8bd1\u6587XYZ");
        pairs.put("\u524D\u0001\u540E", "\u3010\u0001\u3011");
        com.xiaotang.j20updatemod.asm.PatchCore.patchNode(node, pairs);
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        node.accept(cw);
        byte[] patched = cw.toByteArray();
        ClassLoader cl = new ClassLoader(ChainTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if ("Fixture".equals(name)) {
                    return defineClass(name, patched, 0, patched.length);
                }
                return super.findClass(name);
            }
        };
        Class<?> fxCls = cl.loadClass("Fixture");
        Object hello = fxCls.getMethod("hello").invoke(null);
        check("LDC 字面量替换生效", "\u8bd1\u6587XYZ".equals(hello), String.valueOf(hello));
        Object tpl = fxCls.getMethod("tpl", String.class).invoke(null, "X");
        check("拼接模板（indy）替换生效", "\u3010X\u3011".equals(tpl), String.valueOf(tpl));

        // ---- 11. FilesWriter：files/ 写入 + 版本戳防覆盖用户手改 ----
        Path storeMod = modsDir.resolve("eternal_cultivation-1.0.jar");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(storeMod))) {
            zos.putNextEntry(new ZipEntry("fabric.mod.json"));
            zos.write("{\"id\":\"eternal_cultivation\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        com.xiaotang.j20updatemod.asm.AsmDataStore store = com.xiaotang.j20updatemod.asm.AsmDataStore.load(
                gameDir, "1.21", com.xiaotang.j20updatemod.asm.ModIdScanner.scan(gameDir));
        check("mods ∩ j20 交集判定（未安装 mod 不消费）", store.classCount() == 1, String.valueOf(store.classCount()));
        check("类键为标准形态 com/foo/Bar（回归：曾带 1.21/ 前缀致零命中）",
                store.classTargets().contains("com/foo/Bar"), String.join(",", store.classTargets()));
        check("带版本组前缀的键不存在", store.classTargets().stream().noneMatch(k -> k.startsWith("1.21/")), "");
        check("pairsFor 按真实类名可查", !store.pairsFor("com/foo/Bar").isEmpty(), "");
        int written = com.xiaotang.j20updatemod.asm.FilesWriter.apply(gameDir, store);
        check("files/ 树写入游戏根镜像路径", written == 1
                && "hello".equals(Files.readString(gameDir.resolve("config/demo.txt"), StandardCharsets.UTF_8)),
                "written=" + written);
        Files.writeString(gameDir.resolve("config/demo.txt"), "user-edit", StandardCharsets.UTF_8);
        com.xiaotang.j20updatemod.asm.AsmDataStore store2 = com.xiaotang.j20updatemod.asm.AsmDataStore.load(
                gameDir, "1.21", com.xiaotang.j20updatemod.asm.ModIdScanner.scan(gameDir));
        int written2 = com.xiaotang.j20updatemod.asm.FilesWriter.apply(gameDir, store2);
        check("用户改过的文件不被覆盖（版本戳防覆盖）", written2 == 0
                && "user-edit".equals(Files.readString(gameDir.resolve("config/demo.txt"), StandardCharsets.UTF_8)),
                "written=" + written2);
        Files.delete(storeMod);

        // ---- 12. VP 残留清理（五.4：旧格式直接删除，等库新格式接管）----
        Path vpMods = gameDir.resolve("vaultpatcher/modules");
        Files.createDirectories(vpMods);
        Files.writeString(vpMods.resolve("old.json"), "[]", StandardCharsets.UTF_8);
        boolean cleaned = com.xiaotang.j20updatemod.asm.AsmDeployer.cleanupLegacyVp(gameDir);
        check("vaultpatcher/modules 残留被清理", cleaned && !Files.exists(vpMods), "");

        // ---- 8. 清单回退：全部源不可用时用缓存 ----
        Sources.Source bogus = new Sources.Source();
        bogus.id = "bogus";
        bogus.name = "bogus";
        bogus.region = "cn";
        bogus.priority = 1;
        bogus.manifestUrl = "https://127.0.0.1:1/manifest.json";
        bogus.assetUrlTemplate = "https://127.0.0.1:1/{asset_name}";
        Manifest fallback = ManifestFetcher.fetch(cacheDir, List.of(bogus), "1.21", "neoforge");
        check("全源失败时回退缓存清单", fallback != null && fallback.latest.version.equals(manifest.latest.version),
                "回退版本 " + (fallback == null ? "null" : fallback.latest.version));

        System.out.println();
        System.out.println("==== 结果: " + passed + " 通过, " + failed + " 失败 ====");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
