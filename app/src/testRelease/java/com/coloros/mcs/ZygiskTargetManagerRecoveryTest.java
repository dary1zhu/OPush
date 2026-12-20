package com.coloros.mcs;

import static org.junit.Assert.*;

import android.content.Context;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ZygiskTargetManagerRecoveryTest {
    private Context context;

    @Before public void prepare() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("zygisk_diagnostic", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("zygisk_targets", Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @Test public void missingConfigIsTreatedAsEmptyAndTheNextWriteRepairsIt() throws Exception {
        var root = new FakeRoot();
        var status = ZygiskTargetManager.status("com.example.client", root);
        assertTrue(status.available());
        assertFalse(status.selected());
        assertTrue(status.masterEnabled());

        assertTrue(ZygiskTargetManager.write(context, "com.example.client", root));
        assertTrue(root.config.contains("profile=oplus"));
        assertTrue(root.config.contains("com.example.client"));
        assertEquals("TARGETS_SAVED", ZygiskTargetManager.lastResult(context).code());
    }

    @Test public void moduleMissingIsReportedInsteadOfClaimingSuccess() {
        ZygiskTargetManager.RootRunner root = script -> {
            if (script.contains("cat ")) return "# config\nspoof=on\n";
            throw new ZygiskTargetManager.Failure("MODULE_MISSING",
                    "未安装 OPlus Region Zygisk 模块");
        };

        assertFalse(ZygiskTargetManager.write(context, "com.example.client", root));
        var last = ZygiskTargetManager.lastResult(context);
        assertEquals("MODULE_MISSING", last.code());
        assertTrue(last.detail().contains("未安装"));
    }

    @Test public void rootDenialCarriesTheReasonToTheCaller() {
        ZygiskTargetManager.RootRunner root = script -> {
            throw new ZygiskTargetManager.Failure("ROOT_DENIED", "Root 授权被拒绝");
        };

        try {
            ZygiskTargetManager.status("com.example.client", root);
            fail("expected a root failure");
        } catch (ZygiskTargetManager.Failure failure) {
            assertEquals("ROOT_DENIED", failure.code());
            assertEquals("Root 授权被拒绝", failure.userMessage());
        }
    }

    private static final class FakeRoot implements ZygiskTargetManager.RootRunner {
        String config;

        @Override public String run(String script) throws ZygiskTargetManager.Failure {
            if (script.contains("cat ")) {
                if (config == null)
                    throw new ZygiskTargetManager.Failure("CONFIG_MISSING", "missing");
                return config;
            }
            config = "# OPlus Region Zygisk\nprofile=oplus\nobserve=false\nspoof=on\n"
                    + "com.example.client\n";
            return "";
        }
    }
}
