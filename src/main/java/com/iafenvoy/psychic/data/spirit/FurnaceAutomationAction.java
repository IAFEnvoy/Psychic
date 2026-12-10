package com.iafenvoy.psychic.data.spirit;

import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.runtime.FurnaceAutomation;
import com.iafenvoy.psychic.runtime.MaterialWords;

import java.util.Optional;
import java.util.Set;

public interface FurnaceAutomationAction extends FurnaceAction {
    @Override
    default Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.INSTANT);
    }

    @Override
    default boolean parsesArguments(String arguments) {
        return FurnaceAutomation.parsesArguments(arguments);
    }

    @Override
    default Optional<String> resolveArguments(MaterialWords words, String arguments) {
        return FurnaceAutomation.resolveArguments(words, arguments);
    }

    @Override
    default boolean compactCommand() {
        return false;
    }
}
