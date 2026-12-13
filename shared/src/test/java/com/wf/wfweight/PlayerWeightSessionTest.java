package com.wf.wfweight;

import com.wf.wfweight.api.WeightItemView;
import com.wf.wfweight.api.WeightPlayerView;
import com.wf.wfweight.api.WeightStackView;
import com.wf.wfweight.config.EquipmentBonusRules;
import com.wf.wfweight.config.IConfigLoader;
import com.wf.wfweight.config.InventoryGroupRules;
import com.wf.wfweight.config.WeightConfig;
import com.wf.wfweight.config.WeightResolverRules;
import com.wf.wfweight.core.PlayerWeightSession;
import com.wf.wfweight.core.StaminaState;
import com.wf.wfweight.core.WeightPlayerPort;
import com.wf.wfweight.core.WeightSessions;
import com.wf.wfweight.core.WeightSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerWeightSessionTest {
    private static final double DELTA = 1.0e-9D;

    @AfterEach
    void reset() {
        UltimateWeightCommon.resetForTests();
    }

    @Test
    void gainingImmunityClearsSpeedModifierWithoutAWeightChange() {
        install(config(new WeightConfig.Stamina(false, 100.0D, 0.1D, 2.0D, 0.08D, 1.0D, 0.3D, true, true, null), disabledOverweight()));
        FakePort port = new FakePort(90.0D);
        WeightSessions sessions = new WeightSessions();
        PlayerWeightSession session = sessions.session("p");
        session.join(port);
        assertEquals(0.78D, port.speed, DELTA);

        port.immune = true;
        sessions.tickStart();
        session.tick(port);
        assertEquals(1.0D, port.speed, DELTA);
        assertFalse(port.lastWeight.hardLocked());
    }

    @Test
    void jumpDrainsOncePerTickAndBlocksAtZero() {
        install(config(new WeightConfig.Stamina(true, 4.0D, 0.1D, 2.0D, 0.0D, 0.0D, 0.3D, false, true, null), disabledOverweight()));
        FakePort port = new FakePort(10.0D);
        WeightSessions sessions = new WeightSessions();
        PlayerWeightSession session = sessions.session("p");
        session.join(port);

        assertEquals(1.0D, session.jump(port), DELTA);
        assertEquals(1.0D, session.jump(port), DELTA);
        assertEquals(2.0D, port.lastStamina.currentStamina(), DELTA);

        sessions.tickStart();
        session.jump(port);
        assertEquals(0.0D, port.lastStamina.currentStamina(), DELTA);
        assertTrue(session.sprintBlocked());
        assertEquals(0.0D, session.jump(port), DELTA);
    }

    @Test
    void overweightDamageWaitsAFullIntervalAfterEachCrossing() {
        install(config(
            new WeightConfig.Stamina(false, 100.0D, 0.1D, 2.0D, 0.08D, 1.0D, 0.3D, true, true, null),
            new WeightConfig.OverweightDamage(true, 1.2D, 1.0D, 0.0D, 0.0D, 6.0D, 3L, 0.0D)
        ));
        FakePort port = new FakePort(130.0D);
        WeightSessions sessions = new WeightSessions();
        PlayerWeightSession session = sessions.session("p");
        session.join(port);

        for (int tick = 0; tick < 3; tick++) {
            sessions.tickStart();
            session.tick(port);
        }
        assertEquals(Arrays.asList(1.0D), port.damage);

        port.setWeight(10.0D);
        sessions.tickStart();
        session.tick(port);
        port.setWeight(130.0D);
        for (int tick = 0; tick < 2; tick++) {
            sessions.tickStart();
            session.tick(port);
        }
        assertEquals(1, port.damage.size(), "re-crossing restarts the grace interval");
        sessions.tickStart();
        session.tick(port);
        assertEquals(2, port.damage.size());
    }

    @Test
    void hardLockIsOnePredicate() {
        install(config(new WeightConfig.Stamina(false, 100.0D, 0.1D, 2.0D, 0.08D, 1.0D, 0.3D, true, true, null), disabledOverweight()));
        FakePort port = new FakePort(149.0D);
        PlayerWeightSession session = new WeightSessions().session("p");
        session.join(port);

        assertTrue(session.canAccept(port, 0.5D));
        assertFalse(session.canAccept(port, 1.0D));
        assertTrue(session.canAccept(port, 0.0D));

        port.setWeight(150.0D);
        assertTrue(session.sync(port, false).hardLocked());
    }

    @Test
    void fallMultiplierUsesTheSnapshotLoad() {
        install(config(new WeightConfig.Stamina(false, 100.0D, 0.1D, 2.0D, 0.08D, 1.0D, 0.3D, true, true, null), disabledOverweight()));
        FakePort port = new FakePort(100.0D);
        PlayerWeightSession session = new WeightSessions().session("p");
        session.join(port);
        assertEquals(1.18F, session.fallDamageMultiplier(port, 1.0F), 1.0e-6F);
    }

    private static WeightConfig.OverweightDamage disabledOverweight() {
        return WeightConfig.OverweightDamage.defaults();
    }

    private static WeightConfig config(WeightConfig.Stamina stamina, WeightConfig.OverweightDamage overweight) {
        WeightConfig defaults = WeightConfig.defaults();
        return new WeightConfig(
            defaults.precision(), false, 600L, 100.0D, 150.0D,
            new WeightResolverRules.Builder().putExact("test:rock", 0, 1.0D).build(),
            InventoryGroupRules.empty(), EquipmentBonusRules.empty(), defaults.thresholds(),
            WeightConfig.FallDamage.defaults(), overweight, stamina
        );
    }

    private static void install(final WeightConfig config) {
        UltimateWeightCommon.resetForTests();
        UltimateWeightCommon.installConfigLoader(new IConfigLoader() {
            @Override
            public String bundledResource() {
                return "none";
            }

            @Override
            public WeightConfig load(String text) {
                return config;
            }

            @Override
            public String write(WeightConfig ignored) {
                return "";
            }

            @Override
            public WeightConfig loadBundled() {
                return config;
            }
        });
        UltimateWeightCommon.resetToBundledConfig();
    }

    private static final class FakePort implements WeightPlayerPort {
        private int rocks;
        private long stamp;
        private boolean immune;
        private double speed = 1.0D;
        private WeightSnapshot lastWeight;
        private StaminaState lastStamina;
        private final List<Double> damage = new ArrayList<Double>();

        private FakePort(double weightKg) {
            setWeight(weightKg);
        }

        private void setWeight(double weightKg) {
            rocks = (int) weightKg;
            stamp++;
        }

        @Override
        public WeightPlayerView view() {
            final WeightStackView rock = new WeightStackView() {
                @Override
                public WeightItemView item() {
                    return () -> "test:rock";
                }

                @Override
                public int count() {
                    return rocks;
                }
            };
            return new WeightPlayerView() {
                @Override
                public String playerId() {
                    return "p";
                }

                @Override
                public Iterable<? extends WeightStackView> inventory() {
                    return Arrays.asList(rock);
                }

                @Override
                public double carryCapacityKg() {
                    return 0.0D;
                }
            };
        }

        @Override
        public boolean effectImmune() {
            return immune;
        }

        @Override
        public long inventoryStamp() {
            return stamp;
        }

        @Override
        public boolean sprinting() {
            return false;
        }

        @Override
        public void stopSprinting() {
        }

        @Override
        public void stopHorizontalMotion() {
        }

        @Override
        public void applySpeedMultiplier(double multiplier) {
            speed = multiplier;
        }

        @Override
        public boolean alive() {
            return true;
        }

        @Override
        public double health() {
            return 20.0D;
        }

        @Override
        public void hurtOverweight(double amount) {
            damage.add(Double.valueOf(amount));
        }

        @Override
        public double staminaRecoveryPerTick() {
            return 0.0D;
        }

        @Override
        public StaminaState loadStamina() {
            return null;
        }

        @Override
        public void onSnapshot(WeightSnapshot snapshot, boolean effectImmune) {
        }

        @Override
        public void onStamina(StaminaState stamina) {
        }

        @Override
        public void sendWeight(WeightSnapshot snapshot) {
            lastWeight = snapshot;
        }

        @Override
        public void sendStamina(StaminaState stamina) {
            lastStamina = stamina;
        }
    }
}
