package com.ruoyi.vlstream.test.vlstream.controller;

import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.test.vlstream.pojo.entity.ModelDispatchTask;
import com.ruoyi.vlstream.test.vlstream.service.ModelDispatchTaskService;
import com.ruoyi.vlstream.test.vlstream.service.ModelDownloadSignatureService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class VlsModelDispatchControllerTest {
    @AfterEach void cleanup() { TenantContextHolder.clear(); }

    @Test
    void modelDownloadUsesPersistedBusinessNameAndKeepsArtifactIdentity() throws Exception {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDownloadSignatureService signatures = mock(ModelDownloadSignatureService.class);
        com.ruoyi.vlstream.test.vlstream.service.RemoteModelArtifactService artifacts = mock(com.ruoyi.vlstream.test.vlstream.service.RemoteModelArtifactService.class);
        VlsModelDispatchController controller = new VlsModelDispatchController();
        ReflectionTestUtils.setField(controller, "taskService", tasks);
        ReflectionTestUtils.setField(controller, "signatureService", signatures);
        ReflectionTestUtils.setField(controller, "artifactService", artifacts);
        ModelDispatchTask task = new ModelDispatchTask();
        task.setTenantId("tenant-a"); task.setRemotePath("cloud-training/run/model.om");
        task.setFileName("智慧工地（攀高）.om"); task.setFileSize(3L); task.setSha256("verified-sha"); task.setDownloadExpiresAt(100L);
        when(tasks.getByRequestIdCrossTenant("r1")).thenReturn(task);
        when(signatures.verify("r1", 100L, "signature")).thenReturn(true);
        doAnswer(call -> { assertEquals("tenant-a", TenantContextHolder.getTenantId()); return null; }).when(tasks).markDownloadStarted("r1");
        doAnswer(call -> {
            assertEquals("tenant-a", TenantContextHolder.getTenantId());
            ((java.io.OutputStream) call.getArgument(3)).write(new byte[]{1,2,3});
            return null;
        }).when(artifacts).streamForTenant(eq("tenant-a"), eq(task.getRemotePath()), eq("verified-sha"), any());
        doAnswer(call -> { assertEquals("tenant-a", TenantContextHolder.getTenantId()); return null; }).when(tasks).markDownloadCompleted("r1");

        TenantContextHolder.setTenantId("caller-tenant");
        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.download("r1", 100L, "signature", response);
        assertEquals("caller-tenant", TenantContextHolder.getTenantId());
        assertEquals(200, response.getStatus());
        assertEquals("attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(task.getFileName(), "UTF-8"), response.getHeader("Content-Disposition"));
        assertEquals("verified-sha", response.getHeader("X-Model-SHA256"));
        assertArrayEquals(new byte[]{1,2,3}, response.getContentAsByteArray());
        verify(tasks).markDownloadCompleted("r1");
    }

    @Test
    void modelDownloadFailureMarksUncertainUnderTaskTenantAndRestoresCallerContext() throws Exception {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDownloadSignatureService signatures = mock(ModelDownloadSignatureService.class);
        com.ruoyi.vlstream.test.vlstream.service.RemoteModelArtifactService artifacts = mock(com.ruoyi.vlstream.test.vlstream.service.RemoteModelArtifactService.class);
        VlsModelDispatchController controller = new VlsModelDispatchController();
        ReflectionTestUtils.setField(controller, "taskService", tasks);
        ReflectionTestUtils.setField(controller, "signatureService", signatures);
        ReflectionTestUtils.setField(controller, "artifactService", artifacts);
        ModelDispatchTask task = new ModelDispatchTask();
        task.setTenantId("tenant-a"); task.setRemotePath("cloud-training/run/model.om");
        task.setFileName("model.om"); task.setFileSize(3L); task.setSha256("verified-sha"); task.setDownloadExpiresAt(100L);
        when(tasks.getByRequestIdCrossTenant("r1")).thenReturn(task);
        when(signatures.verify("r1", 100L, "signature")).thenReturn(true);
        doThrow(new IOException("broken pipe")).when(artifacts).streamForTenant(eq("tenant-a"), eq(task.getRemotePath()), eq("verified-sha"), any());
        doAnswer(call -> { assertEquals("tenant-a", TenantContextHolder.getTenantId()); return null; }).when(tasks).markUncertain(eq("r1"), anyString());

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.download("r1", 100L, "signature", response);
        assertNull(TenantContextHolder.getTenantId());
        assertEquals(500, response.getStatus());
        verify(tasks).markUncertain(eq("r1"), anyString());
    }

    @Test
    void authenticatedTaskLookupRemainsTenantScoped() {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        VlsModelDispatchController controller = new VlsModelDispatchController();
        ReflectionTestUtils.setField(controller, "taskService", tasks);
        ModelDispatchTask task = new ModelDispatchTask();
        task.setRequestId("r1");
        when(tasks.getByRequestId("r1")).thenReturn(task);

        assertSame(task, controller.task("r1").getData());
        verify(tasks).getByRequestId("r1");
        verify(tasks, never()).getByRequestIdCrossTenant(any());
    }

    @Test
    void classDownloadUsesDurableSnapshotAndSeparateSignature() throws Exception {
        ModelDispatchTaskService tasks = mock(ModelDispatchTaskService.class);
        ModelDownloadSignatureService signatures = mock(ModelDownloadSignatureService.class);
        VlsModelDispatchController controller = new VlsModelDispatchController();
        ReflectionTestUtils.setField(controller, "taskService", tasks);
        ReflectionTestUtils.setField(controller, "signatureService", signatures);
        ModelDispatchTask task = new ModelDispatchTask();
        task.setDownloadExpiresAt(100L);
        task.setClassFileName("类别.yaml");
        task.setClassFileContent("nc: 1\r\nnames: ['安全绳']\r\n");
        task.setClassFileSha256("abc");
        when(tasks.getByRequestIdCrossTenant("r1")).thenReturn(task);
        when(signatures.verify("r1:classes", 100L, "class-signature")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.downloadClasses("r1", 100L, "class-signature", response);
        assertEquals(200, response.getStatus());
        assertArrayEquals(task.getClassFileContent().getBytes(StandardCharsets.UTF_8), response.getContentAsByteArray());
        assertEquals("abc", response.getHeader("X-Class-File-SHA256"));
        assertEquals("private, no-store", response.getHeader("Cache-Control"));
        verify(tasks).getByRequestIdCrossTenant("r1");
        verifyNoMoreInteractions(tasks);

        MockHttpServletResponse invalid = new MockHttpServletResponse();
        controller.downloadClasses("r1", 100L, "model-signature", invalid);
        assertEquals(403, invalid.getStatus());
        MockHttpServletResponse expired = new MockHttpServletResponse();
        controller.downloadClasses("r1", 101L, "class-signature", expired);
        assertEquals(403, expired.getStatus());
        task.setClassFileContent(null);
        MockHttpServletResponse legacy = new MockHttpServletResponse();
        controller.downloadClasses("r1", 100L, "class-signature", legacy);
        assertEquals(404, legacy.getStatus());
    }
}
