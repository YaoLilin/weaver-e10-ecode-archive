package com.weaver.seconddev.hnweaver.integration.archive.ecode.config;

import cn.hutool.core.convert.Convert;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.context.annotation.Configuration;

/**
 * @author 姚礼林
 * @desc 档案推送配置类
 * @date 2025/7/25
 **/
@Data
@Configuration
@RefreshScope
public class ArchiveProperties {
    /**
     * 配置项的开启取值
     */
    private static final String ENABLED = "1";

    /**
     * 人工重推标记的默认有效期，单位秒
     */
    private static final int DEFAULT_MANUAL_MARK_TTL = 120;

    /**
     * 归档方案id相关开关的关闭取值，未配置或非 0 时均按开启处理
     */
    private static final String DISABLED = "0";

    @Value("${archive.tempFilePath:}")
    private String tempFilePath;

    @Value("${archive.deleteTempFiles:1}")
    private String deleteTempFiles;

    /**
     * 档案推送时获取的用户id，取当前租户的管理员用户id
     */
    @Value("${archive.userId:}")
    private String userId;

    /**
     * 自动推送是否按推送记录台账判重，1-开启，其它值-关闭
     */
    @Value("${archive.dedupEnabled:1}")
    private String dedupEnabled;

    /**
     * 判重是否带上归档方案id维度，0-关闭，其它值或不配置-开启<br>
     * 台账中归档方案id为空的历史记录同样视为已推送，等同只按流程请求id判重；示例：archive.dedupUseChannel=0
     */
    @Value("${archive.dedupUseChannel:1}")
    private String dedupUseChannel;

    /**
     * 推送记录台账是否写入归档方案id（字段 archive_channel_id），0-关闭，其它值或不配置-写入<br>
     * 台账表单尚未创建该字段的环境才需关闭；示例：archive.recordChannel=0
     */
    @Value("${archive.recordChannel:1}")
    private String recordChannel;

    /**
     * 人工重推标记的有效期，单位秒
     */
    @Value("${archive.manualMarkTtl:120}")
    private String manualMarkTtl;

    /**
     * 自动推送是否按台账判重
     * @return 开启返回 true
     */
    public boolean isDedupEnabled() {
        return ENABLED.equals(dedupEnabled);
    }

    /**
     * 判重是否带上归档方案id维度，未配置时默认开启
     * @return 关闭返回 false
     */
    public boolean isDedupUseChannel() {
        return !DISABLED.equals(dedupUseChannel);
    }

    /**
     * 推送记录台账是否写入归档方案id，未配置时默认写入
     * @return 关闭返回 false
     */
    public boolean isRecordChannelEnabled() {
        return !DISABLED.equals(recordChannel);
    }

    /**
     * 人工重推标记的有效期
     * @return 配置值，配置非法时返回默认值 120 秒
     */
    public int getManualMarkTtlSeconds() {
        return Convert.toInt(manualMarkTtl, DEFAULT_MANUAL_MARK_TTL);
    }
}
