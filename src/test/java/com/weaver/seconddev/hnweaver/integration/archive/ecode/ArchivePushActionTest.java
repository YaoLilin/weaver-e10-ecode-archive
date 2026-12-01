package com.weaver.seconddev.hnweaver.integration.archive.ecode;

import com.weaver.common.base.entity.result.WeaResult;
import com.weaver.intcenter.ias.core.api.hook.dto.EcodePushRequest;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchiveDataModel;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchivePushResult;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.lock.ArchiveLocalLocks;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchivePushGuard;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchiveRecordService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** <p>验证档案推送入口的并发互斥与重复推送拦截。</p> */
class ArchivePushActionTest {
    private AbstractEcodeArchivePushManage manage;
    private ArchiveRecordService recordService;
    private ArchivePushGuard guard;
    private ArchiveLocalLocks locks;
    private ArchivePushAction action;

    @BeforeEach
    void setUp() {
        manage = mock(AbstractEcodeArchivePushManage.class);
        recordService = mock(ArchiveRecordService.class);
        guard = mock(ArchivePushGuard.class);
        locks = new ArchiveLocalLocks();
        action = new ArchivePushAction(manage, recordService, guard, locks);
    }

    @Test
    @DisplayName("台账判重命中时不执行推送并返回成功")
    void shouldReturnSuccessWhenDedupHit() {
        when(guard.readManualMark("1001")).thenReturn(Optional.empty());
        when(guard.findSkipReason(any())).thenReturn(Optional.of("台账已有归档成功记录"));

        WeaResult<Map<String, Object>> result = action.doPush(request("1001", "2001"));

        assertTrue(result.isStatus());
        assertEquals(Boolean.TRUE, result.getData().get("skipped"));
        verify(manage, never()).doPush(any());
    }

    @Test
    @DisplayName("人工重推时跳过判重直接推送")
    void shouldPushWithoutDedupWhenManual() {
        when(guard.readManualMark("1002")).thenReturn(Optional.of(new ManualRepushMark()));
        when(manage.doPush(any())).thenReturn(new ArchivePushResult(true, "推送成功", "1002"));

        WeaResult<Map<String, Object>> result = action.doPush(request("1002", "2001"));

        assertTrue(result.isStatus());
        verify(guard, never()).findSkipReason(any());
        verify(manage).doPush(any());
    }

    @Test
    @DisplayName("人工重推推送成功后写入重推明细")
    void shouldAppendRepushRecordWhenManualSucceeded() {
        when(guard.readManualMark("1006")).thenReturn(Optional.of(new ManualRepushMark()));
        when(manage.doPush(any())).thenReturn(new ArchivePushResult(true, "推送成功", "1006"));

        action.doPush(request("1006", "2001"));

        verify(recordService).appendRepushRecord(eq("1006"), any(ManualRepushMark.class),
                eq(true), eq("推送成功"));
    }

    @Test
    @DisplayName("自动推送不写重推明细")
    void shouldNotAppendRepushRecordWhenAutoPush() {
        when(guard.readManualMark("1007")).thenReturn(Optional.empty());
        when(guard.findSkipReason(any())).thenReturn(Optional.empty());
        when(manage.doPush(any())).thenReturn(new ArchivePushResult(true, "推送成功", "1007"));

        action.doPush(request("1007", "2001"));

        verify(recordService, never()).appendRepushRecord(anyString(), any(ManualRepushMark.class),
                anyBoolean(), anyString());
    }

    @Test
    @DisplayName("同一条流程推送进行中时本次调用直接跳过")
    void shouldSkipWhenSameRequestRunning() throws InterruptedException {
        // 锁可重入，必须由另一线程持有才能复现并发推送场景
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            ArchiveLocalLocks.Lease lease = locks.tryAcquire("archive:push:1003").orElseThrow(AssertionError::new);
            held.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            lease.close();
        });
        holder.start();
        held.await();
        try {
            WeaResult<Map<String, Object>> result = action.doPush(request("1003", "2001"));

            assertTrue(result.isStatus());
            assertEquals(Boolean.TRUE, result.getData().get("skipped"));
            verify(guard, never()).readManualMark(anyString());
            verify(manage, never()).doPush(any());
        } finally {
            release.countDown();
            holder.join();
        }
    }

    @Test
    @DisplayName("推送失败时返回失败并记录错误台账")
    void shouldRecordErrorWhenPushFailed() {
        when(guard.readManualMark("1004")).thenReturn(Optional.of(new ManualRepushMark()));
        when(manage.doPush(any())).thenReturn(new ArchivePushResult(false, "档案包上传失败", "1004"));
        when(recordService.updateOrInsertRecord(any(), anyBoolean())).thenReturn(true);

        WeaResult<Map<String, Object>> result = action.doPush(request("1004", "2001"));

        assertFalse(result.isStatus());
        verify(recordService).updateOrInsertRecord(any(), anyBoolean());
    }

    @Test
    @DisplayName("归档方案id从平台请求顶层带入推送模型")
    void shouldCarryChannelIdIntoDataModel() {
        ArchiveDataModel dataModel = ArchiveDataModel.from(request("1005", "2001"));
        assertEquals("2001", dataModel.getChannelId());
    }

    private static EcodePushRequest request(String requestId, String channelId) {
        Map<String, Object> outDataModel = new HashMap<>(2);
        outDataModel.put("requestId", requestId);
        EcodePushRequest request = new EcodePushRequest();
        request.setRequestId(requestId);
        request.setChannelId(channelId);
        request.setOutDataModel(outDataModel);
        return request;
    }
}
