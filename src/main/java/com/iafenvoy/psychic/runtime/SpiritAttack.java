package com.iafenvoy.psychic.runtime;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.data.ability.StrikeAbility;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightLeg;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightProgress;
import com.iafenvoy.psychic.entity.SpiritEntity.FlightRoute;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

final class SpiritAttack implements TaskExecution {
    private static final double ORBIT_RADIUS = 1.15;
    private static final double STRIKE_DISTANCE = 1.5;
    private static final int APPROACH_TIMEOUT = 60;

    private final SpiritContext context;
    private final LivingEntity owner;
    private final SpiritEntity entity;
    private final LivingEntity target;
    private final StrikeAbility strike;
    private final EntityCondition condition;
    private final FlightRoute route;
    private @Nullable FlightLeg returning;
    private long nextAttack;
    private int ticksOutOfReach;
    private Vec3 poseDirection = Vec3.ZERO;

    SpiritAttack(SpiritContext context, SpiritEntity entity, LivingEntity target, StrikeAbility strike, EntityCondition condition) {
        this.context = context;
        this.owner = context.actor();
        this.entity = entity;
        this.target = target;
        this.strike = strike;
        this.condition = condition;
        this.route = entity.flightRoute();
        this.nextAttack = this.owner.level().getGameTime() + 12;
    }

    FormulaContext formula() {
        return FormulaContext.of(this.owner).withCaster(this.entity).withTarget(this.target);
    }

    boolean allowsStrike(FormulaContext formula) {
        return this.condition.test(this.entity, formula) && this.strike.targetCondition().test(this.entity, this.target, formula);
    }

    @Override
    public boolean valid() {
        if (this.returning != null)
            return this.owner.isAlive() && !this.owner.isRemoved() && !this.owner.isSpectator()
                    && this.owner.level() == this.entity.level();
        SpiritTarget.Carried spirit = new SpiritTarget.Carried(this.entity.stack());
        return SpiritService.canContinueAssist(this.owner, this.target, this.strike.pursuitRange())
                && spirit.identity().isPresent() && spirit.state().autoAssist();
    }

    @Override
    public boolean tick() {
        if (this.returning != null) {
            FlightProgress progress = this.returning.tick();
            if (progress == FlightProgress.ARRIVED) SpiritStorage.deliver(this.owner, this.entity.stack());
            return progress != FlightProgress.MOVING;
        }

        Vec3 targetCenter = this.target.getBoundingBox().getCenter();
        Vec3 center = new Vec3(targetCenter.x, Math.max(this.target.getY(), targetCenter.y - this.entity.getBbHeight() / 2), targetCenter.z);
        Vec3 offset = this.entity.position().subtract(center);
        Vec3 radial = new Vec3(offset.x, 0, offset.z);
        double radius = radial.length();
        Vec3 outward = radius < 0.001 ? new Vec3(1, 0, 0) : radial.scale(1 / radius);
        Vec3 tangent = new Vec3(-outward.z, 0, outward.x);
        double radialSpeed = Mth.clamp((ORBIT_RADIUS - radius) * 0.45, -0.55, 0.35);
        double tangentSpeed = 0.32 * Mth.clamp(1 - Math.abs(radius - ORBIT_RADIUS) / 2, 0.15, 1);
        Vec3 step = outward.scale(radialSpeed).add(tangent.scale(tangentSpeed))
                .add(0, Mth.clamp(-offset.y * 0.35, -0.25, 0.25), 0);
        Vec3 movement;
        if (!this.entity.hasLineOfSight(this.target) || !this.entity.canFlyStep(step)) {
            movement = this.route.moveToward(center, 0.55);
        } else {
            movement = this.entity.flyStep(step);
        }
        if (movement.lengthSqr() > 1.0E-6) this.poseDirection = movement.normalize();

        if (this.entity.position().distanceToSqr(center) > STRIKE_DISTANCE * STRIKE_DISTANCE || !this.entity.hasLineOfSight(this.target))
            return ++this.ticksOutOfReach >= APPROACH_TIMEOUT;
        this.ticksOutOfReach = 0;
        long now = this.owner.level().getGameTime();
        if (now < this.nextAttack) return false;
        if (!this.valid()) return true;
        FormulaContext formula = this.formula();
        if (!this.allowsStrike(formula)) return true;
        double damage = this.strike.damage().evaluate(formula);
        this.nextAttack = now + this.strike.intervalTicks();
        if (this.strike.damage().assertFinite(damage) && damage > 0
                && SpiritService.strike(this.owner, this.entity, this.target, (float) Math.min(damage, 20), this.strike.onHit(), formula)) {
            SpiritAchievements.result(this.context, SpiritService.HIT, 1);
            SpiritProgression.award(this.context, 1);
        }
        if (this.target.isAlive()) return false;
        if (!SpiritStorage.hasItems(this.entity.stack())) return true;
        this.poseDirection = Vec3.ZERO;
        this.returning = this.entity.returnToOwner(this.strike.pursuitRange() + 2.0);
        return false;
    }

    @Override
    public Vec3 poseDirection() {
        return this.poseDirection.lengthSqr() > 0 ? this.poseDirection : this.departurePoseDirection();
    }

    @Override
    public void stopped(End reason) {
        SpiritService.finishAttack(this.owner, this.target, this);
    }

    @Override
    public Vec3 departurePoseDirection() {
        if (this.returning != null) return Vec3.ZERO;
        return this.target.getBoundingBox().getCenter().subtract(this.entity.getBoundingBox().getCenter()).normalize();
    }
}
