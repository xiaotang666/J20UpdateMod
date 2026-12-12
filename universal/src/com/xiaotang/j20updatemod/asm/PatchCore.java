package com.xiaotang.j20updatemod.asm;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 轻量字面量替换（汉化库 docs/ASM-DATA.md 处理规则的实现）。
 *
 * <p>命中面：普通 LDC 字符串 + invokedynamic 拼接模板 / BootstrapMethods 静态参数
 * （含 makeConcatWithConstants 配方、LambdaMetafactory 静态实参——VP 够不到的部分）。
 * 按 key 与常量字面量<b>逐字节一致</b>匹配（含空格、格式码、\u0001）；未命中的 key 软失败跳过，绝不抛出。</p>
 */
public final class PatchCore {

    private static final AtomicLong CLASS_HITS = new AtomicLong();
    private static final AtomicLong KEY_HITS = new AtomicLong();
    private static final AtomicLong KEY_MISSES = new AtomicLong();

    private PatchCore() {
    }

    /** 命中统计（供启动/诊断日志对账）：类命中 / 键命中 / 键未命中。 */
    public static String stats() {
        return "类命中 " + CLASS_HITS.get() + " / 键命中 " + KEY_HITS.get() + " / 键未命中 " + KEY_MISSES.get();
    }

    public static long classHits() {
        return CLASS_HITS.get();
    }

    /** 对类节点各方法执行字面量替换（软失败：单条失败跳过，不影响其余）。 */
    public static void patchNode(ClassNode node, Map<String, String> pairs) {
        if (node == null || pairs == null || pairs.isEmpty() || node.methods == null) {
            return;
        }
        Set<String> matched = new HashSet<>();
        for (MethodNode method : node.methods) {
            if (method.instructions == null) {
                continue;
            }
            patchInstructions(method, pairs, matched);
        }
        if (!matched.isEmpty()) {
            CLASS_HITS.incrementAndGet();
        }
        KEY_MISSES.addAndGet(pairs.size() - matched.size());
    }

    private static void patchInstructions(MethodNode method, Map<String, String> pairs, Set<String> matched) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            try {
                if (insn instanceof LdcInsnNode ldc) {
                    if (ldc.cst instanceof String s) {
                        String v = pairs.get(s);
                        if (v != null) {
                            ldc.cst = v;
                            matched.add(s);
                            KEY_HITS.incrementAndGet();
                        }
                    }
                } else if (insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                    Object[] args = indy.bsmArgs;
                    for (int i = 0; i < args.length; i++) {
                        if (args[i] instanceof String s) {
                            String v = pairs.get(s);
                            if (v != null) {
                                args[i] = v;
                                matched.add(s);
                                KEY_HITS.incrementAndGet();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
                // 软失败：单条字面量替换异常不影响类其余部分
            }
        }
    }
}
