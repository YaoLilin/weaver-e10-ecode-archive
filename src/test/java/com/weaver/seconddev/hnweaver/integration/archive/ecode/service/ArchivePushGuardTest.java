package com.weaver.seconddev.hnweaver.integration.archive.ecode.service;

import com.weaver.common.cache.base.BaseCache;
import com.alibaba.fastjson.JSON;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchiveDataModel;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.config.ArchiveProperties;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** <p>验证自动推送按台账判重、人工重推免判重。</p> */
class ArchivePushGuardTest {
    private BaseCache baseCache;
    private ArchiveRecordService recordService;
    private ArchiveProperties properties;
    private ArchivePushGuard guard;

    @BeforeEach
    void setUp() {
        baseCache = mock(BaseCache.class);
        recordService = mock(ArchiveRecordService.class);
        properties = new ArchiveProperties();
        properties.setDedupEnabled("1");
        properties.setDedupUseChannel("1");
        properties.setManualMarkTtl("60");
        guard = new ArchivePushGuard(baseCache, properties, recordService);
    }

    @Test
    @DisplayName("台账已有归档成功记录时自动推送被跳过")
    void shouldSkipWhenLedgerArchivedSuccess() {
        when(recordService.findPushedStatus("1001", "2001")).thenReturn(Optional.of(ArchiveResultStatus.SUCCESS));
        Optional<String> reason = guard.findSkipReason(dataModel("1001", "2001"));
        assertTrue(reason.isPresent());
        assertEquals("台账已有归档成功记录", reason.get());
    }

    @Test
    @DisplayName("台账已有待档案系统反馈记录时自动推送被跳过")
    void shouldSkipWhenWaitingFeedback() {
        when(recordService.findPushedStatus(anyString(), anyString()))
                .thenReturn(Optional.of(ArchiveResultStatus.WAITING));
        assertTrue(guard.findSkipReason(dataModel("1002", "2001")).isPresent());
    }

    @Test
    @DisplayName("台账没有推送记录时不跳过")
    void shouldPushWhenNoLedgerRecord() {
        when(recordService.findPushedStatus(anyString(), anyString())).thenReturn(Optional.empty());
        assertFalse(guard.findSkipReason(dataModel("1003", "2001")).isPresent());
    }

    @Test
    @DisplayName("判重开关关闭时不查台账")
    void shouldNotQueryLedgerWhenDedupDisabled() {
        properties.setDedupEnabled("0");
        assertFalse(guard.findSkipReason(dataModel("1004", "2001")).isPresent());
        verify(recordService, never()).findPushedStatus(anyString(), anyString());
    }

    @Test
    @DisplayName("未启用方案维度时只按流程请求id判重")
    void shouldIgnoreChannelWhenSwitchOff() {
        properties.setDedupUseChannel("0");
        when(recordService.findPushedStatus(any(), any())).thenReturn(Optional.empty());
        guard.findSkipReason(dataModel("1005", "2001"));
        verify(recordService).findPushedStatus("1005", null);
    }

    @Test
    @DisplayName("未配置方案维度开关时默认按归档方案id判重")
    void shouldUseChannelByDefault() {
        properties.setDedupUseChannel(null);
        when(recordService.findPushedStatus(any(), any())).thenReturn(Optional.empty());
        guard.findSkipReason(dataModel("1009", "2001"));
        verify(recordService).findPushedStatus("1009", "2001");
    }

    @Test
    @DisplayName("缓存中有人工重推标记时返回标记内容")
    void shouldReadManualMark() {
        when(baseCache.get("seconddev", ArchivePushGuard.MANUAL_MARK_PREFIX + "1006"))
                .thenReturn("{\"operatorId\":123,\"operatorName\":\"姚礼林\",\"archiveLogIds\":\"10,11\"}");
        Optional<ManualRepushMark> markOp = guard.readManualMark("1006");
        assertTrue(markOp.isPresent());
        assertEquals(123L, markOp.get().getOperatorId());
        assertEquals("姚礼林", markOp.get().getOperatorName());
        assertEquals("10,11", markOp.get().getArchiveLogIds());
        assertFalse(guard.readManualMark("1007").isPresent());
    }

    @Test
    @DisplayName("旧版本固定值标记按无操作人读取")
    void shouldReadLegacyMark() {
        when(baseCache.get("seconddev", ArchivePushGuard.MANUAL_MARK_PREFIX + "1010")).thenReturn("1");
        Optional<ManualRepushMark> markOp = guard.readManualMark("1010");
        assertTrue(markOp.isPresent());
        assertNull(markOp.get().getOperatorName());
    }

    @Test
    @DisplayName("打标按配置有效期写入缓存并带操作人与日志id")
    void shouldMarkWithConfiguredTtl() {
        when(baseCache.set(anyString(), anyString(), any(), anyInt())).thenReturn(true);
        guard.markManualPush(Collections.singletonList("1008"), 123L, "姚礼林", "10,11");
        ArgumentCaptor<String> valueCaptor = ArgumentCaptor.forClass(String.class);
        verify(baseCache).set(eq("seconddev"), eq(ArchivePushGuard.MANUAL_MARK_PREFIX + "1008"),
                valueCaptor.capture(), eq(60));
        ManualRepushMark mark = JSON.parseObject(valueCaptor.getValue(), ManualRepushMark.class);
        assertEquals(123L, mark.getOperatorId());
        assertEquals("姚礼林", mark.getOperatorName());
        assertEquals("10,11", mark.getArchiveLogIds());
    }

    private static ArchiveDataModel dataModel(String requestId, String channelId) {
        ArchiveDataModel dataModel = new ArchiveDataModel();
        dataModel.setRequestId(requestId);
        dataModel.setChannelId(channelId);
        return dataModel;
    }
}
