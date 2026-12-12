# 更新日志

本项目遵循语义化迭代版本号。

## 1.1.0 — 2026-12-12

### 破坏性接口变更（对齐汉化库 asm 替换数据接入）

- **asm 替换数据接入**：识别 manifest 可选 `asm_packages[]` 条目（`asm-data-{组}.zip`），整体解压到 `.minecraft/j20/`（zip 根即 modid，路径穿越拒收，以 zip 为权威清理陈旧数据）
- **内置 asm 替换器（壳）**：类加载期字面量替换——普通 LDC 字符串 + 拼接模板 / BootstrapMethods 静态参数，按 `j20/<modid>/<mc版本组>/<类全路径>.json` 的 `pairs` 逐字节匹配；未命中软失败。三平台挂钩：ModLauncher ITransformationService（Forge/旧 Neo）+ neoforgespi ClassProcessorProvider（26.x Neo）+ Fabric-ASM mm:early_risers（Fabric）
- **按需拉取**：启动时扫描 `mods/`（fabric.mod.json/mods.toml 元数据）与 `j20/` 求交集，仅消费已安装 mod 的数据
- **files/ 写入器**：`j20/<modid>/<组>/files/` 树启动早期镜像写入游戏根，版本戳防覆盖用户手改（用户改过的文件跳过）
- **VP 方案退役**：移除 VP 检测 / "请安装 Vault Patcher" 提示 / VP 配置注册 / VP 缓存清理；运行时发现 `vaultpatcher/modules`、`vaultpatcher/cache` 残留直接删除并提示（库内已全为新格式，无旧格式转换代码）
- **旧 `vp-modules-*` 不做兼容，直接废弃**（旧产物没有保留价值，读者只认 `asm_packages`）
- 修复 asm 类键带版本组前缀致零命中（`findGroupDir` 多退一层）：类键恢复 `com/foo/Bar` 标准形态，两条消费路径（转换服务/ClassProcessor）同时生效；+命中统计日志（类命中/键命中/键未命中）+ 键形状加载自检
- **MC 26.4 适配**：版本矩阵补 26.4 组
- UI 文案统一改称"asm 替换数据"

### 不变

- `pack-*.zip` 全流程、manifest 冻结字段、版本检测、下载校验/重试/离线回退保持现状

## 1.0.4 — 2026-11-13

### 新增

- **恢复进服聊天提醒**：VP 未安装 / 需重启生效等提示现在会直接显示在游戏内聊天栏（等玩家进服后发一次）。纯反射按**形状**探测（静态无参自工厂 / (String) 静态工厂 / (Component, boolean) 实例方法），不依赖方法名，天然绕开 Forge SRG 与 Fabric intermediary 混淆；任何环境不支持时静默降级为日志 + notice.txt；全部形状经真实产物 javap 实证（1.20.1 SRG 运行时 + 1.21.1 official）
- 修复 notice.txt 被后写提示覆盖：改为累计写，多个提示（如 VP 缺失 + 需重启）共存


## 1.0.3 — 2026-11-09

### 修复

- **修复"未检测到 Vault Patcher"误报（VP 已生效仍提示）**：检测逻辑曾因 ModList 早期返回 false 提前短路（不走后续信号），且 `Class.forName` 默认执行静态初始化——加载早于 VP 就绪时 `<clinit>` 抛错被吞成"未安装"；现改为零时机依赖三信号（mods 文件名扫描 + 加载器 API 仅真短路 + 类存在性不初始化）+ 提示前 3 秒复检

## 1.0.2 — 2026-11-09

### 修复

- **修复已有旧资源包时新版替换不进去**：游戏加载旧包（zipfs 打开）时 `ATOMIC_MOVE` 被系统拒绝（AccessDenied），而代码只兜 `AtomicMoveNotSupportedException` → 更新流程被带崩、旧包残留、新包滞留缓存；现降级条件放宽（实测普通替换无需独占即可成功）+ 5 次重试 + 失败不再阻断 VP/提示流程 + 自动清理其他命名时代旧 j20-lang-* 残留

## 1.0.1 — 2026-11-09

### 修复

- **修复 1.20.1/1.21.x/26.1 全系拉不到汉化包**：版本组映射误用旧构建目标名（1.21.4→"1.21.1"），而 manifest 的组键是 1.20/1.21/26.1/26.2/26.3 → 清单校验"没有对应资源包"静默失败；26.2/26.3 因组键恰好同名未受影响。补 11 条映射回归断言

## 1.0.0 — 2026-11-05

### 重大变更（架构）

- **15 个 jar 收敛为 1 个通用 jar**（`j20UpdateMod-1.0.0.jar`，47.8KB）：通吃 Minecraft 1.20.1–26.3+ × Forge / NeoForge / Fabric，运行时自动识别游戏版本与加载器
- **采用 i18n 式单套类架构**：全 mod 零 MC 编译期绑定（字节码级验证），MC/加载器差异全走反射候选链（ModList 新老 API 分叉、FMLLoader 兜底），未来版本接口形状不变即免适配；纯 Java 核心（下载/清单/VP/发布）本就跨版本
- 三加载器元数据同 jar 共存（`mods.toml` / `neoforge.mods.toml` / `fabric.mod.json`），各自加载器各读各的（Neo 新老均只解析 `neoforge.mods.toml`，经反汇编实证）
- **进服聊天提醒降级**：改为日志 + 游戏目录 `j20update-cache/notice.txt`（单套类无法挂各版本事件系统）；重启/VP 安装提示内容不变
- Fabric 构建**不再需要 fabric-api**（进服事件移除）

## 0.2.5 — 2026-11-04

### 修复

- **修复大资源包下载中断（neo 全系拉不动的根因）**：汉化库换 i18n 全量基底后 forge/neoforge 共用包达 2MB 级，慢链路在 30 秒超时内传不完（实测只传 4% 留下 `.part`）；现单请求超时 30 秒→300 秒、每源重试 3→5 次，并修复全失败时误删 `.part`（保留供跨启动断点续传）
- **新增 `ghfast.top` 国内镜像源（cn 第一优先）**：实测 856KB/s（现有 gh-proxy.com 的 8 倍，1.96MB 包 2 秒下完），MD5 一致、支持断点续传

## 0.2.4 — 2026-11-03

### 修复

- **适配汉化库 v0.4.0 的 fo 共用资产命名**（forge/neoforge 共用同一资源包资产）：修复全源失败时的回退缓存查找（原按 `pack-{组}-{loader}.zip` 硬编码，neoforge 环境下会落空；现改为扫描本组 `pack-*.zip`）

## 0.2.3 — 2026-10-28

### 修复

- **修复拉取到旧资产**：jsDelivr 等 CDN 的清单会滞后（实测滞后 2 个发布），网络受限时模组会照旧清单下载旧资产；现清单获取加新旧版本防护（来源返回旧版本即跳过、本地缓存更新则采用缓存），并为 `gh-proxy.com` 源补充清单地址（清单直取最新，不再依赖滞后的 CDN）

## 0.2.2 — 2026-10-27

### 优化

- **下载源加固**：新增 `gh-proxy.com` 作为第二国内资产加速源（此前 ghproxy 超时即全源失败）；国内源顺序 ghproxy → gh-proxy.com，GitHub 回退不变

## 0.2.1 — 2026-10-27

### 修复

- **模块更新后自动清空 `vaultpatcher/cache/`**：VP 类转换缓存会存旧翻译的转换产物，导致汉化库更新模块后旧文本仍生效；现部署模块时按内容（md5 级）变化触发清空，下次启动按新模块重新转换（内容未变不动缓存）
- 修正日志中 VP 的错误 ID 引用（`vaultpatcher_asm` 是 Java 包名而非 mod ID）
- 修正模组内版本常量（此前误显示 0.1.0）

## 0.2.0 — 2026-10-27

### 新增

- **启动早期限时同步下载（A）**：启动早期（Fabric `preLaunch` / 模组构造期）检查本地状态，首次安装（缓存空）时同步等待汉化下载部署完成（预算 30 秒，日志有进度提示），等待期间当次启动即生效，无需重启
- **明确的重启提示（B）**：同步等待超时转后台继续；部署完成后若检测到本次启动不会完全生效（资源包晚于扫描落盘，或 VP 本次启动已初始化而补丁刚部署），进服时明确提示"重启一次游戏生效"

## 0.1.0 — 2026-10-27

### 新增

- **资源包落盘到 `resourcepacks/` 文件夹**（对齐 i18n 行为）：更新流程把汉化资源包以实体文件 `j20-lang-{版本组}-{加载器}.zip` 发布到游戏的 `resourcepacks/` 文件夹（同名原子覆盖），资源管理器/资源包界面可见
- **新安装时自动勾选一次**：把汉化包追加到 `options.txt` 已选列表**末尾**（不抢覆盖优先级）；你之后的取消/挪动由游戏正常记住，模组不再干预

### 变更

- **移除运行时注入与强制置顶**：汉化包现在就是普通资源包，资源包界面只有一条 `file/j20-lang-*.zip`，启用/顺序完全由你控制

## 0.0.4 — 2026-10-26

### 修复

- **修复 Vault Patcher 安装检测失效**：检测用的 `vaultpatcher_asm` 实为 VP 的 Java 包名而非 mod ID，导致已安装 VP 仍被提示未安装且模块注册被跳过；检测改用真实 mod ID `vaultpatcher`

## 0.0.3 — 2026-10-26

### 修复

- **修复 Fabric（26.1.2 / 26.2 / 26.3）启动崩溃**：Mixin 包内混放普通类导致 `IllegalClassLoadError`（PackInjector 无法加载，游戏初始化阶段崩溃），mixin 类已移入独立包

### 变更

- jar 文件名后缀加 mod 版本号（如 `j20UpdateMod-26.2-fabric-0.0.3.jar`），方便区分版本

## 0.0.2 — 2026-10-25

### 变更

- **硬编码补丁默认开启**（`enableHardcodedPatch` 默认值 `false` → `true`）：大量模组一半文本走语言文件、一半为硬编码，混合形态下需同时部署 Vault Patcher 补丁才能完整汉化；不需要可在配置中关闭
- 协议声明更新为 **AGPL-3.0**，对应源码随仓库与 `j20UpdateMod-vX.Y.Z-source.zip` 资产提供

## 0.0.1 — 2026-10-05

首个版本（Minecraft 1.21.1 / NeoForge）。

### 新增

- 启动时自动获取汉化库 `manifest.json` 版本清单（简体中文环境国内镜像优先，失败回退 GitHub，全源失败回退本地缓存）
- 自动下载对应版本组/加载器的汉化资源包，MD5 校验 + 失败重试（每源 3 次）+ 断点续传
- 汉化资源包注入资源包列表最顶部（强制启用、位置固定）
- 缓存机制：`.minecraft/j20update-cache/`，命中缓存免下载
- 配置文件 `.minecraft/config/j20update.json`（`enableHardcodedPatch` / `showVPInstallReminder`）
- Vault Patcher 硬编码补丁模块部署（下载 `vp-modules-{版本组}.zip` 解压到 `.minecraft/vaultpatcher/modules/`，空包容错，路径穿越防护；配置按实证定稿 schema 写入 `modules` 数组，新建配置含完整默认结构）
- 镜像源内置清单与汉化库 `sources.example.json` 权威清单同步（ghproxy / GitHub / jsDelivr 仅镜像 manifest）
- VP 未安装时游戏内提示安装（可配置关闭）
- 语言检测：游戏 API → options.txt → 系统区域，三级回退
