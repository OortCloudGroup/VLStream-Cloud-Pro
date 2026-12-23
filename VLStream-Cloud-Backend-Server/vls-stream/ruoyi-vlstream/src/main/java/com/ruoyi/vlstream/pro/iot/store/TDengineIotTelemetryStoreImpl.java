package com.ruoyi.vlstream.pro.iot.store;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;

@Service("tdengineIotTelemetryStore")
public class TDengineIotTelemetryStoreImpl implements IotTelemetryStore {
    private final String url, database, authorization;
    private final int retentionDays, connectTimeout, readTimeout;
    private volatile boolean ready;

    public TDengineIotTelemetryStoreImpl(@Value("${vlstream.iot.tdengine.url:}") String url,
            @Value("${vlstream.iot.tdengine.username:root}") String username,
            @Value("${vlstream.iot.tdengine.password:taosdata}") String password,
            @Value("${vlstream.iot.tdengine.database:vlstream_pro_iot}") String database,
            @Value("${vlstream.iot.tdengine.retention-days:90}") int retentionDays,
            @Value("${vlstream.iot.tdengine.connect-timeout-ms:3000}") int connectTimeout,
            @Value("${vlstream.iot.tdengine.read-timeout-ms:5000}") int readTimeout) {
        if (database == null || !database.matches("[a-zA-Z0-9_]+") || retentionDays < 1 || connectTimeout < 1 || readTimeout < 1) {
            throw new IllegalArgumentException("Invalid TDengine database, retention or timeout");
        }
        this.database = database;
        this.url = StringUtils.trimToEmpty(url);
        this.retentionDays = retentionDays;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.authorization = "Basic " + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    public boolean isConfigured() { return !url.isEmpty(); }
    public String getDatabase() { return database; }

    private void bootstrap() {
        if (ready) return;
        synchronized (this) {
            if (ready) return;
            sql("CREATE DATABASE IF NOT EXISTS " + database + " KEEP " + retentionDays);
            sql("CREATE STABLE IF NOT EXISTS " + database + ".telemetry_data (ts TIMESTAMP, val_num DOUBLE, val_str NCHAR(256), payload_json NCHAR(2048)) TAGS (tenant_id NCHAR(64), product_id NCHAR(64), device_id NCHAR(64), identifier NCHAR(64))");
            sql("CREATE STABLE IF NOT EXISTS " + database + ".device_event_log (ts TIMESTAMP, event_identifier NCHAR(64), payload_json NCHAR(2048)) TAGS (tenant_id NCHAR(64), product_id NCHAR(64), device_id NCHAR(64))");
            ready = true;
        }
    }

    private JSONObject sql(String statement) {
        if (!isConfigured()) throw new IllegalStateException("TDengine URL not configured");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(connectTimeout);
            connection.setReadTimeout(readTimeout);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Authorization", authorization);
            connection.setRequestProperty("Content-Type", "text/plain; charset=UTF-8");
            byte[] request = statement.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(request.length);
            try (OutputStream out = connection.getOutputStream()) { out.write(request); }
            int status = connection.getResponseCode();
            if (status / 100 != 2) throw new IllegalStateException("TDengine HTTP " + status);
            try (InputStream stream = connection.getInputStream(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[8192];
                int count;
                while ((count = stream.read(chunk)) != -1) {
                    if (buffer.size() + count > 24 * 1024 * 1024) throw new IllegalStateException("TDengine response too large");
                    buffer.write(chunk, 0, count);
                }
                JSONObject result = JSONUtil.parseObj(buffer.toString("UTF-8"), cn.hutool.json.JSONConfig.create().setIgnoreNullValue(false));
                Integer code = result.getInt("code");
                if (!Integer.valueOf(0).equals(code)) throw new IllegalStateException("TDengine SQL error code: " + code);
                return result;
            }
        } catch (IllegalStateException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalStateException("TDengine REST request failed: " + failure.getClass().getSimpleName(), failure); }
        finally { if (connection != null) connection.disconnect(); }
    }

    private JSONArray rows(String statement) {
        JSONArray data = sql(statement).getJSONArray("data");
        if (data == null) throw new IllegalStateException("TDengine SELECT returned no data array");
        return data;
    }

    public String pingVersion() {
        bootstrap();
        JSONArray data = rows("SELECT SERVER_VERSION()");
        if (data.isEmpty() || data.getJSONArray(0).isEmpty() || StringUtils.isBlank(data.getJSONArray(0).getStr(0)))
            throw new IllegalStateException("TDengine returned no version");
        return data.getJSONArray(0).getStr(0);
    }

    private static String literal(String value, int size) {
        if (value == null) return "NULL";
        String text = value.replace("\r", "").replace("\n", "").replace("\0", "");
        if (text.codePointCount(0, text.length()) > size) text = text.substring(0, text.offsetByCodePoints(0, size));
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static String tag(String value) {
        String text = StringUtils.defaultString(value);
        if (text.codePointCount(0, text.length()) > 64 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0 || text.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Invalid TDengine tag");
        return literal(text, 64);
    }

    private static String identity(String value) {
        if (value.contains("|")) throw new IllegalArgumentException("Ambiguous TDengine tag separator");
        return tag(value);
    }

    private static String hash(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(32);
            for (int index = 0; index < 16; index++) name.append(String.format(Locale.ROOT, "%02x", digest[index]));
            return name.toString();
        } catch (NoSuchAlgorithmException unexpected) { throw new IllegalStateException(unexpected); }
    }

    @Override
    public void writeTelemetry(String tenantId, String deviceId, String productId, Map<String,Object> values, Instant reportedAt) {
        if (StringUtils.isAnyBlank(tenantId, deviceId) || values == null || values.isEmpty()) return;
        String tags = identity(tenantId) + "," + tag(productId) + "," + identity(deviceId);
        long timestamp = reportedAt == null ? System.currentTimeMillis() : reportedAt.toEpochMilli();
        bootstrap();
        for (Map.Entry<String,Object> entry : values.entrySet()) {
            String key = entry.getKey();
            if (StringUtils.isBlank(key)) continue;
            Object value = entry.getValue();
            Double number = null;
            String text = null;
            if (value instanceof Boolean) { number = (Boolean) value ? 1d : 0d; text = value.toString(); }
            else if (value instanceof Number) number = ((Number) value).doubleValue();
            else if (value != null) text = value instanceof String ? (String) value : JSONUtil.toJsonStr(value);
            sql("INSERT INTO " + database + ".t_" + hash(tenantId + "|" + deviceId + "|" + key) + " USING " + database
                + ".telemetry_data TAGS (" + tags + "," + tag(key) + ") VALUES (" + timestamp + ","
                + (number != null && Double.isFinite(number) ? number.toString() : "NULL") + "," + literal(text, 256) + ","
                + literal(JSONUtil.toJsonStr(Collections.singletonMap(key, value)), 2048) + ")");
        }
    }

    @Override
    public void writeEvent(String tenantId, String deviceId, String productId, String identifier, Map<String,Object> payload, Instant reportedAt) {
        if (StringUtils.isAnyBlank(tenantId, deviceId, identifier)) return;
        String tags = identity(tenantId) + "," + tag(productId) + "," + identity(deviceId);
        bootstrap();
        sql("INSERT INTO " + database + ".e_" + hash(tenantId + "|" + deviceId) + " USING " + database
            + ".device_event_log TAGS (" + tags + ") VALUES (" + (reportedAt == null ? System.currentTimeMillis() : reportedAt.toEpochMilli())
            + "," + tag(identifier) + "," + literal(payload == null ? "{}" : JSONUtil.toJsonStr(payload), 2048) + ")");
    }

    private List<TelemetryPoint> select(String tenant, String device, String identifier, Instant from, Instant to, int limit, boolean events) {
        String filter = " WHERE tenant_id=" + identity(tenant) + " AND device_id=" + identity(device);
        if (identifier != null) filter += (events ? " AND event_identifier=" : " AND identifier=") + tag(identifier);
        if (from != null) filter += " AND ts >= " + from.toEpochMilli();
        if (to != null) filter += " AND ts <= " + to.toEpochMilli();
        bootstrap();
        String columns = events ? "ts,device_id,event_identifier,payload_json" : "ts,device_id,identifier,val_num,val_str,payload_json";
        JSONArray data = rows("SELECT " + columns + " FROM " + database + (events ? ".device_event_log" : ".telemetry_data")
            + filter + " ORDER BY ts DESC LIMIT " + limit);
        List<TelemetryPoint> points = new ArrayList<>();
        for (int index = 0; index < data.size(); index++) {
            JSONArray row = data.getJSONArray(index);
            Object time = row.get(0);
            Date timestamp = time instanceof Number ? new Date(((Number)time).longValue()) : Date.from(java.time.OffsetDateTime.parse(time.toString()).toInstant());
            String key = row.getStr(2);
            points.add(new TelemetryPoint(row.getStr(1), events ? "event:" + key : key,
                events || JSONUtil.isNull(row.get(3)) ? null : row.getDouble(3), events ? key : string(row,4), string(row,events ? 3 : 5), timestamp));
        }
        return points;
    }

    private static String string(JSONArray row, int index) { return JSONUtil.isNull(row.get(index)) ? null : row.getStr(index); }

    @Override
    public List<TelemetryPoint> querySeries(String tenant, String device, String identifier, Instant from, Instant to, int limit) {
        if (StringUtils.isAnyBlank(tenant, device, identifier)) return Collections.emptyList();
        boolean events = identifier.startsWith("event:");
        List<TelemetryPoint> points = select(tenant, device, events ? identifier.substring(6) : identifier, from, to,
            Math.min(limit <= 0 ? 200 : limit, 1000), events);
        Collections.reverse(points);
        return points;
    }

    @Override
    public List<TelemetryPoint> queryLatest(String tenant, String device, int limit) {
        if (StringUtils.isAnyBlank(tenant, device)) return Collections.emptyList();
        int count = Math.min(limit <= 0 ? 50 : limit, 1000);
        List<TelemetryPoint> points = select(tenant, device, null, null, null, count, false);
        points.addAll(select(tenant, device, null, null, null, count, true));
        points.sort(Comparator.comparing(TelemetryPoint::getReportedAt).reversed());
        return points.subList(0, Math.min(points.size(), count));
    }

    @Override
    public void deleteDeviceHistory(String tenant, String device) {
        if (!isConfigured() || StringUtils.isAnyBlank(tenant, device)) return;
        try {
            bootstrap();
            sql("DROP TABLE IF EXISTS " + database + ".e_" + hash(tenant + "|" + device));
            JSONArray tables = rows("SELECT tbname FROM " + database + ".telemetry_data WHERE tenant_id=" + identity(tenant) + " AND device_id=" + identity(device) + " GROUP BY tbname");
            for (int index = 0; index < tables.size(); index++) {
                String tb = tables.getJSONArray(index).getStr(0);
                if (StringUtils.isNotBlank(tb) && tb.matches("[a-zA-Z0-9_]+")) {
                    sql("DROP TABLE IF EXISTS " + database + "." + tb);
                }
            }
        } catch (RuntimeException ignored) {
            // Best-effort cleanup so device deletion succeeds when TDengine is unreachable.
        }
    }
}
