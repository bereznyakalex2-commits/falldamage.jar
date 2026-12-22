package fallmarker;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Fall {
    /** Damage in half-hearts predicted for the current fall. */
    public static int damage;
    private static int ticks;

    public static void tick(Minecraft mc, int resistance, boolean roundUp) {
        damage = 0;
        var p = mc.player;
        var level = mc.level;
        if (p == null || level == null || mc.isPaused()) return;
        if (p.getAbilities().flying || p.isSpectator() || p.isFallFlying() || p.isPassenger()
                || p.isInWater() || p.onClimbable()
                || p.hasEffect(MobEffects.SLOW_FALLING) || p.hasEffect(MobEffects.LEVITATION)) return;

        AABB box = p.getBoundingBox();
        Vec3 v = p.getDeltaMovement();
        double fall = p.fallDistance;
        if (p.onGround()) {
            // Standing: show where you land if you step one block forward
            double yaw = Math.toRadians(p.getYRot());
            box = box.move(-Math.sin(yaw), 0, Math.cos(yaw));
            if (!level.noCollision(p, box) || !level.noCollision(p, box.move(0, -1.5, 0))) return;
            v = Vec3.ZERO;
            fall = 0;
        }

        double gravity = p.getAttributeValue(Attributes.GRAVITY);
        double vx = v.x, vy = v.y, vz = v.z;
        double mult = -1; // fall damage multiplier of the landing block, -1 = not landed
        sim:
        for (int t = 0; t < 400; t++) {
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(vy), Math.hypot(vx, vz)) / 0.2));
            for (int s = 0; s < steps; s++) {
                AABB side = box.move(vx / steps, 0, 0);
                if (level.noCollision(p, side)) box = side; else vx = 0;
                side = box.move(0, 0, vz / steps);
                if (level.noCollision(p, side)) box = side; else vz = 0;

                double dy = vy / steps;
                if (!level.noCollision(p, box.move(0, dy, 0))) {
                    if (dy > 0) { vy = 0; break; }
                    double free = 0, hit = -dy;
                    for (int i = 0; i < 12; i++) {
                        double mid = (free + hit) / 2;
                        if (level.noCollision(p, box.move(0, -mid, 0))) free = mid; else hit = mid;
                    }
                    box = box.move(0, -free, 0);
                    fall += free;
                    var c = box.getCenter();
                    BlockState under = level.getBlockState(BlockPos.containing(c.x, box.minY - 0.05, c.z));
                    mult = 1;
                    if (under.is(Blocks.SLIME_BLOCK) && !p.isShiftKeyDown()) mult = 0;
                    else if (under.is(Blocks.HAY_BLOCK) || under.is(Blocks.HONEY_BLOCK)) mult = 0.2;
                    else if (under.is(BlockTags.BEDS)) mult = 0.5;
                    break sim;
                }
                box = box.move(0, dy, 0);
                if (dy < 0) fall -= dy;

                var c = box.getCenter();
                BlockPos pos = BlockPos.containing(c.x, box.minY + 0.1, c.z);
                BlockState in = level.getBlockState(pos);
                if (in.getFluidState().is(FluidTags.WATER) || in.is(Blocks.COBWEB)
                        || in.is(Blocks.POWDER_SNOW) || in.is(BlockTags.CLIMBABLE)) {
                    mult = 0;
                    break sim;
                }
                if (in.getFluidState().is(FluidTags.LAVA)) return;
            }
            vy = (vy - gravity) * 0.98;
            vx *= 0.91;
            vz *= 0.91;
        }
        if (mult < 0 || fall < 1.5) return;

        double raw = (fall - p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE))
                * mult * p.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
        double dmg = Math.max(0, roundUp ? Math.ceil(raw - 1e-6) : Math.floor(raw + 1e-6));

        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            for (var e : p.getItemBySlot(slot).getEnchantments().entrySet()) {
                if (e.getKey().is(Enchantments.FEATHER_FALLING)) epf += 3 * e.getIntValue();
                if (e.getKey().is(Enchantments.PROTECTION)) epf += e.getIntValue();
            }
        }
        dmg *= Math.max(0, 1 - 0.2 * resistance) * (1 - Math.min(20, epf) / 25.0);
        if (p.isCreative()) dmg = 0;
        damage = (int) Math.ceil(dmg - 1e-4);

        int color = dmg <= 0 ? 0x22FF22
                : dmg >= p.getHealth() + p.getAbsorptionAmount() ? 0xFF2222 : 0xFFDD00;
        if (ticks++ % 2 != 0) return;
        var dust = new DustParticleOptions(color, 0.7f);
        var c = box.getCenter();
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            level.addParticle(dust, c.x + Math.cos(a) * 0.6, box.minY + 0.08,
                    c.z + Math.sin(a) * 0.6, 0, 0, 0);
        }
    }

    public interface Painter { void fill(int x1, int y1, int x2, int y2, int color); }

    private static final int[][] ROWS = {
        {1, 4, 5, 8}, {1, 8}, {1, 8}, {2, 7}, {3, 6}, {4, 5}};

    /** Blinks the half-hearts that the fall will remove. */
    public static void hearts(Minecraft mc, int width, int height, Painter g) {
        var p = mc.player;
        if (p == null || damage <= 0 || p.isCreative() || p.isSpectator()) return;
        if (System.currentTimeMillis() / 250 % 2 != 0) return;
        int hp = (int) Math.ceil(p.getHealth());
        int abs = (int) Math.ceil(p.getAbsorptionAmount());
        int maxHearts = (int) Math.ceil(p.getMaxHealth() / 2);
        int rows = (int) Math.ceil((maxHearts + Math.ceil(abs / 2.0)) / 10);
        int rowHeight = Math.max(10 - (rows - 2), 3);
        int fromAbs = Math.min(abs, damage);
        for (int k = 0; k < abs + hp; k++) {
            boolean isAbs = k >= hp;
            int i = isAbs ? k - hp : k;
            boolean lost = isAbs ? i >= abs - fromAbs : i >= hp - (damage - fromAbs);
            if (!lost) continue;
            int heart = i / 2 + (isAbs ? maxHearts : 0);
            int x = width / 2 - 91 + heart % 10 * 8;
            int y = height - 39 - heart / 10 * rowHeight;
            int min = i % 2 == 0 ? 1 : 5, max = i % 2 == 0 ? 5 : 8;
            for (int r = 0; r < ROWS.length; r++)
                for (int s = 0; s < ROWS[r].length; s += 2) {
                    int a = Math.max(min, ROWS[r][s]), b = Math.min(max, ROWS[r][s + 1]);
                    if (a < b) g.fill(x + a, y + 1 + r, x + b, y + 2 + r, 0xE0FFFFFF);
                }
        }
    }
}
