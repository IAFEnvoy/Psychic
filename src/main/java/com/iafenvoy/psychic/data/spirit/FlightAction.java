package com.iafenvoy.psychic.data.spirit;

import com.iafenvoy.psychic.api.TaskPolicy;

import java.util.Set;

public interface FlightAction extends CarriedAction {
    @Override
    default Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
    }
}
