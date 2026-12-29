package com.ruoyi.vlstream.test.vlstream.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class LocalAutoLabelClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parsesThousandScaleAndUnitScaleBoxesWithCaseInsensitiveCanonicalLabels() {
        LocalAutoLabelClient client = new LocalAutoLabelClient(new LocalAutoLabelProperties(), objectMapper);
        String raw = "[{\"label\":\"HELMET\",\"confidence\":0.92,\"bbox\":[100,200,500,600]},"
                + "{\"label\":\"person\",\"confidence\":0.81,\"bbox\":[0.1,0.2,0.7,0.9]},"
                + "{\"label\":\"unknown\",\"confidence\":0.99,\"bbox\":[100,100,200,200]}]";

        List<Map<String, Object>> boxes = client.parseVlmBoxes(raw, Arrays.asList("Helmet", "Person"));

        assertEquals(2, boxes.size());
        assertEquals("Helmet", boxes.get(0).get("label"));
        assertEquals(0.1, (Double) boxes.get(0).get("x"), 1e-6);
        assertEquals(0.2, (Double) boxes.get(0).get("y"), 1e-6);
        assertEquals(0.4, (Double) boxes.get(0).get("width"), 1e-6);
        assertEquals(0.4, (Double) boxes.get(0).get("height"), 1e-6);

        assertEquals("Person", boxes.get(1).get("label"));
        assertEquals(0.1, (Double) boxes.get(1).get("x"), 1e-6);
        assertEquals(0.2, (Double) boxes.get(1).get("y"), 1e-6);
        assertEquals(0.6, (Double) boxes.get(1).get("width"), 1e-6);
        assertEquals(0.7, (Double) boxes.get(1).get("height"), 1e-6);
    }

    @Test
    void parsesMarkdownFencedJsonArrayIgnoringSurroundingProseBrackets() {
        LocalAutoLabelClient client = new LocalAutoLabelClient(new LocalAutoLabelProperties(), objectMapper);
        String raw = "检测结果 [草稿]：\n```json\n"
                + "[{\"label\":\"safety vest\",\"confidence\":0.85,\"bbox\":[0.25,0.25,0.75,0.75]}]\n"
                + "```\n[完成]";

        List<Map<String, Object>> boxes = client.parseVlmBoxes(raw, Collections.singletonList("Safety Vest"));

        assertEquals(1, boxes.size());
        assertEquals("Safety Vest", boxes.get(0).get("label"));
        assertEquals(0.25, (Double) boxes.get(0).get("x"), 1e-6);
        assertEquals(0.5, (Double) boxes.get(0).get("width"), 1e-6);
    }

    @Test
    void skipsNonNumericOrDegenerateBoxesAndReturnsEmptyForInvalidJson() {
        LocalAutoLabelClient client = new LocalAutoLabelClient(new LocalAutoLabelProperties(), objectMapper);
        String raw = "[{\"label\":\"Person\",\"confidence\":0.9,\"bbox\":[\"x\",0,100,100]},"
                + "{\"label\":\"Person\",\"confidence\":0.9,\"bbox\":[true,false,1,1]},"
                + "{\"label\":\"Person\",\"confidence\":0.9,\"bbox\":[500,500,500,600]}]";

        assertTrue(client.parseVlmBoxes(raw, Collections.singletonList("Person")).isEmpty());
        assertTrue(client.parseVlmBoxes("not json", Collections.singletonList("Person")).isEmpty());

        String multiFence = "```text\n初步分析\n```\n```json\n"
                + "[{\"label\":\"helmet\",\"confidence\":\"bad\",\"bbox\":[0.1,0.2,0.6,0.7]}]\n```";
        List<Map<String, Object>> parsed = client.parseVlmBoxes(multiFence, Collections.singletonList("Helmet"));
        assertEquals(1, parsed.size());
        assertEquals("Helmet", parsed.get(0).get("label"));
        assertEquals(0.6, (Double) parsed.get(0).get("confidence"), 1e-6);
    }

    @Test
    void sendsMaxTokens4096ToLocalVlmEndpoint() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<JsonNode> sent = new AtomicReference<JsonNode>();
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] req = org.apache.commons.io.IOUtils.toByteArray(exchange.getRequestBody());
            sent.set(objectMapper.readTree(req));
            String reply = "{\"choices\":[{\"message\":{\"content\":\"```json\\n[{\\\"label\\\":\\\"Helmet\\\",\\\"confidence\\\":0.95,\\\"bbox\\\":[0.1,0.2,0.5,0.6]}]\\n```\"}}]}";
            byte[] resp = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.start();
        try {
            LocalAutoLabelProperties props = new LocalAutoLabelProperties();
            props.setVlmBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            props.setVlmModel("test-vlm");
            LocalAutoLabelClient client = new LocalAutoLabelClient(props, objectMapper);

            List<Map<String, Object>> result = client.predictWithLocalVlm(
                    new byte[]{1, 2, 3}, "image/jpeg", Collections.singletonList("Helmet"), null, 0.75, 0.25);

            assertEquals(4096, sent.get().path("max_tokens").asInt());
            assertEquals("test-vlm", sent.get().path("model").asText());
            assertEquals(1, result.size());
            assertEquals("AUTO_ACCEPT", result.get(0).get("route"));
        } finally {
            server.stop(0);
        }
    }
}
