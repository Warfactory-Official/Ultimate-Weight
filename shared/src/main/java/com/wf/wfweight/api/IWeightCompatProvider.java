package com.wf.wfweight.api;

import java.util.OptionalDouble;

public interface IWeightCompatProvider {
    OptionalDouble getUnitWeight(Object stack);

    int getPriority();

    /**
     * False: weight depends on state outside the stack's own data (world save, server registry); neither this stack
     * nor a container around it is cached.
     */
    default boolean cacheable(Object stack) {
        return true;
    }
}
