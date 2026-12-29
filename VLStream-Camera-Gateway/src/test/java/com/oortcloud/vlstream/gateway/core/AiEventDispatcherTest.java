package com.oortcloud.vlstream.gateway.core;

import com.oortcloud.vlstream.gateway.config.CameraGatewayProperties;
import com.oortcloud.vlstream.gateway.sink.AiEventSink;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AiEventDispatcherTest {
    @Test
    void quarantinesBadRecordsAndPreservesRetryableRemainder(@TempDir Path dir) throws Exception {
        Path spool = dir.resolve("spool-test.jsonl");
        String retry = "{\"eventId\":\"retry\"}";
        Files.writeString(spool, "bad-json\n{\"eventId\":\"invalid\"}\n{\"eventId\":\"good\"}\n" + retry);
        CameraGatewayProperties config = new CameraGatewayProperties();
        config.getSink().setSpoolDir(dir.toString());
        CountDownLatch attempted = new CountDownLatch(1);
        AiEventDispatcher dispatcher = new AiEventDispatcher(config, event -> {
            if ("invalid".equals(event.getEventId())) throw new AiEventSink.InvalidEventException("invalid");
            if ("retry".equals(event.getEventId())) {
                attempted.countDown();
                throw new IOException("temporary");
            }
            return new AiEventSink.SendResult(true, "CREATED", "");
        }, new ObjectMapper());
        dispatcher.init();
        try {
            assertTrue(attempted.await(5, TimeUnit.SECONDS));
            synchronized (dispatcher) {
                assertEquals(2L, dispatcher.status().get("deadLettered"));
                assertEquals(1L, dispatcher.status().get("sent"));
                assertEquals(java.util.List.of(retry), Files.readAllLines(spool));
            }
        } finally {
            dispatcher.shutdown();
        }
    }
}
