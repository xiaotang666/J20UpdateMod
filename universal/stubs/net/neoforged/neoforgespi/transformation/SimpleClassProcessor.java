package net.neoforged.neoforgespi.transformation;

import org.objectweb.asm.tree.ClassNode;

import java.util.Set;

public abstract class SimpleClassProcessor implements ClassProcessor {
    public SimpleClassProcessor() {
    }

    public abstract ProcessorName name();

    public abstract void transform(ClassNode node, SimpleTransformationContext context);

    public abstract Set<Target> targets();

    public static class Target {
        public Target(String className) {
        }
    }
}
