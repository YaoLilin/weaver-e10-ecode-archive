package com.weaver.seconddev.hnweaver.integration.archive.ecode.controller;

import cn.hutool.core.text.CharSequenceUtil;
import com.weaver.common.authority.annotation.WeaPermission;
import com.weaver.common.base.entity.result.WeaResult;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchiveLogService;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.ArchivePushGuard;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.util.UserUtil;
import com.weaver.teams.domain.user.SimpleEmployee;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author 姚礼林
 * @desc 档案归档日志接口
 * @date 2025/10/16
 **/
@WeaPermission(publicPermission = true)
@RestController
@RequestMapping({"/api/secondev/hnweaver/integration/archive/log"})
@Slf4j
@RequiredArgsConstructor
public class ArchiveLogController {
    private final ArchiveLogService archiveLogService;
    private final ArchivePushGuard pushGuard;
    private final UserUtil userUtil;

    /**
     * 按流程请求id查归档日志id，供推送记录台账的重新推送按钮调用<br>
     * 该接口只由台账按钮调用，调用即视为人工重推，因此同时给人工重推打标，使后续推送免判重
     * @param requestIds 流程请求id，多个以英文逗号分隔
     * @return 归档日志id列表
     */
    @GetMapping
    public WeaResult<List<String>> getLogIds(@RequestParam(name = "requestIds") String requestIds) {
        try {
            if (CharSequenceUtil.isBlank(requestIds)) {
                return WeaResult.fail("[requestIds] 参数不能为空", true);
            }
            List<String> requestIdList = Arrays.stream(requestIds.split(","))
                    .map(String::trim).filter(CharSequenceUtil::isNotBlank).collect(Collectors.toList());
            List<String> logIds = archiveLogService.getLogIdsByRequestIds(requestIdList);
            SimpleEmployee operator = currentOperator();
            pushGuard.markManualPush(requestIdList, operator == null ? null : operator.getId(),
                    operator == null ? "" : operator.getName(), String.join(",", logIds));
            return WeaResult.success(logIds);
        } catch (Throwable e) {
            log.error("获取归档日志id失败，requestIds：{}", requestIds, e);
            return WeaResult.fail(e.getMessage(), e);
        }
    }

    @GetMapping("/all-failed")
    public WeaResult<List<String>> getAllFailedLogIds() {
        List<String> logIds = archiveLogService.getAllFailedLogIds();
        return WeaResult.success(logIds);
    }

    /**
     * 获取当前点击重推的操作人，用于写入人工重推明细
     * @return 当前操作人，获取失败返回 null，不影响重推
     */
    private SimpleEmployee currentOperator() {
        try {
            return userUtil.getUser();
        } catch (Throwable e) {
            log.warn("获取人工重推操作人失败，本次明细不记录操作人", e);
            return null;
        }
    }

}
