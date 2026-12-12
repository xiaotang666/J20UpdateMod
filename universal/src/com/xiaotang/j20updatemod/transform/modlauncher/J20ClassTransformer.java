package com.xiaotang.j20updatemod.transform.modlauncher;

import com.xiaotang.j20updatemod.asm.RuntimeBootstrap;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;

import org.objectweb.asm.tree.ClassNode;

import java.util.HashSet;
import java.util.Set;

/**
 * 类节点字面量替换转换器（ModLauncher 管线）：目标类 = j20/ 数据索引的类清单。
 */
public class J20ClassTransformer implements ITransformer<ClassNode> {

    @Override
    public ClassNode transform(ClassNode input, ITransformerVotingContext context) {
        RuntimeBootstrap.patchNode(input.name, input);
        return input;
    }

    @Override
    public TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public Set<ITransformer.Target<ClassNode>> targets() {
        Set<ITransformer.Target<ClassNode>> targets = new HashSet<>();
        for (String name : RuntimeBootstrap.store().classTargets()) {
            targets.add(ITransformer.Target.targetClass(name));
            String dotted = name.replace('/', '.');
            if (!dotted.equals(name)) {
                targets.add(ITransformer.Target.targetClass(dotted));
            }
        }
        return targets;
    }

    /**
     * ModLauncher 11+ 抽象方法（10.x 无此接口方法、惰性解析不受影响，与 VP 同款跨版本形态）。
     * 目标类型 = 类节点。
     */
    @Override
    public TargetType<ClassNode> getTargetType() {
        return TargetType.CLASS;
    }
}
