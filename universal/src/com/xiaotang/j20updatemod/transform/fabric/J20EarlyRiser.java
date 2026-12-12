package com.xiaotang.j20updatemod.transform.fabric;

import com.chocohead.mm.api.ClassTinkerers;
import com.xiaotang.j20updatemod.asm.RuntimeBootstrap;

/**
 * Fabric 早鸟入口（mm:early_risers，由 Fabric-ASM 提供）：在类加载前注册字面量替换。
 * 任一环节失败静默（提醒保底走日志 + notice.txt，替换等下次启动）。
 */
public class J20EarlyRiser implements Runnable {

    @Override
    public void run() {
        try {
            for (String name : RuntimeBootstrap.store().classTargets()) {
                ClassTinkerers.addTransformation(name, node -> RuntimeBootstrap.patchNode(node.name, node));
                // 同时登记斜杠形式，兼容不同查找键形态（多余登记无害）
                String slashed = name.replace('.', '/');
                if (!slashed.equals(name)) {
                    ClassTinkerers.addTransformation(slashed, node -> RuntimeBootstrap.patchNode(node.name, node));
                }
            }
        } catch (Throwable ignored) {
            // 软失败：注册失败则本启动不做替换（日志由调用方框架记录）
        }
    }
}
