#!/usr/bin/env python3
"""j20UpdateMod 通用 jar 组装器（C 架构 / i18n 式单套类）：
单 jar = 三加载器元数据 + 纯 Java 核心 + 加载器 dispatcher + 三平台 asm 转换适配器。

用法: python assemble_universal.py --version 1.1.0
产物: universal/dist/j20UpdateMod-{version}.jar
"""
import os, shutil, subprocess, sys, zipfile, glob

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UNI = os.path.join(ROOT, 'universal')
DIST = os.path.join(UNI, 'dist')
BUILD = os.path.join(UNI, 'build')
STUBS = os.path.join(UNI, 'stubs')
STUBS_BUILD = os.path.join(UNI, 'stubs-build')
TOOLCHAIN = r'C:/Hermes/toolchain'
LIBS = os.path.join(TOOLCHAIN, 'j20-libs')          # 固定依赖（免受 gradle 缓存清理影响）
GC = r'C:/Users/Administrator/.gradle/caches/modules-2/files-2.1'
MAV = r'C:/Users/Administrator/.gradle/caches/minecraftforge/forgegradle/mavenizer/caches/maven/forge'


def find_jar(pattern):
    for root in (LIBS, MAV, GC):
        hits = [h for h in sorted(glob.glob(f'{root}/**/{pattern}', recursive=True)) if 'sources' not in h]
        if hits:
            return hits[-1]
    raise SystemExit(f'缺依赖 jar: {pattern}')


def compiler_cp():
    return [
        STUBS_BUILD,                                    # neoforgespi + Neo FML 编译 stub（不打包）
        find_jar('javafmllanguage-26.3-*.jar'),          # Forge @Mod 注解
        find_jar('fmlloader-26.3-*.jar'),                # Forge FMLPaths
        find_jar('modlauncher-*.jar'),                   # ITransformationService（Forge/旧 Neo 转换管线）
        find_jar('fabric-loader-0.20.1.jar'),
        find_jar('Fabric-ASM-2.3.jar'),                  # Fabric mm:early_risers 转换管线
        find_jar('asm-9.8.jar'),
        find_jar('asm-tree-9.8.jar'),
        find_jar('log4j-api-*.jar'),
        find_jar('gson-2.10.1.jar'),
    ]


def compile_stubs():
    javac = os.path.join(TOOLCHAIN, 'jdk-25', 'bin', 'javac.exe')
    srcs = sorted(glob.glob(os.path.join(STUBS, '**', '*.java'), recursive=True))
    shutil.rmtree(STUBS_BUILD, ignore_errors=True)
    cp = ';'.join([find_jar('asm-9.8.jar'), find_jar('asm-tree-9.8.jar')])
    r = subprocess.run([javac, '-encoding', 'UTF-8', '-proc:none', '-cp', cp, '-d', STUBS_BUILD] + srcs,
                       capture_output=True)
    if r.returncode != 0:
        print(r.stderr.decode('gbk', errors='replace'))
        raise SystemExit('stub 编译失败')


def meta_forge(v):
    content = open(os.path.join(UNI, 'meta', 'mods.toml'), encoding='utf-8').read()
    return 'META-INF/mods.toml', content.replace('{VERSION}', v)


def meta_neoforge(v):
    content = open(os.path.join(UNI, 'meta', 'neoforge.mods.toml'), encoding='utf-8').read()
    return 'META-INF/neoforge.mods.toml', content.replace('{VERSION}', v)


def meta_fabric(v):
    return 'fabric.mod.json', (
        '{\n'
        '  "schemaVersion": 1,\n'
        '  "id": "j20updatemod",\n'
        '  "version": "%s",\n'
        '  "name": "j20UpdateMod",\n'
        '  "description": "J20模组汉化自动更新（通用构建：1.20.1–26.4+，运行时自动识别游戏版本与加载器）",\n'
        '  "environment": "client",\n'
        '  "entrypoints": {\n'
        '    "preLaunch": ["com.xiaotang.j20updatemod.universal.FabricPreLaunch"],\n'
        '    "client": ["com.xiaotang.j20updatemod.universal.FabricDispatcher"],\n'
        '    "mm:early_risers": ["com.xiaotang.j20updatemod.transform.fabric.J20EarlyRiser"]\n'
        '  },\n'
        '  "jars": [{"file": "META-INF/jars/Fabric-ASM-2.3.jar"}],\n'
        '  "depends": {\n'
        '    "fabricloader": ">=0.15.0",\n'
        '    "minecraft": ">=1.20.1"\n'
        '  },\n'
        '  "license": "AGPL-3.0"\n'
        '}\n' % v)


def meta_pack(v):
    content = open(os.path.join(UNI, 'meta', 'pack.mcmeta'), encoding='utf-8').read()
    return 'pack.mcmeta', content


def services():
    return {
        'META-INF/services/cpw.mods.modlauncher.api.ITransformationService':
            'com.xiaotang.j20updatemod.transform.modlauncher.J20TransformationService\n',
        'META-INF/services/net.neoforged.neoforgespi.transformation.ClassProcessorProvider':
            'com.xiaotang.j20updatemod.transform.neoforge.J20ClassProcessorProvider\n',
    }


def main():
    version = '1.1.0'
    if '--version' in sys.argv:
        version = sys.argv[sys.argv.index('--version') + 1]

    compile_stubs()
    shutil.rmtree(BUILD, ignore_errors=True)
    os.makedirs(BUILD, exist_ok=True)
    os.makedirs(DIST, exist_ok=True)

    javac = os.path.join(TOOLCHAIN, 'jdk-25', 'bin', 'javac.exe')
    srcs = sorted(glob.glob(os.path.join(UNI, 'src', '**', '*.java'), recursive=True))
    srcs += sorted(glob.glob(os.path.join(UNI, 'dispatcher', '**', '*.java'), recursive=True))
    r = subprocess.run([javac, '-encoding', 'UTF-8', '-proc:none', '--release', '17',
                        '-cp', ';'.join(compiler_cp()), '-d', BUILD] + srcs, capture_output=True)
    if r.returncode != 0:
        print(r.stderr.decode('gbk', errors='replace'))
        raise SystemExit('universal 编译失败')

    for res in glob.glob(os.path.join(UNI, 'src', '*.json')):
        shutil.copy(res, BUILD)

    out = os.path.join(DIST, f'j20UpdateMod-{version}.jar')
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as zf:
        for f in glob.glob(os.path.join(BUILD, '**', '*.class'), recursive=True):
            zf.write(f, os.path.relpath(f, BUILD).replace('\\', '/'))
        for res in glob.glob(os.path.join(BUILD, '*.json')):
            zf.write(res, os.path.basename(res))
        for gen in (meta_forge, meta_neoforge, meta_fabric, meta_pack):
            path, content = gen(version)
            zf.writestr(path, content)
        for path, content in services().items():
            zf.writestr(path, content)
        # 标准 MANIFEST.MF（FML 的 getModType/SecureJar 会读取；缺失虽可解析，但补上更符合 jar 规范）
        zf.writestr('META-INF/MANIFEST.MF',
                    'Manifest-Version: 1.0\r\n'
                    'Implementation-Title: j20UpdateMod\r\n'
                    f'Implementation-Version: {version}\r\n'
                    'Created-By: j20UpdateMod assemble_universal.py\r\n\r\n')
        # Fabric-ASM 嵌套 jar（Fabric 转换管线依赖；上游 Fabric-ASM 许可 MIT，见 README 致谢）
        zf.write(find_jar('Fabric-ASM-2.3.jar'), 'META-INF/jars/Fabric-ASM-2.3.jar')
    print(f'OK {os.path.basename(out)}  ({os.path.getsize(out)} B)')


if __name__ == '__main__':
    main()
