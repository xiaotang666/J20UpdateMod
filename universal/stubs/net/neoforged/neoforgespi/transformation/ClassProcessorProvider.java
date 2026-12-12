package net.neoforged.neoforgespi.transformation;

public interface ClassProcessorProvider {
    void createProcessors(ClassProcessorProvider.Context context, ClassProcessorProvider.Collector collector);

    interface Context {
    }

    interface Collector {
        void add(ClassProcessor processor);
    }
}
