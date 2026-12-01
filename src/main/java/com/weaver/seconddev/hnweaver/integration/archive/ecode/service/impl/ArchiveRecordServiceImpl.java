package com.weaver.seconddev.hnweaver.integration.archive.ecode.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.text.CharSequenceUtil;
import com.weaver.seconddev.hnweaver.common.EbFormDataChangeClient;
import com.weaver.seconddev.hnweaver.common.SqlExecuteClient;
import com.weaver.seconddev.hnweaver.common.bean.FormData;
import com.weaver.seconddev.hnweaver.common.bean.FormDetailData;
import com.weaver.seconddev.hnweaver.common.bean.FormFieldData;
import com.weaver.seconddev.hnweaver.common.bean.ResultAndMsg;
import com.weaver.seconddev.hnweaver.common.bean.SqlExecuteResult;
import com.weaver.seconddev.hnweaver.common.constants.DatasourceGroupType;
import com.weaver.seconddev.hnweaver.common.constants.DetailUpdateType;
import com.weaver.seconddev.hnweaver.common.domain.entity.FormEntity;
import com.weaver.seconddev.hnweaver.common.exception.FormNotFoundException;
import com.weaver.seconddev.hnweaver.common.exception.SqlExecuteException;
import com.weaver.seconddev.hnweaver.common.service.FormInfoService;
import com.weaver.seconddev.hnweaver.common.util.SqlUtil;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.config.ArchiveProperties;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.domaim.dto.ArchiveRecordDto;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchiveRecordService;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.util.UserUtil;
import com.weaver.teams.domain.user.SimpleEmployee;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author 姚礼林
 * @desc 处理档案系统反馈，接收档案系统归档结果，并向推送台账的人工重推明细追加记录
 * @date 2025/9/8
 **/
@RequiredArgsConstructor
@Slf4j
@Service
public class ArchiveRecordServiceImpl implements ArchiveRecordService {
    /**
     * 台账中记录人工重推的明细表表名
     */
    private static final String REPUSH_DETAIL_TABLE = "uf_archive_repush_detail";

    /**
     * 明细表推送结果选项「成功」的取值
     */
    private static final String REPUSH_RESULT_SUCCESS = "1";

    /**
     * 明细表推送结果选项「失败」的取值
     */
    private static final String REPUSH_RESULT_FAILURE = "0";

    @Setter
    private String tableName = "uf_archive_feedback_result";
    private final EbFormDataChangeClient ebFormDataChangeClient;
    private final SqlExecuteClient sqlExecuteClient;
    private final UserUtil userUtil;
    private final FormInfoService formInfoService;
    private final ArchiveProperties archiveProperties;

    @Override
    public boolean updateOrInsertRecord(ArchiveRecordDto recordDto, boolean insert) {
        SimpleEmployee user = userUtil.getUser();
        Optional<FormEntity> formOp = formInfoService.getFormByTableName(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                tableName, user.getTenantKey());
        if (!formOp.isPresent()) {
            throw new FormNotFoundException("无法查询到表信息，表名：" + tableName);
        }
        FormEntity form = formOp.get();

        List<FormFieldData> fieldData = buildFieldData(recordDto);
        List<String> conditionFields = CollUtil.toList("request_id");

        FormData formData = new FormData();
        formData.setFormId(form.getId());
        formData.setMainFieldData(fieldData);

        ResultAndMsg result = ebFormDataChangeClient.batchUpdateByConditionFields(CollUtil.toList(formData), form.getId(),
                conditionFields, insert, DetailUpdateType.UPDATE, user);
        if (!result.isSuccess()) {
            log.error("表单数据保存失败：{}", result.getMsg());
            return false;
        }
        return true;
    }

    @Override
    public boolean appendRepushRecord(String requestId, ManualRepushMark mark, boolean success, String message) {
        SimpleEmployee user = userUtil.getUser();
        Optional<Long> subFormIdOp = formInfoService.getSubFormId(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                REPUSH_DETAIL_TABLE, user.getTenantKey());
        if (!subFormIdOp.isPresent()) {
            log.error("无法查询到人工重推明细表信息，表名：{}", REPUSH_DETAIL_TABLE);
            return false;
        }
        Optional<FormEntity> formOp = formInfoService.getFormByTableName(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                tableName, user.getTenantKey());
        if (!formOp.isPresent()) {
            throw new FormNotFoundException("无法查询到表信息，表名：" + tableName);
        }
        FormEntity form = formOp.get();

        List<FormFieldData> detailRow = new ArrayList<>(5);
        detailRow.add(new FormFieldData("repush_time", DateUtil.format(new Date(), "yyyy-MM-dd HH:mm:ss")));
        detailRow.add(new FormFieldData("operator_id",
                mark.getOperatorId() == null ? "" : String.valueOf(mark.getOperatorId())));
        detailRow.add(new FormFieldData("archive_log_ids", CharSequenceUtil.blankToDefault(mark.getArchiveLogIds(), "")));
        detailRow.add(new FormFieldData("repush_result", success ? REPUSH_RESULT_SUCCESS : REPUSH_RESULT_FAILURE));
        detailRow.add(new FormFieldData("push_msg", CharSequenceUtil.blankToDefault(message, "")));

        FormDetailData detailData = new FormDetailData();
        detailData.setSubFormId(subFormIdOp.get());
        detailData.setDetailFieldData(Collections.singletonList(detailRow));

        FormData formData = new FormData();
        formData.setFormId(form.getId());
        formData.setMainFieldData(CollUtil.toList(new FormFieldData("request_id", requestId)));
        formData.setDetailFieldData(CollUtil.toList(detailData));

        ResultAndMsg result = ebFormDataChangeClient.batchUpdateByConditionFields(CollUtil.toList(formData), form.getId(),
                CollUtil.toList("request_id"), false, DetailUpdateType.INSERT, user);
        if (!result.isSuccess()) {
            log.error("人工重推明细写入失败，requestId：{}，msg：{}", requestId, result.getMsg());
            return false;
        }
        return true;
    }

    @Override
    public boolean existRecord(String archiveId) {
        String sql = "SELECT ID FROM " + tableName + " WHERE request_id=? AND " + SqlUtil.NO_DELETE;
        SqlExecuteResult result = sqlExecuteClient.executeSql(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                sql, archiveId);
        if (!result.isSuccess()) {
            log.error("查询sql错误，sql:{}；archiveId：{}", sql, archiveId);
            return false;
        }
        return !result.getRecords().isEmpty();
    }

    @Override
    public List<Long> getAllFailedRequestIds() {
        String sql = "SELECT REQUEST_ID FROM " + tableName + " WHERE status not in (?,?)";
        SqlExecuteResult result = sqlExecuteClient.executeSql(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                sql, ArchiveResultStatus.SUCCESS.getValue(), ArchiveResultStatus.WAITING.getValue());
        if (!result.isSuccess()) {
            throw new SqlExecuteException("查询所有失败的档案请求id出错，sql执行出错");
        }
        return result.getRecords().stream().map(record -> Convert.toLong(record.get("REQUEST_ID")))
                .filter(Objects::nonNull).collect(Collectors.toList());
    }

    @Override
    public Optional<ArchiveResultStatus> findPushedStatus(String requestId, String channelId) {
        StringBuilder sql = new StringBuilder("SELECT STATUS FROM ").append(tableName)
                .append(" WHERE REQUEST_ID=? AND ").append(SqlUtil.NO_DELETE)
                .append("AND STATUS IN (?,?)");
        List<Object> params = new ArrayList<>(3);
        params.add(requestId);
        params.add(ArchiveResultStatus.SUCCESS.getValue());
        params.add(ArchiveResultStatus.WAITING.getValue());
        if (CharSequenceUtil.isNotBlank(channelId)) {
            // 历史台账没有归档方案id，空值记录同样视为已推送，避免升级后旧流程被重复推送
            sql.append(" AND (ARCHIVE_CHANNEL_ID IS NULL OR ARCHIVE_CHANNEL_ID = '' OR ARCHIVE_CHANNEL_ID = ?)");
            params.add(channelId);
        }

        SqlExecuteResult result = sqlExecuteClient.executeSql(DatasourceGroupType.WEAVER_EBUILDER_FORM_SERVICE,
                sql.toString(), params.toArray());
        if (!result.isSuccess()) {
            log.error("查询档案推送台账失败，requestId:{}；channelId:{}", requestId, channelId);
            return Optional.empty();
        }
        return result.getRecords().stream().findFirst()
                .map(record -> ArchiveResultStatus.getByValue(Convert.toInt(record.get("STATUS"), -1)));
    }

    private @NotNull List<FormFieldData> buildFieldData(ArchiveRecordDto recordDto) {
        List<FormFieldData> fieldData = new ArrayList<>();
        if (recordDto.getRequestId() != null) {
            fieldData.add(new FormFieldData("request_id", recordDto.getRequestId().toString()));
        }
        if (recordDto.getChannelId() != null && archiveProperties.isRecordChannelEnabled()) {
            fieldData.add(new FormFieldData("archive_channel_id", recordDto.getChannelId()));
        }
        if (recordDto.getWorkflow() != null) {
            fieldData.add(new FormFieldData("workflow", recordDto.getWorkflow().toString()));
        }
        if (recordDto.getStatus() != null) {
            fieldData.add(new FormFieldData("status",String.valueOf(recordDto.getStatus().getValue())));
        }
        if (recordDto.getFeedbackMsg() != null) {
            fieldData.add(new FormFieldData("feedback_msg", recordDto.getFeedbackMsg()));
        }
        if (recordDto.getPushedTime() != null) {
            fieldData.add(new FormFieldData("pushed_time", recordDto.getPushedTime()));
        }
        if (recordDto.getMsg() != null) {
            fieldData.add(new FormFieldData("msg", recordDto.getMsg()));
        }
        if (recordDto.getArchivePackage() != null) {
            FormFieldData field = new FormFieldData("archive_package", "");
            field.setFile(true);
            field.setFilePath(recordDto.getArchivePackage().getAbsolutePath());
            fieldData.add(field);
        }
        return fieldData;
    }

}
