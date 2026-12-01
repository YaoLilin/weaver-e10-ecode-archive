package com.weaver.seconddev.hnweaver.integration.archive.ecode.bean;

import lombok.Data;

/**
 * @author 姚礼林
 * @desc 人工重推标记内容 <br>
 * 实现功能：台账按钮点击时随免判重标记一起写入缓存，推送完成后用于向台账明细记录本次人工重推
 * @date 2026/11/27
 **/
@Data
public class ManualRepushMark {
    /**
     * 点击重推的操作人id，写入明细表的人员字段
     */
    private Long operatorId;

    /**
     * 点击重推的操作人姓名，用于日志与排查
     */
    private String operatorName;

    /**
     * 点击时平台返回的归档日志id，多个以英文逗号分隔
     */
    private String archiveLogIds;
}
