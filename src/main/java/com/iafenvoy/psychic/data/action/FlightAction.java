package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.TaskPolicy;

import java.util.Set;

interface FlightAction extends CarriedAction {
    @Override
    default Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
    }
}
