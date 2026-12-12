package com.xiaotang.j20updatemod.transform.neoforge;

import com.xiaotang.j20updatemod.asm.AsmDataStore;
import com.xiaotang.j20updatemod.asm.RuntimeBootstrap;

import net.neoforged.neoforgespi.transformation.ClassProcessorProvider;

/**
 * NeoForge 新平台（neoforgespi）类处理器提供者：注册字面量替换处理器。
 * 通过 META-INF/services 注册；旧平台不会加载本类。
 */
public class J20ClassProcessorProvider implements ClassProcessorProvider {

    @Override
    public void createProcessors(Context context, Collector collector) {
        RuntimeBootstrap.startUpdater("neoforge");
        AsmDataStore store = RuntimeBootstrap.store();
        if (!store.isEmpty()) {
            collector.add(new J20ClassProcessor());
        }
    }
}
