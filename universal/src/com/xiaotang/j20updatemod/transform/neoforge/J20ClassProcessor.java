package com.xiaotang.j20updatemod.transform.neoforge;

import com.xiaotang.j20updatemod.asm.RuntimeBootstrap;

import net.neoforged.neoforgespi.transformation.ProcessorName;
import net.neoforged.neoforgespi.transformation.SimpleClassProcessor;
import net.neoforged.neoforgespi.transformation.SimpleTransformationContext;

import org.objectweb.asm.tree.ClassNode;

import java.util.HashSet;
import java.util.Set;

/**
 * 类节点字面量替换处理器（neoforgespi 管线）：目标类 = j20/ 数据索引的类清单。
 */
public class J20ClassProcessor extends SimpleClassProcessor {

    @Override
    public ProcessorName name() {
        return new ProcessorName("j20updatemod", "asm-replacer");
    }

    @Override
    public void transform(ClassNode node, SimpleTransformationContext context) {
        RuntimeBootstrap.patchNode(node.name, node);
    }

    @Override
    public Set<Target> targets() {
        Set<Target> targets = new HashSet<>();
        for (String name : RuntimeBootstrap.store().classTargets()) {
            targets.add(new Target(name));
            String dotted = name.replace('/', '.');
            if (!dotted.equals(name)) {
                targets.add(new Target(dotted));
            }
        }
        return targets;
    }
}
