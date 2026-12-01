package com.weaver.seconddev.hnweaver.integration.archive.ecode.lock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** <p>验证档案推送按业务键互斥。</p> */
class ArchiveLocalLocksTest {

    @Test
    @DisplayName("同一业务键被占用时立即获取失败")
    void shouldFailWhenKeyHeldByAnotherThread() throws InterruptedException {
        ArchiveLocalLocks locks = new ArchiveLocalLocks();
        Optional<ArchiveLocalLocks.Lease> lease = locks.tryAcquire("archive:push:1001");
        assertTrue(lease.isPresent());

        AtomicBoolean acquiredByOther = new AtomicBoolean(true);
        AtomicReference<Optional<ArchiveLocalLocks.Lease>> otherLease = new AtomicReference<>();
        Thread thread = new Thread(() -> otherLease.set(locks.tryAcquire("archive:push:1001")));
        thread.start();
        thread.join();

        acquiredByOther.set(otherLease.get().isPresent());
        assertFalse(acquiredByOther.get());

        lease.get().close();
        assertTrue(locks.tryAcquire("archive:push:1001").isPresent());
    }

    @Test
    @DisplayName("不同业务键互不阻塞")
    void shouldNotBlockDifferentKeys() {
        ArchiveLocalLocks locks = new ArchiveLocalLocks();
        Optional<ArchiveLocalLocks.Lease> first = locks.tryAcquire("archive:push:1001");
        Optional<ArchiveLocalLocks.Lease> second = locks.tryAcquire("archive:push:1002");
        assertTrue(first.isPresent());
        assertTrue(second.isPresent());
        first.get().close();
        second.get().close();
    }

    @Test
    @DisplayName("锁句柄重复关闭不会多释放锁")
    void shouldIgnoreRepeatedClose() {
        ArchiveLocalLocks locks = new ArchiveLocalLocks();
        ArchiveLocalLocks.Lease lease = locks.tryAcquire("archive:push:2001").orElseThrow(AssertionError::new);
        lease.close();
        lease.close();
        assertTrue(locks.tryAcquire("archive:push:2001").isPresent());
    }
}
