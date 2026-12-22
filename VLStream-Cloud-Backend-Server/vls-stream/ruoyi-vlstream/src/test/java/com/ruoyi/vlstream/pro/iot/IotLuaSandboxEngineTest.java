package com.ruoyi.vlstream.pro.iot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.codec.CodecExecutionResult;
import com.ruoyi.vlstream.pro.iot.codec.IotCodecDryRunController;
import com.ruoyi.vlstream.pro.iot.codec.IotLuaSandboxEngine;
import com.ruoyi.vlstream.pro.iot.codec.IotSandboxCodecRunner;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@Tag("dev")
class IotLuaSandboxEngineTest {

    private final IotSandboxCodecRunner runner = new IotSandboxCodecRunner(new IotSecurityGuard());

    @Test
    void backwardCompatibleTopLevelLua() {
        String lua = "-- legacy sensor\nlocal t = tonumber(string.sub(hex,1,4),16) / 10\nlocal h = bytes[3] * 2 - (1 + 1)\nreturn {temperature=t,humidity=h}";
        CodecExecutionResult res = runner.execute("SANDBOX_SCRIPT", lua, new byte[]{1, 2, 20});
        assertTrue(res.isSuccess(), res.getError());
        assertEquals(25.8, res.getParsedProperties().get("temperature"));
        assertEquals(38d, res.getParsedProperties().get("humidity"));
    }

    @Test
    void decodeSupportsSignedFloatByteOrdersBitOpsConditionsLoopsAndCrc16() {
        // bytes: [0x55, 0x00, 0xFF, 0xF6(-10 int16be), 0x02, 0x58(600 uint16be), 0x01, float32(1.5) in DCBA -> 0x00 0x00 0xC0 0x3F]
        // plus BADC test separately
        byte[] payload = new byte[]{
                0x55, 0x00,
                (byte) 0xFF, (byte) 0xF6, // -10
                0x02, 0x58,               // 600
                0x05,                     // bit0=1, bit2=1
                0x00, 0x00, (byte) 0xC0, 0x3F // 1.5f LE
        };
        int crc = crc16(payload);
        byte[] frame = Arrays.copyOf(payload, payload.length + 2);
        frame[payload.length] = (byte) (crc & 0xFF);
        frame[payload.length + 1] = (byte) ((crc >>> 8) & 0xFF);

        String lua = ""
                + "function decode(hex, text, bytes)\n"
                + "  if #bytes < 13 then error('帧长度不足') end\n"
                + "  if bytes[1] ~= 0x55 or bytes[2] ~= 0x00 then error('帧头不匹配') end\n"
                + "  local expected = bit.crc16(bytes, 1, #bytes - 2)\n"
                + "  local actual = bit.uint16le(bytes, #bytes - 1)\n"
                + "  assert(expected == actual, 'CRC16 校验失败')\n"
                + "  local temp = math.round(bit.int16be(bytes, 3) * 0.1, 1)\n"
                + "  local hum = bit.uint16be(bytes, 5) * 0.1\n"
                + "  local flags = bytes[7]\n"
                + "  local alarm = false\n"
                + "  if bit.getbit(flags, 0) == 1 and bit.band(flags, 4) ~= 0 then\n"
                + "    alarm = true\n"
                + "  elseif flags == 0 then\n"
                + "    alarm = false\n"
                + "  else\n"
                + "    alarm = false\n"
                + "  end\n"
                + "  local voltage = bit.float32le(bytes, 8)\n"
                + "  local sum = 0\n"
                + "  for i = 1, 3 do sum = sum + bytes[i] end\n"
                + "  return { temperature = temp, humidity = hum, alarm = alarm, voltage = voltage, headerSum = sum }\n"
                + "end\n";

        CodecExecutionResult res = runner.execute("SANDBOX_SCRIPT", lua, frame);
        assertTrue(res.isSuccess(), res.getError());
        assertEquals(-1.0, ((Number) res.getParsedProperties().get("temperature")).doubleValue(), 0.001);
        assertEquals(60.0, ((Number) res.getParsedProperties().get("humidity")).doubleValue(), 0.001);
        assertEquals(true, res.getParsedProperties().get("alarm"));
        assertEquals(1.5, ((Number) res.getParsedProperties().get("voltage")).doubleValue(), 0.001);
        assertEquals(0x55 + 0x00 + 0xFF, ((Number) res.getParsedProperties().get("headerSum")).intValue());

        // BADC & CDAB check for float 1.0f (BE = 3F 80 00 00)
        byte[] badcCdab = new byte[]{
                (byte) 0x80, 0x3F, 0x00, 0x00, // BADC
                0x00, 0x00, 0x3F, (byte) 0x80  // CDAB
        };
        String orderLua = "function decode(hex,text,bytes) return { a = bit.float32badc(bytes, 1), b = bit.float32cdab(bytes, 5) } end";
        CodecExecutionResult orderRes = runner.execute("SANDBOX_SCRIPT", orderLua, badcCdab);
        assertTrue(orderRes.isSuccess(), orderRes.getError());
        assertEquals(1.0, ((Number) orderRes.getParsedProperties().get("a")).doubleValue(), 0.001);
        assertEquals(1.0, ((Number) orderRes.getParsedProperties().get("b")).doubleValue(), 0.001);
    }

    @Test
    void decodeSupportsAsciiSplitAndJsonDecode() {
        String asciiLua = ""
                + "function decode(hex, text, bytes)\n"
                + "  local parts = string.split(string.trim(text), ',')\n"
                + "  return { head = parts[1], temperature = tonumber(parts[2]), humidity = tonumber(parts[3]) }\n"
                + "end";
        CodecExecutionResult asciiRes = runner.execute("SANDBOX_SCRIPT", asciiLua, null,
                "#AA,26.5,60\r\n".getBytes(StandardCharsets.US_ASCII), "#AA,26.5,60\r\n");
        assertTrue(asciiRes.isSuccess(), asciiRes.getError());
        assertEquals("#AA", asciiRes.getParsedProperties().get("head"));
        assertEquals(26.5, asciiRes.getParsedProperties().get("temperature"));
        assertEquals(60.0, asciiRes.getParsedProperties().get("humidity"));

        String jsonLua = ""
                + "function decode(hex, text, bytes)\n"
                + "  local data = json.decode(text)\n"
                + "  local out = {}\n"
                + "  for k, v in pairs(data.payload) do out[k] = v end\n"
                + "  return out\n"
                + "end";
        String jsonText = "{\"payload\":{\"temp\":28.4,\"ok\":true}}";
        CodecExecutionResult jsonRes = runner.execute("SANDBOX_SCRIPT", jsonLua, null,
                jsonText.getBytes(StandardCharsets.UTF_8), jsonText);
        assertTrue(jsonRes.isSuccess(), jsonRes.getError());
        assertEquals(28.4, jsonRes.getParsedProperties().get("temp"));
        assertEquals(true, jsonRes.getParsedProperties().get("ok"));
    }

    @Test
    void encodeHexAndJsonAndControllerDryRun() throws Exception {
        String encodeLua = ""
                + "function encode(command)\n"
                + "  local frame = { 0x55, 0x00 }\n"
                + "  local target = (command.params and command.params.target_temp) or 25\n"
                + "  table.append(frame, bit.packInt16be(math.round(target * 10, 0)))\n"
                + "  local crc = bit.crc16(frame)\n"
                + "  table.insert(frame, bit.band(crc, 0xFF))\n"
                + "  table.insert(frame, bit.band(bit.rshift(crc, 8), 0xFF))\n"
                + "  return { hex = bit.tohex(frame) }\n"
                + "end";
        Map<String, Object> cmd = new LinkedHashMap<String, Object>();
        cmd.put("action", "property.set");
        cmd.put("params", Collections.<String, Object>singletonMap("target_temp", 26.5));
        IotLuaSandboxEngine.EncodeResult encoded = IotLuaSandboxEngine.encode(encodeLua, cmd);
        // 55 00 01 09 + CRC16 LE
        assertEquals(6, encoded.getByteLength());
        assertTrue(encoded.getEncodedHex().startsWith("55000109"), encoded.getEncodedHex());

        IotProductService products = mock(IotProductService.class);
        IotCodecDryRunController controller = new IotCodecDryRunController(products, runner);
        String body = new ObjectMapper().writeValueAsString(new LinkedHashMap<String, Object>() {{
            put("codecType", "SANDBOX_SCRIPT");
            put("direction", "ENCODE");
            put("scriptContent", encodeLua);
            put("payloadFormat", "JSON");
            put("payload", "{\"action\":\"property.set\",\"params\":{\"target_temp\":26.5}}");
        }});
        IotCodecDryRunController.DryRunRequest req = new ObjectMapper().readValue(body, IotCodecDryRunController.DryRunRequest.class);
        TenantContextHolder.setTenantId("t1");
        try {
            CodecExecutionResult res = controller.dryRun("p1", req).getData();
            verify(products).requireOwnedProduct("p1", "t1");
            assertTrue(res.isSuccess(), res.getError());
            assertEquals(encoded.getEncodedHex(), res.getEncodedHex());
            assertEquals(6, res.getParsedProperties().get("byteLength"));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void infiniteLoopAndUnsafeApisAreBlockedQuickly() {
        long start = System.currentTimeMillis();
        CodecExecutionResult loop = runner.execute("SANDBOX_SCRIPT", "while true do local x = 1 end", new byte[0]);
        long elapsed = System.currentTimeMillis() - start;
        assertFalse(loop.isSuccess());
        assertTrue(loop.getError().contains("死循环") || loop.getError().contains("步数"), loop.getError());
        assertTrue(elapsed < 1000, "Expected fast termination, took " + elapsed + "ms");

        for (String bad : Arrays.asList("os.execute('ls')", "io.open('/etc/passwd')", "require('socket')", "driver.dll")) {
            assertFalse(runner.execute("SANDBOX_SCRIPT", bad, new byte[0]).isSuccess(), bad);
        }

        CodecExecutionResult neErr = runner.execute("SANDBOX_SCRIPT", "function decode(h,t,b) if 1 != 2 then return {a=1} end end", new byte[0]);
        assertFalse(neErr.isSuccess());
        assertTrue(neErr.getError().contains("~="), neErr.getError());
    }

    private static int crc16(byte[] data) {
        int crc = 0xFFFF;
        for (byte value : data) {
            crc ^= value & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 1) == 1 ? (crc >>> 1) ^ 0xA001 : crc >>> 1;
            }
        }
        return crc & 0xFFFF;
    }
}
