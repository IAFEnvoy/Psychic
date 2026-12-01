package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.TaskPolicy;

import java.util.Set;

interface CarriedAction extends SpiritAction {
    @Override
    default Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.CARRIED);
    }
}
