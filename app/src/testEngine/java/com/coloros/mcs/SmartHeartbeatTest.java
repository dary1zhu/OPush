package com.coloros.mcs;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class SmartHeartbeatTest {
    @Test public void warmsUpThenProbesByScreenState() {
        var policy = new SmartHeartbeat();
        for (int i = 0; i < 7; i++) policy.success(SmartHeartbeat.MIN, false, 100);
        assertEquals(SmartHeartbeat.MIN, policy.interval);
        policy.success(SmartHeartbeat.MIN, false, 100);
        assertEquals(265_000, policy.interval(false, 100));
        for (int i = 0; i < 5; i++) policy.success(265_000, true, 100);
        assertEquals(295_000, policy.interval);
        assertEquals(265_000, policy.interval(true, 100));
        assertEquals(295_000, policy.interval(false, 100));
    }

    @Test public void cappedBrightScreenSuccessDoesNotTrainUntestedLongInterval() {
        var policy = new SmartHeartbeat();
        policy.warmup = 3;
        policy.interval = 400_000;
        for (int i = 0; i < 20; i++) policy.success(265_000, true, 100);
        assertEquals(400_000, policy.interval);
        assertEquals(0, policy.successes);
    }

    @Test public void twoFailedProbesBackOffWithSafetyMarginAndStableFailureRestarts() {
        var policy = new SmartHeartbeat();
        policy.interval = 355_000;
        policy.timeout(355_000, 100);
        assertEquals(355_000, policy.interval);
        policy.timeout(355_000, 100);
        assertEquals(290_000, policy.interval);
        assertTrue(policy.stable);
        policy.timeout(290_000, 200);
        policy.timeout(290_000, 200);
        assertEquals(SmartHeartbeat.MIN, policy.interval);
        assertFalse(policy.stable);
    }

    @Test public void cappedIntervalFailureAlsoResetsLearnedLongInterval() {
        var policy = new SmartHeartbeat();
        policy.interval = 400_000;
        policy.timeout(265_000, 100);
        policy.timeout(265_000, 100);
        assertEquals(SmartHeartbeat.MIN, policy.interval);
    }

    @Test public void successfulStableProbeClearsTransientFailure() {
        var policy = new SmartHeartbeat();
        policy.warmup = 3;
        policy.interval = 400_000;
        policy.stable = true;
        policy.timeout(400_000, 100);
        policy.success(400_000, false, 200);
        policy.timeout(400_000, 300);
        assertEquals(400_000, policy.interval);
        assertTrue(policy.stable);
    }

    @Test public void sleepProbesStopAtMaximumAndExpireOnlyWhileScreenOff() {
        var policy = new SmartHeartbeat();
        policy.warmup = 3;
        for (int i = 0; i < 60; i++) policy.success(policy.interval, false, 100);
        assertEquals(SmartHeartbeat.MAX, policy.interval);
        assertTrue(policy.stable);
        policy.interval = 400_000;
        assertEquals(265_000, policy.interval(true, SmartHeartbeat.EXPIRES + 101));
        assertTrue(policy.stable);
        assertEquals(445_000, policy.interval(false, SmartHeartbeat.EXPIRES + 101));
        assertFalse(policy.stable);
    }

    @Test public void historySurvivesReconnectButDoesNotMixNetworksOrBoots() {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        context.getSharedPreferences(SmartHeartbeat.STATE, 0).edit().clear().commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(), "boot_count", 1);
        var network = org.robolectric.shadows.ShadowNetwork.newInstance(42);
        var history = new SmartHeartbeat.History(context, network);
        history.policy.interval = 400_000;
        history.policy.stable = true;
        history.policy.failures = 1;
        history.policy.successes = 4;
        history.save(100);
        var restored = new SmartHeartbeat.History(context, network).policy;
        assertEquals(400_000, restored.interval);
        assertTrue(restored.stable);
        assertEquals(1, restored.failures);
        assertEquals(4, restored.successes);
        assertEquals(SmartHeartbeat.MIN, restored.interval(false, 100));
        assertEquals(SmartHeartbeat.MIN, new SmartHeartbeat.History(context, org.robolectric.shadows.ShadowNetwork.newInstance(43)).policy.interval);
        android.provider.Settings.Global.putInt(context.getContentResolver(), "boot_count", 2);
        assertEquals(SmartHeartbeat.MIN, new SmartHeartbeat.History(context, network).policy.interval);
    }

    @Test public void historyIsBoundedAndCorruptRecordsDoNotBlockConnection() {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        var preferences = context.getSharedPreferences(SmartHeartbeat.STATE, 0);
        preferences.edit().clear().commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(), "boot_count", 1);
        for (int i = 0; i < 25; i++) new SmartHeartbeat.History(context, org.robolectric.shadows.ShadowNetwork.newInstance(i + 1)).save(i);
        assertEquals(20, preferences.getAll().size());
        var network = org.robolectric.shadows.ShadowNetwork.newInstance(99);
        preferences.edit().putString("1:" + network.getNetworkHandle(), "invalid").commit();
        assertEquals(SmartHeartbeat.MIN, new SmartHeartbeat.History(context, network).policy.interval);
    }

    @Test public void hourlyReconnectDoesNotPreventProbingLongerIntervals() {
        var context = org.robolectric.RuntimeEnvironment.getApplication();
        context.getSharedPreferences(SmartHeartbeat.STATE, 0).edit().clear().commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(), "boot_count", 1);
        var network = org.robolectric.shadows.ShadowNetwork.newInstance(42);
        var history = new SmartHeartbeat.History(context, network);
        history.policy.interval = 535_000;
        history.policy.warmup = 3;
        for (int i = 0; i < 4; i++) history.policy.success(535_000, false, 100);
        history.save(100);
        var restored = new SmartHeartbeat.History(context, network).policy;
        for (int i = 0; i < 3; i++) restored.success(SmartHeartbeat.MIN, false, 200);
        assertEquals(535_000, restored.interval(false, 200));
        restored.success(535_000, false, 300);
        assertEquals(SmartHeartbeat.MAX, restored.interval(false, 300));
    }
}
