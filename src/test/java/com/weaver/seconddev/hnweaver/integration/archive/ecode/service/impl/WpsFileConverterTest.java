package com.weaver.seconddev.hnweaver.integration.archive.ecode.service.impl;

import com.weaver.seconddev.hnweaver.integration.archive.ecode.bean.FileConvertParam;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.exception.FileConvertException;
import com.weaver.seconddev.hnweaver.integration.archive.ecode.util.UserUtil;
import com.weaver.teams.domain.user.SimpleEmployee;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** <p>验证档案转换入口将参数和用户传给公共转换器。</p> */
class WpsFileConverterTest {
    @Test
    @DisplayName("原转换入口委托公共转换器并透传保存结果")
    void shouldDelegateToCommonConverter() {
        com.weaver.seconddev.hnweaver.common.doc.WpsFileConverter common =
                mock(com.weaver.seconddev.hnweaver.common.doc.WpsFileConverter.class);
        UserUtil userUtil = mock(UserUtil.class);
        SimpleEmployee user = mock(SimpleEmployee.class);
        when(userUtil.getUser()).thenReturn(user);
        when(user.getEmployeeId()).thenReturn(20L);
        when(common.convert(10L, "result.pdf", "pdf", 20L)).thenReturn(true, false);
        WpsFileConverter converter = new WpsFileConverter(common, userUtil);
        FileConvertParam param = new FileConvertParam("unused.docx", "result.pdf", "pdf", 10L);
        assertTrue(converter.convert(param));
        assertFalse(converter.convert(param));
        verify(common, times(2)).convert(10L, "result.pdf", "pdf", 20L);
    }

    @Test
    @DisplayName("公共转换失败时保留原档案转换异常类型")
    void shouldPreserveArchiveException() {
        com.weaver.seconddev.hnweaver.common.doc.WpsFileConverter common =
                mock(com.weaver.seconddev.hnweaver.common.doc.WpsFileConverter.class);
        UserUtil userUtil = mock(UserUtil.class);
        SimpleEmployee user = mock(SimpleEmployee.class);
        when(userUtil.getUser()).thenReturn(user);
        when(user.getEmployeeId()).thenReturn(20L);
        when(common.convert(10L, "result.pdf", "pdf", 20L)).thenThrow(new IllegalStateException("转换失败"));
        WpsFileConverter converter = new WpsFileConverter(common, userUtil);
        FileConvertException exception = assertThrows(FileConvertException.class,
                () -> converter.convert(new FileConvertParam("unused.docx", "result.pdf", "pdf", 10L)));
        assertEquals("转换失败", exception.getMessage());
    }
}
