package com.itheima.service;

import com.itheima.service.MaterialKitBatchStore.BatchTask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 后台任务台账测试：同账套据点互斥、按用户恢复最近任务 */
class MaterialKitBatchStoreTest {

    private static BatchTask task(String id, String userid, String ent, String site, long startMs, long endMs) {
        BatchTask t = new BatchTask();
        t.taskId = id; t.userid = userid; t.ent = ent; t.site = site;
        t.startMs = startMs; t.endMs = endMs;
        return t;
    }

    @Test
    void runningTaskBlocksSameEntSiteButAllowsAnotherSite() {
        MaterialKitBatchStore store = new MaterialKitBatchStore();
        store.put(task("K1", "u1", "60", "NBYL", 100, 0));
        assertTrue(store.hasRunning("60", "NBYL"));
        // 已结束的任务不阻塞
        store.put(task("K0", "u1", "61", "NBYL", 50, 90));
        assertFalse(store.hasRunning("61", "NBYL"));
        assertFalse(store.hasRunning("60", "ZZZZ"));
    }

    @Test
    void latestForUserPrefersUnfinishedTask() {
        MaterialKitBatchStore store = new MaterialKitBatchStore();
        BatchTask done = task("K2", "u1", "60", "NBYL", 200, 300);
        BatchTask running = task("K3", "u1", "60", "NBYL", 100, 0);
        BatchTask other = task("K4", "u2", "60", "NBYL", 400, 0);
        store.put(done);
        store.put(running);
        store.put(other);
        assertSame(running, store.latestForUser("u1"));
        assertSame(other, store.latestForUser("u2"));
        assertEquals("K3", store.latestForUser("u1").taskId);
    }
}
