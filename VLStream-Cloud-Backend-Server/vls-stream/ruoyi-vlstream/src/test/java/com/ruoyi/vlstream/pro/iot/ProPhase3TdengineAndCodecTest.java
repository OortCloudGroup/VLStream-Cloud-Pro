package com.ruoyi.vlstream.pro.iot;

import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.service.IotProductService;
import com.ruoyi.vlstream.pro.iot.codec.*;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import com.ruoyi.vlstream.pro.iot.store.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.mockito.InOrder;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ProPhase3TdengineAndCodecTest {
    private final IotSandboxCodecRunner runner = new IotSandboxCodecRunner(new IotSecurityGuard());
    private final List<String> statements = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger status = new AtomicInteger(200), code = new AtomicInteger();
    private HttpServer server;
    private TDengineIotTelemetryStoreImpl td;

    private void start() throws IOException {
        List<List<Object>> telemetry = new ArrayList<>();
        Pattern insert = Pattern.compile(".*telemetry_data TAGS \\(.*'temp'\\) VALUES \\((\\d+),([0-9.]+),NULL,'(.*)'\\)");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/rest/sql", exchange -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(exchange.getRequestBody(),StandardCharsets.UTF_8))) {
                if (!"POST".equals(exchange.getRequestMethod()) || !"Basic dTpw".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    || !"text/plain; charset=UTF-8".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
                    exchange.sendResponseHeaders(401,-1); return;
                }
                String sql = reader.readLine(); statements.add(sql);
                Matcher match = insert.matcher(sql);
                List<?> data = Collections.emptyList();
                if (match.matches()) {
                    long timestamp = Long.parseLong(match.group(1));
                    Object time = telemetry.isEmpty() ? timestamp : Instant.ofEpochMilli(timestamp).atOffset(java.time.ZoneOffset.ofHours(8)).toString();
                    telemetry.add(0,Arrays.asList(time,"dev","temp",Double.valueOf(match.group(2)),null,match.group(3)));
                } else if (sql.startsWith("SELECT") && sql.contains("FROM iot.telemetry_data")) data = telemetry;
                else if (sql.equals("SELECT SERVER_VERSION()")) data = Collections.singletonList(Collections.singletonList("3.mock"));
                Map<String,Object> body = new LinkedHashMap<>(); body.put("code",code.get()); body.put("rows",data.size()); body.put("column_meta",Collections.emptyList()); body.put("data",data);
                byte[] bytes = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(body);
                exchange.sendResponseHeaders(status.get(),bytes.length); exchange.getResponseBody().write(bytes);
            } finally { exchange.close(); }
        });
        server.start(); td = new TDengineIotTelemetryStoreImpl("http://127.0.0.1:"+server.getAddress().getPort()+"/rest/sql","u","p","iot",90,3000,5000);
    }
    @AfterEach void stop() { if (server != null) server.stop(0); }

    @Test void restRoundTripAndSql() throws Exception {
        start(); assertTrue(statements.isEmpty());
        Instant first = Instant.parse("2026-01-02T03:04:05.123Z"), second = first.plusMillis(1);
        td.writeTelemetry("tn","dev","p",Collections.singletonMap("temp",21),first);
        td.writeTelemetry("tn","dev","p",Collections.singletonMap("temp",22),second);
        td.writeEvent("tn","dev","p","alarm",Collections.emptyMap(),first);
        td.writeTelemetry("tn","d'\\;","p",Collections.singletonMap("title","a'\\b\r\n\0"),first);
        assertEquals("CREATE DATABASE IF NOT EXISTS iot KEEP 90",statements.get(0));
        assertTrue(statements.get(1).contains("iot.telemetry_data")); assertTrue(statements.get(2).contains("iot.device_event_log"));
        assertTrue(statements.get(3).startsWith("INSERT INTO iot.t_069b07f36b4739be894bdd7cc26940a5 "));
        assertTrue(statements.get(4).startsWith("INSERT INTO iot.t_069b07f36b4739be894bdd7cc26940a5 "));
        assertTrue(statements.get(5).startsWith("INSERT INTO iot.e_97adc0007274fb42ec3e72b1dff7d234 "));
        String escaped = statements.get(6); assertTrue(escaped.contains("'d\\'\\\\;'")); assertTrue(escaped.contains("'a\\'\\\\b'"));
        assertTrue(escaped.matches("INSERT INTO iot\\.t_[a-f0-9]{32} USING .*"));
        List<TelemetryPoint> points = td.querySeries("tn","dev","temp",first,second,2000);
        assertEquals(2,points.size()); assertEquals(Date.from(first),points.get(0).getReportedAt()); assertEquals(Date.from(second),points.get(1).getReportedAt());
        assertNull(points.get(0).getValueStr()); assertEquals(21d,points.get(0).getValueNum().doubleValue());
        assertTrue(statements.get(7).contains("tenant_id='tn' AND device_id='dev' AND identifier='temp' AND ts >= " + first.toEpochMilli() + " AND ts <= " + second.toEpochMilli() + " ORDER BY ts DESC LIMIT 1000"));
        assertEquals(Collections.singletonList(points.get(1)),td.queryLatest("tn","dev",1));
        assertEquals("3.mock",td.pingVersion()); assertEquals(3,statements.stream().filter(sql -> sql.startsWith("CREATE")).count());
    }

    @Test void errorsAndBootstrapRetry() throws Exception {
        assertThrows(IllegalArgumentException.class,() -> new TDengineIotTelemetryStoreImpl("","","","bad;sql",90,1,1));
        start(); status.set(503); assertTrue(assertThrows(IllegalStateException.class,td::pingVersion).getMessage().contains("503"));
        status.set(200); code.set(17); assertTrue(assertThrows(IllegalStateException.class,td::pingVersion).getMessage().contains("17"));
        code.set(0); assertEquals("3.mock",td.pingVersion()); assertEquals(3,Collections.frequency(statements,"CREATE DATABASE IF NOT EXISTS iot KEEP 90"));
    }

    @Test void dualWritesInOrderThenFallsBackOnFailureOrMissingHistory() {
        MysqlIotTelemetryStoreImpl mysql = mock(MysqlIotTelemetryStoreImpl.class); td = mock(TDengineIotTelemetryStoreImpl.class);
        when(td.isConfigured()).thenReturn(true); when(td.pingVersion()).thenReturn("3.0");
        DelegatingIotTelemetryStore store = new DelegatingIotTelemetryStore(mysql,td,"dual");
        Map<String,Object> values = Collections.singletonMap("temp",20); Instant time = Instant.EPOCH;
        store.writeTelemetry("t","d","p",values,time); InOrder order = inOrder(mysql,td);
        order.verify(mysql).writeTelemetry("t","d","p",values,time); order.verify(td).writeTelemetry("t","d","p",values,time);
        doThrow(new IllegalStateException("offline")).when(td).writeEvent("t","d","p","alarm",values,time);
        store.writeEvent("t","d","p","alarm",values,time); verify(mysql,times(1)).writeEvent("t","d","p","alarm",values,time);
        assertEquals("offline",store.getStoreStatus().get("lastError"));
        List<TelemetryPoint> history = Collections.singletonList(new TelemetryPoint()); when(mysql.queryLatest("t","d",5)).thenReturn(history);
        assertSame(history,store.queryLatest("t","d",5)); assertEquals(true,store.getStoreStatus().get("fallbackActive"));
        when(td.querySeries("t","d","k",null,null,5)).thenThrow(new IllegalStateException("offline")); when(mysql.querySeries("t","d","k",null,null,5)).thenReturn(history);
        assertSame(history,store.querySeries("t","d","k",null,null,5));
        when(td.queryLatest("t","d",5)).thenReturn(history); assertSame(history,store.queryLatest("t","d",5));
        verify(mysql,times(1)).queryLatest("t","d",5); assertEquals(false,store.getStoreStatus().get("fallbackActive"));
    }

    @Test void mysqlOnlyAndTdengineFallback() {
        MysqlIotTelemetryStoreImpl mysql = mock(MysqlIotTelemetryStoreImpl.class); td = mock(TDengineIotTelemetryStoreImpl.class);
        new DelegatingIotTelemetryStore(mysql,td,"mysql").queryLatest("t","d",1); verifyNoInteractions(td);
        doThrow(new IllegalStateException("offline")).when(td).writeEvent("t","d","p","e",null,null);
        DelegatingIotTelemetryStore store = new DelegatingIotTelemetryStore(mysql,td,"tdengine"); store.writeEvent("t","d","p","e",null,null);
        verify(mysql).writeEvent("t","d","p","e",null,null); assertEquals(true,store.getStoreStatus().get("fallbackActive"));
    }

    private Map<String,Object> success(CodecExecutionResult result) { assertTrue(result.isSuccess(),result.getError()); return result.getParsedProperties(); }
    @Test void masterGoHexModbusFrame() {
        byte[] bytes = {0x55,0,0,25,0,60,(byte)0xdd,(byte)0xc8};
        String rule = "[HE:55 00] [DE[2]|AB] [DE[2]|AB] [CRC16]";
        CodecExecutionResult result = runner.execute("PROTO_TAG",rule,"{\"field0\":{\"identifier\":\"temperature\",\"scale\":0.1},\"field1\":\"humidity\"}",bytes,null);
        assertEquals(2.5,((Number)success(result).get("temperature")).doubleValue()); assertEquals(60,((Number)result.getParsedProperties().get("humidity")).intValue());
        assertEquals(4,result.getMatchedTokens().size()); assertEquals("55000019003CDDC8",result.getRawHex()); bytes[3]++;
        assertEquals("CRC16 校验失败",runner.execute("TAG_RULE",rule,bytes).getError());
    }
    @Test void delimitedAndBinaryTags() {
        Map<String,Object> fields = success(runner.execute("TAG_RULE","[H:#AA] [S:,] [D?] [TE:0D0A]",null,"#AA,26.5,60\r\n"));
        assertEquals(26.5,((Number)fields.get("field0")).doubleValue()); assertEquals(60,((Number)fields.get("field1")).intValue());
        assertEquals("abc",success(runner.execute("TAG_RULE","[S?][STR?][T:!]",null,";abc!")).get("field0"));
        assertTrue(success(runner.execute("TAG_RULE","[GPS]",null,"1.5,2.5")).get("field0") instanceof Map);
        byte[] bytes = {0,44,(byte)255,2,1,0,0,(byte)128,63};
        fields = success(runner.execute("TAG_RULE","[SN[1]][SE:2C][D[1]][DEC[2]|BA][DSF[4]|DCBA]",bytes));
        assertEquals(-1,((Number)fields.get("field0")).intValue()); assertEquals(258,((Number)fields.get("field1")).intValue()); assertEquals(1f,fields.get("field2"));
        byte[] crc8 = "123456789\u00f4".getBytes(StandardCharsets.ISO_8859_1);
        success(runner.execute("TAG_RULE","[STR?][CRC8]",crc8)); crc8[9]=0; assertFalse(runner.execute("TAG_RULE","[STR?][CRC8]",crc8).isSuccess());
    }
    @Test void jsonPathsAndLua() {
        String json = "{\"payload\":{\"temp\":26,\"ok\":true}}";
        Map<String,Object> values = success(runner.execute("JSONPATH","{\"t\":\"$.payload.temp\",\"on\":\"payload.ok\"}",json.getBytes(StandardCharsets.UTF_8)));
        assertEquals(26,values.get("t")); assertEquals(true,values.get("on"));
        String lua = "-- sensor\nlocal t = tonumber(string.sub(hex,1,4),16) / 10\nlocal h = bytes[3] * 2 - (1 + 1)\nreturn {temperature=t,humidity=h}";
        values = success(runner.execute("SANDBOX_SCRIPT",lua,new byte[]{1,2,20})); assertEquals(25.8,values.get("temperature")); assertEquals(38d,values.get("humidity"));
    }
    @Test void controllerAcceptsEditorPayloadOnlyForOwnedProduct() throws Exception {
        IotProductService products = mock(IotProductService.class);
        IotCodecDryRunController controller = new IotCodecDryRunController(products,runner);
        String body = "{\"codecType\":\"TAG_RULE\",\"scriptContent\":\"[D[1]]\",\"payloadFormat\":\"HEX\",\"payload\":\"2a\"}";
        IotCodecDryRunController.DryRunRequest request = new com.fasterxml.jackson.databind.ObjectMapper().readValue(body,IotCodecDryRunController.DryRunRequest.class);
        TenantContextHolder.setTenantId("trusted");
        try {
            assertEquals(42,((Number)success(controller.dryRun("owned",request).getData()).get("field0")).intValue());
            verify(products).requireOwnedProduct("owned","trusted");
            when(products.requireOwnedProduct("other","trusted")).thenThrow(new IllegalStateException("not owned"));
            request.setInput("invalid hex");
            assertEquals("not owned",assertThrows(IllegalStateException.class,() -> controller.dryRun("other",request)).getMessage());
        } finally { TenantContextHolder.clear(); }
    }
    @Test void validJavascript() {
        Map<String,Object> values = success(runner.execute("SANDBOX_SCRIPT","function decode(hex,text,bytes){return {value:bytes[0],hex:hex,text:text};}",new byte[]{(byte)255},"hello"));
        assertEquals(255,values.get("value")); assertEquals("FF",values.get("hex")); assertEquals("hello",values.get("text"));
        assertEquals(3,success(runner.execute("SANDBOX_SCRIPT","({value:1+2})",new byte[0])).get("value"));
    }
    @Test void forbiddenApisAndNativeDefinitions() {
        for (String source : Arrays.asList("Java.type('java.lang.Runtime')","java.lang.System.currentTimeMillis()","os.execute('x')","require('io')","driver.so","driver.dll"))
            assertFalse(runner.execute("SANDBOX_SCRIPT",source,new byte[0]).isSuccess(),source);
        for (String type : Arrays.asList("SO","NATIVE_DLL")) assertFalse(runner.execute(type,"",new byte[0]).isSuccess());
        for (String ext : Arrays.asList("dll", "SO", "dylib", "EXE")) {
            String mapping = "{\"field0\":\"driver." + ext + "\"}";
            assertFalse(runner.execute("TAG_RULE", "[D[1]]", mapping, new byte[]{1}, null).isSuccess());
        }
    }
    @Test void infiniteJavascriptIsTerminated() {
        CodecExecutionResult result = runner.execute("SANDBOX_SCRIPT","while(true){}",new byte[0]);
        assertFalse(result.isSuccess()); assertTrue(result.getError().contains("500ms"),result.getError());
        assertTrue(result.getElapsedMs() < 2500,"Includes child JVM cold start: " + result.getElapsedMs());
        assertEquals(1,success(runner.execute("SANDBOX_SCRIPT","({ok:1})",new byte[0])).get("ok"));
    }
}
