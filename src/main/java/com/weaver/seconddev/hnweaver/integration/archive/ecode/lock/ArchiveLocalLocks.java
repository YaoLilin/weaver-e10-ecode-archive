package com.weaver.seconddev.hnweaver.integration.archive.ecode.lock;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * @author 姚礼林
 * @desc 档案推送的单机互斥锁 <br>
 * 档案推送的临时目录按流程请求id命名，同一条流程被并发推送时两个任务会互相删除对方的目录、
 * 并向上重复推送同一个档案包。此类按业务键（流程请求id）提供单 JVM 内的互斥，
 * 持有者和等待者全部退出后回收锁对象，避免键无限增长。
 * <p>仅约束本进程；多实例部署时需另加分布式锁。</p>
 * @date 2026/11/26
 **/
@Component
public class ArchiveLocalLocks {
    // key 为业务锁键，value 为锁及仍在使用它的线程数量。
    private final Map<String, Entry> entries = new HashMap<>(64);

    /**
     * 立即尝试获取业务锁，不等待
     * @param key 业务锁键，档案推送使用流程请求id
     * @return 获取成功时返回锁句柄，已被其他线程持有时为空
     */
    public Optional<Lease> tryAcquire(String key) {
        Entry entry = retain(key);
        if (entry.lock.tryLock()) {
            return Optional.of(new Lease(key, entry));
        }
        releaseReference(key, entry);
        return Optional.empty();
    }

    private synchronized Entry retain(String key) {
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry());
        entry.references++;
        return entry;
    }

    private synchronized void releaseReference(String key, Entry entry) {
        entry.references--;
        if (entry.references == 0) {
            entries.remove(key, entry);
        }
    }

    /** <p>锁和引用数量，引用数量包含持有者与等待者。</p> */
    private static class Entry {
        private final ReentrantLock lock = new ReentrantLock();
        private int references;
    }

    /** <p>由获取线程释放的业务锁句柄，关闭时回收其引用。</p> */
    public final class Lease implements AutoCloseable {
        private final String key;
        private final Entry entry;
        private boolean closed;

        private Lease(String key, Entry entry) {
            this.key = key;
            this.entry = entry;
        }

        /** <p>释放当前线程持有的锁，重复关闭不产生额外释放。</p> */
        @Override
        public void close() {
            if (!closed) {
                entry.lock.unlock();
                closed = true;
                releaseReference(key, entry);
            }
        }
    }
}
