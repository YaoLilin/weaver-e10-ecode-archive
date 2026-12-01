package com.weaver.seconddev.hnweaver.integration.archive.ecode.service;

import cn.hutool.core.text.CharSequenceUtil;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.weaver.common.cache.base.BaseCache;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchiveDataModel;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.config.ArchiveProperties;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * @author 姚礼林
 * @desc 档案推送的重复推送判定 <br>
 * 实现功能：
 * <ul>
 * <li>归档方案（定时任务）自动触发的推送，按推送记录台账判重：已推送成功或已推送待档案系统反馈的流程不再重复推送</li>
 * <li>人工在台账点击「重新推送」时先调用取归档日志id的接口，该接口把流程标记为人工重推，标记有效期内推送免判重</li>
 * <li>标记内同时保存操作人与归档日志id，推送完成后用于向台账明细记录本次人工重推</li>
 * </ul>
 * 两条链路走的是同一个档案集成 RPC 入口，平台入参不带触发来源，只能靠调用侧打标区分。
 * @date 2026/11/26
 **/
@Slf4j
@Component
@RequiredArgsConstructor
public class ArchivePushGuard {
    private static final String CACHE_MODULE = "seconddev";
    static final String MANUAL_MARK_PREFIX = "secondev:archive:manual-repush:";
    private static final String MARK_VALUE = "1";

    private final BaseCache baseCache;
    private final ArchiveProperties archiveProperties;
    private final ArchiveRecordService archiveRecordService;

    /**
     * 记录这批流程由人工点击重推触发，有效期内推送免判重
     * @param requestIds 台账中选中的流程请求id
     * @param operatorId 点击重推的操作人id，获取不到时传空
     * @param operatorName 点击重推的操作人姓名，获取不到时传空
     * @param archiveLogIds 点击时平台返回的归档日志id，多个以英文逗号分隔
     */
    public void markManualPush(List<String> requestIds, Long operatorId, String operatorName, String archiveLogIds) {
        int ttl = archiveProperties.getManualMarkTtlSeconds();
        ManualRepushMark mark = new ManualRepushMark();
        mark.setOperatorId(operatorId);
        mark.setOperatorName(operatorName);
        mark.setArchiveLogIds(archiveLogIds);
        String markValue = JSON.toJSONString(mark);
        for (String requestId : requestIds) {
            if (CharSequenceUtil.isBlank(requestId)) {
                continue;
            }
            if (!baseCache.set(CACHE_MODULE, MANUAL_MARK_PREFIX + requestId, markValue, ttl)) {
                log.error("人工重推标记写入缓存失败，流程 {} 的本次重推可能被台账判重跳过", requestId);
            }
        }
        log.info("标记人工重推流程 {} 条，操作人 {}（{}），有效期 {} 秒",
                requestIds.size(), operatorName, operatorId, ttl);
    }

    /**
     * 读取流程近期的人工重推标记
     * @param requestId 流程请求id
     * @return 无标记返回空；有标记返回标记内容，旧版本标记只含固定值时操作人与归档日志id为空
     */
    public Optional<ManualRepushMark> readManualMark(String requestId) {
        Object cacheValue = baseCache.get(CACHE_MODULE, MANUAL_MARK_PREFIX + requestId);
        if (cacheValue == null) {
            return Optional.empty();
        }
        String markValue = String.valueOf(cacheValue);
        if (CharSequenceUtil.isBlank(markValue)) {
            return Optional.empty();
        }
        if (MARK_VALUE.equals(markValue)) {
            return Optional.of(new ManualRepushMark());
        }
        try {
            return Optional.of(JSON.parseObject(markValue, ManualRepushMark.class));
        } catch (JSONException e) {
            log.warn("人工重推标记解析失败，流程 {} 按无操作人处理", requestId, e);
            return Optional.of(new ManualRepushMark());
        }
    }

    /**
     * 自动推送前查推送记录台账，判断本次是否应跳过
     * @param dataModel 档案推送参数
     * @return 跳过原因，为空表示可以推送
     */
    public Optional<String> findSkipReason(ArchiveDataModel dataModel) {
        if (!archiveProperties.isDedupEnabled()) {
            return Optional.empty();
        }
        String channelId = archiveProperties.isDedupUseChannel() ? dataModel.getChannelId() : null;
        Optional<ArchiveResultStatus> statusOp = archiveRecordService.findPushedStatus(dataModel.getRequestId(), channelId);
        if (!statusOp.isPresent()) {
            return Optional.empty();
        }
        ArchiveResultStatus status = statusOp.get();
        if (status == ArchiveResultStatus.SUCCESS) {
            return Optional.of("台账已有归档成功记录");
        }
        return Optional.of("台账已有推送待档案系统反馈的记录");
    }
}
