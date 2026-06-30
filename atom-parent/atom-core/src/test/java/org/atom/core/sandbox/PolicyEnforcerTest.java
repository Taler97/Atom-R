package org.atom.core.sandbox;

import java.util.Set;

import org.atom.api.exception.PolicyViolationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PolicyEnforcerTest {

    // ——— 黑名单 ———

    @Test
    void shouldDenyFileInBlacklist() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of("/etc", "/proc"));

        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("/etc/passwd", "read", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_READ");
    }

    @Test
    void shouldAllowFileNotInBlacklist() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of("/etc", "/proc"));

        PolicyEnforcer.checkFileAccess("/home/user/data.txt", "read", policy);
        // Must not throw
    }

    @Test
    void shouldDenyWriteToBlacklistedPath() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of("/etc"));

        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("/etc/hosts", "write", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_WRITE");
    }

    @Test
    void shouldDenyDeleteFromBlacklistedPath() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of("/etc"));

        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("/etc/config.yml", "delete", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_DELETE");
    }

    // ——— 白名单 ———

    @Test
    void shouldAllowFileInWhitelist() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of("/data", "/tmp"), Set.of());

        PolicyEnforcer.checkFileAccess("/data/app/config.json", "read", policy);
        // Must not throw
    }

    @Test
    void shouldDenyFileOutsideWhitelist() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of("/data", "/tmp"), Set.of());

        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("/home/user/file.txt", "read", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_READ");
    }

    // ——— 黑名单优先 ———

    @Test
    void blacklistShouldTakePriorityOverWhitelist() {
        // File is both in whitelist AND blacklist — blacklist wins
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of("/data"), Set.of("/data/secret"));

        // /data/public.txt should be allowed (in whitelist, not in blacklist)
        PolicyEnforcer.checkFileAccess("/data/public.txt", "read", policy);

        // /data/secret.key should be blocked (in blacklist)
        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("/data/secret.key", "read", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_READ");
    }

    // ——— 边界 ———

    @Test
    void shouldHandleNullPathSilently() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of("/data"), Set.of("/etc"));

        PolicyEnforcer.checkFileAccess(null, "read", policy);
        // Must not throw
    }

    @Test
    void shouldHandleEmptyPolicy() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of());

        PolicyEnforcer.checkFileAccess("/any/path", "read", policy);
        // Must not throw
    }

    @Test
    void shouldNormalizeBackslashes() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of(), Set.of("C:\\Windows"));

        // Both path and denied entry are normalized to forward slashes before comparison
        assertThatThrownBy(() -> PolicyEnforcer.checkFileAccess("C:\\Windows\\system32\\config", "read", policy))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("FILE_READ");
    }
}
