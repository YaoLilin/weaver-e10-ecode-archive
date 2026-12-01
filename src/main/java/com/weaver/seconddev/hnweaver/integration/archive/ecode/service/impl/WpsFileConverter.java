package com.weaver.seconddev.hnweaver.integration.archive.ecode.service.impl;

import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.FileConvertParam;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.exception.FileConvertException;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.service.FileConverter;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.util.UserUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * <p>保留档案模块文件转换接口，通过 common 转换器执行 WPS 转换。</p>
 * @author 姚礼林
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class WpsFileConverter implements FileConverter {
    private final com.weaver.seconddev.hnweaver.common.doc.WpsFileConverter commonWpsFileConverter;
    private final UserUtil userUtil;

    /**
     * <p>取得当前或配置用户后，将原附件交由公共转换器处理。</p>
     * @param param 原附件、保存路径及目标格式
     * @return 转换结果是否保存成功
     */
    @Override
    public boolean convert(FileConvertParam param) {
        try {
            return commonWpsFileConverter.convert(param.getFileId(), param.getSaveFilePath(),
                    param.getTargetFormat(), userUtil.getUser().getEmployeeId());
        } catch (IllegalStateException exception) {
            log.error("档案文件转换失败，文件ID：{}", param.getFileId(), exception);
            throw new FileConvertException(exception.getMessage());
        }
    }
}
