package com.iafenvoy.psychic.data.spirit;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.TaskPolicy;

import java.util.Set;

public interface CarriedAction extends SpiritAction {
    @Override
    default Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.CARRIED);
    }
}
