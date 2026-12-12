package com.xiaotang.j20updatemod.transform.modlauncher;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;

import java.util.List;
import java.util.Set;

/**
 * ModLauncher 转换服务（Forge 1.20.1+ / 旧平台 NeoForge）：注册字面量替换转换器。
 * 通过 META-INF/services 注册；其他平台不会加载本类（类引用隔离在本包）。
 */
public class J20TransformationService implements ITransformationService {

    @Override
    public String name() {
        return "j20updatemod";
    }

    @Override
    public void initialize(IEnvironment environment) {
    }

    @Override
    public void onLoad(IEnvironment environment, Set<String> otherServices) {
        com.xiaotang.j20updatemod.asm.RuntimeBootstrap.startUpdater(detectLoader());
    }

    @Override
    public List<? extends ITransformer<?>> transformers() {
        com.xiaotang.j20updatemod.asm.RuntimeBootstrap.startUpdater(detectLoader());
        return List.of(new J20ClassTransformer());
    }

    /** ModLauncher 平台同时服务 Forge 与旧平台 NeoForge：按加载器类存在性判定。 */
    private static String detectLoader() {
        try {
            Class.forName("net.neoforged.fml.loading.FMLLoader", false, J20TransformationService.class.getClassLoader());
            return "neoforge";
        } catch (Throwable ignored) {
        }
        return "forge";
    }
}
