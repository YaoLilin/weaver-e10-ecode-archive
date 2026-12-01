package com.weaver.seconddev.hnweaver.integration.archive.ecode.service;

import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.domaim.dto.ArchiveRecordDto;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * @author 姚礼林
 * @desc 档案推送记录建模表操作
 * @date 2025/9/8
 **/
public interface ArchiveRecordService {

    /**
     * 更新或插入归档记录
     * @param recordDto 更新数据
     * @param insert    条件不满足是否插入
     * @return 执行结果
     */
    boolean updateOrInsertRecord(ArchiveRecordDto recordDto, boolean insert);

    /**
     * 向推送台账的人工重推明细追加一条记录<br>
     * 只在台账已有该流程记录时追加，不新增台账主记录
     * @param requestId 流程请求id
     * @param mark 人工重推标记，含操作人与归档日志id
     * @param success 本次推送是否成功
     * @param message 推送结果说明
     * @return 追加成功返回 true
     */
    boolean appendRepushRecord(String requestId, ManualRepushMark mark, boolean success, String message);

    /**
     * 根据档案数据包id判断台账是否存在档案推送记录
     * @param archiveId 档案数据包id，为流程请求id
     * @return 是否存在记录
     */
    boolean existRecord(String archiveId);

    /**
     * 获取所有失败的档案推送请求id
     * @return 失败的档案推送请求id
     */
    List<Long> getAllFailedRequestIds();

    /**
     * 查询台账中该流程已推送成功的记录状态，用于自动推送判重<br>
     * 只返回归档成功和已推送待反馈两种状态；归档方案id为空的历史记录视为任意方案已推送
     * @param requestId 流程请求id
     * @param channelId 归档方案id，为空时不按方案过滤
     * @return 已存在的推送状态，无记录时返回空
     */
    Optional<ArchiveResultStatus> findPushedStatus(String requestId, @Nullable String channelId);
}
