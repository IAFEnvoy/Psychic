package com.iafenvoy.psychic.runtime.task;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.api.TaskExecution.End;
import com.iafenvoy.psychic.api.TaskPolicy.Kind;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Arbitrates jobs by priority within each control channel.
 */
public final class TaskScheduler {
    private final List<Job> jobs = new ArrayList<>();
    private final Object2LongOpenHashMap<Identifier> cooldowns = new Object2LongOpenHashMap<>();

    public boolean submit(SpiritContext.Task task, TaskExecution execution, long now) {
        if (task.kind() == Kind.INSTANT || task.kind() == Kind.PASSIVE || this.contains(task.id())
                || this.cooldowns.getOrDefault(task.id(), now) > now) return false;
        if (task.kind() == Kind.ACTIVE && this.jobs.stream().anyMatch(job -> job.task.kind() == Kind.ACTIVE
                && job.execution.channel().equals(execution.channel()))) return false;
        this.jobs.add(new Job(task, execution, now));
        if (task.policy().cooldownTicks() > 0) this.cooldowns.put(task.id(), now + task.policy().cooldownTicks());
        return true;
    }

    public long cooldownEnd(Identifier id, long now) {
        long deadline = this.cooldowns.getOrDefault(id, 0L);
        return deadline > now ? deadline : 0;
    }

    public boolean contains(Identifier id) {
        return this.jobs.stream().anyMatch(job -> job.task.id().equals(id));
    }

    public boolean hasWork() {
        return !this.jobs.isEmpty();
    }

    public Optional<Snapshot> foreground() {
        return this.jobs.stream().filter(job -> job.state == State.RUNNING).findFirst().or(() -> this.jobs.stream().findFirst())
                .map(job -> new Snapshot(job.task.id(), job.state, job.execution.progress()));
    }

    public void expire(long now) {
        this.cooldowns.values().removeIf((long deadline) -> deadline <= now);
        for (Job job : List.copyOf(this.jobs)) {
            try {
                if (!job.execution.valid()) this.finish(job, End.INVALID);
                else if (job.state == State.WAITING_FOR_MANA)
                    job.manaReady = job.execution.manaForTick(true, false);
                else if (job.task.policy().timeoutTicks() > 0
                        && now - job.timeoutStart >= job.task.policy().timeoutTicks())
                    this.finish(job, End.TIMED_OUT);
            } catch (RuntimeException exception) {
                this.fail(job, exception);
            }
        }
    }

    public int priority(Identifier channel) {
        Job next = this.choose(channel);
        return next == null ? Integer.MAX_VALUE : next.task.policy().priority();
    }

    public boolean hasWork(Identifier channel) {
        return this.choose(channel) != null;
    }

    public Optional<TaskExecution> running(Identifier channel) {
        return this.jobs.stream().filter(job -> job.state == State.RUNNING && job.execution.channel().equals(channel))
                .findFirst().map(job -> job.execution);
    }

    public Optional<TaskExecution> nextExecution(Identifier channel) {
        return Optional.ofNullable(this.choose(channel)).map(job -> job.execution);
    }

    public boolean interruptible(Identifier channel) {
        return this.jobs.stream().filter(job -> job.state == State.RUNNING && job.execution.channel().equals(channel))
                .allMatch(job -> job.task.policy().interruptible() && job.execution.interruptible());
    }

    public void pause(Identifier channel) {
        this.jobs.stream().filter(job -> job.state == State.RUNNING && job.execution.channel().equals(channel))
                .findFirst().ifPresent(this::pause);
    }

    public void tick(long now) {
        for (Identifier channel : this.jobs.stream().map(job -> job.execution.channel()).distinct().toList())
            this.tick(channel, now);
    }

    public void tick(Identifier channel, long now) {
        Job next = this.choose(channel);
        if (next == null) return;
        try {
            boolean starting = next.state != State.RUNNING;
            if (starting) {
                if (!next.execution.valid()) {
                    this.finish(next, End.INVALID);
                    return;
                }
            }
            if (!this.jobs.contains(next)) return;
            boolean ready = next.execution.manaForTick(starting, false);
            if (!this.jobs.contains(next)) return;
            if (!ready) {
                this.waitForMana(next, now);
                return;
            }
            if (!next.execution.prepareTick(starting)) {
                this.finish(next, End.FAILED);
                return;
            }
            if (!this.jobs.contains(next)) return;
            this.jobs.stream().filter(job -> job != next && job.state == State.RUNNING && job.execution.channel().equals(channel))
                    .findFirst().ifPresent(this::pause);
            if (!this.jobs.contains(next)) return;
            boolean paid = next.execution.manaForTick(starting, true);
            if (!this.jobs.contains(next)) return;
            if (!paid) {
                this.waitForMana(next, now);
                return;
            }
            if (starting) {
                if (next.state == State.WAITING_FOR_MANA) next.timeoutStart += now - next.manaPausedAt;
                next.state = State.RUNNING;
                boolean resuming = next.started;
                next.started = true;
                next.execution.started(resuming);
            }
            if (this.jobs.contains(next) && next.execution.tick()) this.finish(next, End.COMPLETE);
        } catch (RuntimeException exception) {
            this.fail(next, exception);
        }
    }

    public boolean readyToRun(Identifier channel, Identifier id) {
        Job job = this.choose(channel);
        return job != null && job.task.id().equals(id);
    }

    private @Nullable Job choose(Identifier channel) {
        Job best = null;
        Job running = null;
        for (Job job : this.jobs) {
            if (!job.execution.channel().equals(channel)) continue;
            if (job.state == State.WAITING_FOR_MANA && !job.manaReady) continue;
            if (job.state == State.RUNNING) running = job;
            if (best == null || job.task.policy().priority() < best.task.policy().priority()) best = job;
        }
        if (running != null && (running.task.policy().priority() <= best.task.policy().priority() || !running.task.policy().interruptible() || !running.execution.interruptible()))
            return running;
        return best;
    }

    private void waitForMana(Job job, long now) {
        job.manaReady = false;
        if (job.state == State.WAITING_FOR_MANA) return;
        boolean running = job.state == State.RUNNING;
        job.state = State.WAITING_FOR_MANA;
        job.manaPausedAt = now;
        if (running) job.execution.paused();
        if (this.jobs.contains(job)) job.execution.waitingForMana();
    }

    private void pause(Job job) {
        if (!job.task.policy().resume()) {
            this.finish(job, End.INTERRUPTED);
            return;
        }
        job.state = State.PAUSED;
        try {
            job.execution.paused();
        } catch (RuntimeException exception) {
            this.fail(job, exception);
        }
    }

    public void cancel(Identifier id) {
        this.stop(id, End.CANCELLED);
    }

    public boolean cancelChannel(Identifier channel) {
        List<Job> matching = this.jobs.stream().filter(job -> job.execution.channel().equals(channel)).toList();
        matching.forEach(job -> this.finish(job, End.CANCELLED));
        return !matching.isEmpty();
    }

    public boolean stop(Identifier id, End reason) {
        Job job = this.jobs.stream().filter(candidate -> candidate.task.id().equals(id)).findFirst().orElse(null);
        if (job == null) return false;
        this.finish(job, reason);
        return true;
    }

    public void cancelAll() {
        for (Job job : List.copyOf(this.jobs)) this.finish(job, End.CANCELLED);
    }

    private void fail(Job job, RuntimeException exception) {
        Psychic.LOGGER.warn("Spirit task {} failed", job.task.id(), exception);
        this.finish(job, End.FAILED);
    }

    private void finish(Job job, End outcome) {
        if (this.jobs.remove(job)) {
            try {
                job.execution.stopped(outcome);
            } catch (RuntimeException exception) {
                Psychic.LOGGER.warn("Failed to finish spirit task {}", job.task.id(), exception);
            }
        }
    }

    public enum State {READY, RUNNING, PAUSED, WAITING_FOR_MANA}

    public record Snapshot(Identifier id, State state, Optional<Component> progress) {
    }

    private static final class Job {
        private final SpiritContext.Task task;
        private final TaskExecution execution;
        private long timeoutStart;
        private long manaPausedAt;
        private boolean manaReady;
        private boolean started;
        private State state = State.READY;

        private Job(SpiritContext.Task task, TaskExecution execution, long submitted) {
            this.task = task;
            this.execution = execution;
            this.timeoutStart = submitted;
        }
    }
}
