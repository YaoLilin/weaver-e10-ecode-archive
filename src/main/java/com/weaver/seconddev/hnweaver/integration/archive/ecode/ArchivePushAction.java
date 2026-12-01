package com.weaver.seconddev.hnweaver.integration.archive.ecode;

import com.alibaba.fastjson.JSON;
import com.weaver.common.base.entity.result.WeaResult;
import com.weaver.intcenter.ias.core.api.hook.EcodeInterface;
import com.weaver.intcenter.ias.core.api.hook.dto.EcodePushRequest;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchiveDataModel;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ArchivePushResult;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.ManualRepushMark;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.constants.ArchiveResultStatus;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.domaim.dto.ArchiveRecordDto;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.lock.ArchiveLocalLocks;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchivePushGuard;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchiveRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * @author 姚礼林
 * @desc 档案推送入口，需配置到档案集成ecode档案推送方案中，并修改xml配置文件 <br>
 * 实现功能：
 * <ul>
 * <li>并发控制：同一条流程同时只允许一个推送任务执行，避免临时目录互删和重复档案包</li>
 * <li>重复推送拦截：归档方案自动触发的推送按推送记录台账判重，人工重推免判重</li>
 * </ul>
 * 跳过本次推送时返回成功，让档案集成的归档日志记为成功，否则平台会不断重推。
 * @date 2025/7/24
 **/
@Slf4j
@Service("ArchivePushActionByEcode")
@RequiredArgsConstructor
public class ArchivePushAction implements EcodeInterface {
    private static final String LOCK_KEY_PREFIX = "archive:push:";

    private final AbstractEcodeArchivePushManage ecodeArchivePushManage;
    private final ArchiveRecordService recordService;
    private final ArchivePushGuard pushGuard;
    private final ArchiveLocalLocks localLocks;

    @Override
    public WeaResult<Map<String, Object>> doPush(EcodePushRequest request) {
        log.info("参数：{}", JSON.toJSONString(request));
        ArchiveDataModel dataModel = ArchiveDataModel.from(request);
        String requestId = dataModel.getRequestId();

        Optional<ArchiveLocalLocks.Lease> leaseOp = localLocks.tryAcquire(LOCK_KEY_PREFIX + requestId);
        if (!leaseOp.isPresent()) {
            log.warn("流程 {} 已有档案推送在执行，本次跳过", requestId);
            return skipped("同一条流程的档案推送正在进行中，本次跳过");
        }
        try {
            return push(request, dataModel);
        } finally {
            leaseOp.get().close();
        }
    }

    private WeaResult<Map<String, Object>> push(EcodePushRequest request, ArchiveDataModel dataModel) {
        String requestId = dataModel.getRequestId();
        Optional<ManualRepushMark> manualMarkOp = pushGuard.readManualMark(requestId);
        if (!manualMarkOp.isPresent()) {
            Optional<String> skipReason = pushGuard.findSkipReason(dataModel);
            if (skipReason.isPresent()) {
                log.info("流程 {} 跳过重复推送：{}", requestId, skipReason.get());
                return skipped(skipReason.get());
            }
        } else {
            log.info("流程 {} 为人工重推，跳过台账判重", requestId);
        }

        ArchivePushResult result = ecodeArchivePushManage.doPush(dataModel);
        if (!result.isSuccess()) {
            log.error("档案推送错误，错误信息：{}", result.getMsg());
            recordError(Long.parseLong(requestId), request.getChannelId(), result.getMsg());
            appendRepushRecord(requestId, manualMarkOp, false, result.getMsg());
            return WeaResult.fail("档案推送错误：" + result.getMsg(), true);
        }
        log.info("档案推送成功");
        appendRepushRecord(requestId, manualMarkOp, true, "推送成功");
        return WeaResult.success(new HashMap<>(1));
    }

    /**
     * 人工重推的推送完成后，向台账的人工重推明细追加一条记录
     * @param requestId 流程请求id
     * @param manualMarkOp 人工重推标记，自动推送时为空
     * @param success 本次推送是否成功
     * @param message 推送结果说明
     */
    private void appendRepushRecord(String requestId, Optional<ManualRepushMark> manualMarkOp,
                                    boolean success, String message) {
        if (!manualMarkOp.isPresent()) {
            return;
        }
        recordService.appendRepushRecord(requestId, manualMarkOp.get(), success, message);
    }

    private WeaResult<Map<String, Object>> skipped(String reason) {
        Map<String, Object> data = new HashMap<>(2);
        data.put("skipped", true);
        data.put("reason", reason);
        return WeaResult.success(data);
    }

    private void recordError(long requestId, String channelId, String errorMsg) {
        ArchiveRecordDto recordDto = new ArchiveRecordDto();
        recordDto.setRequestId(requestId);
        recordDto.setWorkflow(requestId);
        recordDto.setChannelId(channelId);
        recordDto.setMsg(errorMsg);
        recordDto.setStatus(ArchiveResultStatus.INNER_ERROR);
        boolean result = recordService.updateOrInsertRecord(recordDto, true);
        if (!result) {
            log.error("推送错误记录到建模中失败");
        }
    }
}
