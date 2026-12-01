package com.weaver.seconddev.hnweaver.integration.archive.ecode.service.impl;

import com.weaver.seconddev.hnweaver.common.EbFormDataChangeClient;
import com.weaver.seconddev.hnweaver.common.SqlExecuteClient;
import com.weaver.seconddev.hnweaver.common.bean.FormData;
import com.weaver.seconddev.hnweaver.common.bean.FormDetailData;
import com.weaver.seconddev.hnweaver.common.bean.FormFieldData;
import com.weaver.seconddev.hnweaver.common.bean.ResultAndMsg;
import com.weaver.seconddev.hnweaver.common.constants.DetailUpdateType;
import com.weaver.seconddev.hnweaver.common.domain.entity.FormEntity;
import com.weaver.seconddev.hnweaver.common.service.FormInfoService;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.config.ArchiveProperties;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.domaim.dto.ArchiveRecordDto;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.util.UserUtil;
import com.weaver.teams.domain.user.SimpleEmployee;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** <p>验证推送记录台账的字段组装：归档方案id 是否写入由 archive.recordChannel 单独控制，人工重推明细按条件追加。</p> */
class ArchiveRecordServiceImplTest {
    private EbFormDataChangeClient formDataChangeClient;
    private FormInfoService formInfoService;
    private ArchiveProperties properties;
    private ArchiveRecordServiceImpl service;

    @BeforeEach
    void setUp() {
        formDataChangeClient = mock(EbFormDataChangeClient.class);
        SqlExecuteClient sqlExecuteClient = mock(SqlExecuteClient.class);
        UserUtil userUtil = mock(UserUtil.class);
        formInfoService = mock(FormInfoService.class);
        properties = new ArchiveProperties();

        SimpleEmployee user = mock(SimpleEmployee.class);
        when(user.getTenantKey()).thenReturn("testTenant");
        when(userUtil.getUser()).thenReturn(user);
        FormEntity form = new FormEntity();
        form.setId(1001L);
        when(formInfoService.getFormByTableName(any(), anyString(), any())).thenReturn(Optional.of(form));

        ResultAndMsg saved = new ResultAndMsg();
        saved.setSuccess(true);
        when(formDataChangeClient.batchUpdateByConditionFields(anyList(), anyLong(), anyList(), anyBoolean(),
                any(DetailUpdateType.class), any())).thenReturn(saved);

        service = new ArchiveRecordServiceImpl(formDataChangeClient, sqlExecuteClient, userUtil,
                formInfoService, properties);
    }

    @Test
    @DisplayName("未配置归档方案开关时台账仍写入归档方案id")
    void shouldWriteChannelIdByDefault() {
        assertTrue(service.updateOrInsertRecord(record("2001"), true));
        assertEquals("2001", fieldValue("archive_channel_id"));
    }

    @Test
    @DisplayName("关闭 archive.recordChannel 后台账不再写归档方案id")
    void shouldOmitChannelIdWhenDisabled() {
        properties.setRecordChannel("0");
        assertTrue(service.updateOrInsertRecord(record("2001"), true));
        assertTrue(fieldNames().stream().noneMatch("archive_channel_id"::equals));
    }

    @Test
    @DisplayName("判重开关不影响台账写入归档方案id")
    void shouldIgnoreDedupSwitchWhenWriting() {
        properties.setDedupUseChannel("0");
        assertTrue(service.updateOrInsertRecord(record("2001"), true));
        assertEquals("2001", fieldValue("archive_channel_id"));
    }

    @Test
    @DisplayName("人工重推明细按台账记录追加一行")
    void shouldAppendRepushDetailRow() {
        when(formInfoService.getSubFormId(any(), anyString(), any())).thenReturn(Optional.of(2001L));
        ManualRepushMark mark = new ManualRepushMark();
        mark.setOperatorId(77L);
        mark.setOperatorName("姚礼林");
        mark.setArchiveLogIds("10,11");

        assertTrue(service.appendRepushRecord("1192830667340734468", mark, true, "推送成功"));

        ArgumentCaptor<List<FormData>> captor = ArgumentCaptor.forClass(List.class);
        verify(formDataChangeClient).batchUpdateByConditionFields(captor.capture(), anyLong(),
                anyList(), eq(false), eq(DetailUpdateType.INSERT), any());
        FormDetailData detail = captor.getValue().get(0).getDetailFieldData().get(0);
        assertEquals(2001L, detail.getSubFormId());
        java.util.Map<String, String> row = detail.getDetailFieldData().get(0).stream()
                .collect(java.util.stream.Collectors.toMap(FormFieldData::getFieldName, FormFieldData::getValue));
        assertEquals("77", row.get("operator_id"));
        assertEquals("10,11", row.get("archive_log_ids"));
        assertEquals("1", row.get("repush_result"));
        assertEquals("推送成功", row.get("push_msg"));
        assertNotNull(row.get("repush_time"));
    }

    @Test
    @DisplayName("人工重推明细表不存在时不写台账")
    void shouldSkipRepushDetailWhenTableMissing() {
        when(formInfoService.getSubFormId(any(), anyString(), any())).thenReturn(Optional.empty());

        assertFalse(service.appendRepushRecord("1192830667340734468", new ManualRepushMark(), false, "档案包上传失败"));

        verify(formDataChangeClient, never())
                .batchUpdateByConditionFields(anyList(), anyLong(), anyList(), anyBoolean(),
                        any(DetailUpdateType.class), any());
    }

    private ArchiveRecordDto record(String channelId) {
        ArchiveRecordDto recordDto = new ArchiveRecordDto();
        recordDto.setRequestId(1192830667340734468L);
        recordDto.setChannelId(channelId);
        recordDto.setStatus(ArchiveResultStatus.WAITING);
        return recordDto;
    }

    @SuppressWarnings("unchecked")
    private List<FormFieldData> savedFields() {
        ArgumentCaptor<List<FormData>> captor = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(formDataChangeClient).batchUpdateByConditionFields(captor.capture(), anyLong(),
                anyList(), anyBoolean(), any(DetailUpdateType.class), any());
        return captor.getValue().get(0).getMainFieldData();
    }

    private List<String> fieldNames() {
        return savedFields().stream().map(FormFieldData::getFieldName).collect(java.util.stream.Collectors.toList());
    }

    private String fieldValue(String fieldName) {
        return savedFields().stream().filter(field -> fieldName.equals(field.getFieldName()))
                .map(FormFieldData::getValue).findFirst().orElse(null);
    }
}
