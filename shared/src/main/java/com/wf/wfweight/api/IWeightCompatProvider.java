package com.wf.wfweight.api;

import java.util.OptionalDouble;

public interface IWeightCompatProvider {
    OptionalDouble getUnitWeight(Object stack);

    int getPriority();
}
