package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Asynchronous external database sink supporting MySQL, PostgreSQL, SQL Server, and Oracle
 * using server-constructed JDBC URLs and strictly parameterized INSERT statements.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotExternalDbDispatcher {

    public static final String ROUTE_TYPE = "EXTERNAL_DB";
    private static final Set<String> SUPPORTED_TYPES = new HashSet<String>(
            Arrays.asList("MYSQL", "POSTGRESQL", "SQLSERVER", "ORACLE")
    );
    private static final Pattern SAFE_DB_NAME = Pattern.compile("^[A-Za-z0-9_.-]{1,128}$");

    @FunctionalInterface
    public interface ConnectionOpener {
        Connection open(String jdbcUrl, String username, String password) throws Exception;
    }

    private final IotRouteRuleMapper routeRuleMapper;
    private final IotSecurityGuard securityGuard;
    private final IotRouteSecretCipher secretCipher;
    private ConnectionOpener connectionOpener = DriverManager::getConnection;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private IotRouteDeliveryLogService deliveryLogService;

    void setDeliveryLogService(IotRouteDeliveryLogService deliveryLogService) {
        this.deliveryLogService = deliveryLogService;
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "vls-iot-extdb");
        thread.setDaemon(true);
        return thread;
    });

    public void setConnectionOpener(ConnectionOpener opener) {
        this.connectionOpener = opener == null ? DriverManager::getConnection : opener;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public void validateConfig(JSONObject cfg) {
        if (cfg == null) {
            throw new ServiceException("外部数据库配置不能为空", 400);
        }
        if (StringUtils.isNotBlank(cfg.getStr("jdbcUrl"))) {
            throw new ServiceException("安全策略禁止直接填写原始 JDBC URL，请使用主机/端口/库名表单配置", 400);
        }
        String dbType = normalizeDbType(cfg.getStr("dbType"));
        String host = StringUtils.trimToEmpty(cfg.getStr("host"));
        int port = resolvePort(cfg, dbType);
        String database = StringUtils.trimToEmpty(cfg.getStr("database"));
        if (!SAFE_DB_NAME.matcher(database).matches()) {
            throw new ServiceException("数据库名/服务名仅允许字母、数字、点、短横线与下划线", 400);
        }
        String tableName = securityGuard.validateTableIdentifier(cfg.getStr("tableName"));
        if (StringUtils.isBlank(cfg.getStr("username")) || cfg.getStr("username").trim().length() > 128) {
            throw new ServiceException("数据库用户名不能为空且不能超过 128 个字符", 400);
        }

        securityGuard.validateInfraEndpoint(host, port, "外部数据库");
        securityGuard.validateExternalDbNotSelf(host, port, database);
        if (tableName.contains(".")) {
            securityGuard.validateExternalDbNotSelf(host, port, tableName.substring(0, tableName.indexOf('.')));
        }

        String writeMode = normalizeWriteMode(cfg.getStr("writeMode"));
        if ("FIELD_MAPPING".equals(writeMode)) {
            JSONArray mappings = cfg.getJSONArray("fieldMappings");
            if (mappings == null || mappings.isEmpty()) {
                throw new ServiceException("字段映射模式下请至少配置一条字段映射", 400);
            }
            Set<String> seenColumns = new HashSet<String>();
            for (Object item : mappings) {
                JSONObject row = JSONUtil.parseObj(item);
                String sourceField = StringUtils.trimToEmpty(row.getStr("sourceField"));
                String targetColumn = securityGuard.validateSqlIdentifier(row.getStr("targetColumn"), "目标列名");
                if (StringUtils.isBlank(sourceField) || sourceField.length() > 128) {
                    throw new ServiceException("映射源字段不能为空且不能超过 128 个字符", 400);
                }
                String lowerCol = targetColumn.toLowerCase(Locale.ROOT);
                if (!seenColumns.add(lowerCol)) {
                    throw new ServiceException("目标列名重复: " + targetColumn, 400);
                }
            }
        }
    }

    public Map<String, Object> testConnection(JSONObject cfg) {
        validateConfig(cfg);
        String dbType = normalizeDbType(cfg.getStr("dbType"));
        String tableName = securityGuard.validateTableIdentifier(cfg.getStr("tableName"));
        String jdbcUrl = buildSafeJdbcUrl(cfg, dbType);
        String username = cfg.getStr("username").trim();
        String plainPassword = secretCipher.decryptSecret(cfg.getStr("password"));

        long startMs = System.currentTimeMillis();
        try {
            DriverManager.setLoginTimeout(3);
            try (Connection conn = connectionOpener.open(jdbcUrl, username, plainPassword)) {
                boolean valid = conn.isValid(3);
                boolean tableExists = checkTableExists(conn, tableName);
                List<String> missingColumns = valid && tableExists
                        ? findMissingColumns(conn, tableName, cfg)
                        : Collections.<String>emptyList();
                boolean columnsReady = tableExists && missingColumns.isEmpty();
                long latencyMs = Math.max(1L, System.currentTimeMillis() - startMs);
                Map<String, Object> res = new LinkedHashMap<String, Object>();
                res.put("connected", valid);
                res.put("latencyMs", latencyMs);
                res.put("tableExists", tableExists);
                res.put("columnsReady", columnsReady);
                res.put("missingColumns", missingColumns);
                res.put("sslSemantics", describeSslSemantics(dbType, cfg));
                if (!valid) {
                    res.put("message", "连接校验未通过（Connection.isValid 返回 false），请检查网络与数据库状态");
                } else if (!tableExists) {
                    res.put("message", "连接成功，但暂未检测到目标表 " + tableName + "（请使用推荐建表 SQL 在目标库提前建表）");
                } else if (!missingColumns.isEmpty()) {
                    res.put("message", "连接成功，但目标表缺少以下写入列: " + missingColumns);
                } else {
                    res.put("message", "连接成功，目标表及写入列均已就绪");
                }
                return res;
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException("外部数据库连接测试失败: " + safeErrorSummary(ex), 400);
        }
    }

    public void dispatchTelemetryAsync(String tenantId, String productId, String productKey, String deviceId,
                                       Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return;
        }
        final Map<String, Object> valuesCopy = new LinkedHashMap<String, Object>(values);
        final List<IotRuleAlarmLog> alarmsCopy = alarms == null ? Collections.<IotRuleAlarmLog>emptyList() : new ArrayList<IotRuleAlarmLog>(alarms);
        executor.submit(() -> {
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(tenantId);
            try {
                dispatchTelemetrySync(tenantId, productId, productKey, deviceId, valuesCopy, alarmsCopy);
            } catch (Exception ex) {
                log.warn("Async IoT external DB dispatch error: productId={}, deviceId={}, err={}",
                        productId, deviceId, ex.getMessage());
            } finally {
                if (StringUtils.isBlank(prevTenant)) {
                    TenantContextHolder.clear();
                } else {
                    TenantContextHolder.setTenantId(prevTenant);
                }
            }
        });
    }

    public int dispatchTelemetrySync(String tenantId, String productId, String productKey, String deviceId,
                                     Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return 0;
        }
        List<IotRouteRule> rules = routeRuleMapper.selectList(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getRouteType, ROUTE_TYPE)
                .eq(IotRouteRule::getEnabled, 1)
                .eq(IotRouteRule::getDelFlag, "0"));
        if (rules == null || rules.isEmpty()) {
            return 0;
        }

        Timestamp nowTs = Timestamp.from(Instant.now());
        String payloadJson = JSONUtil.toJsonStr(values);
        String alarmsJson = JSONUtil.toJsonStr(alarms == null ? Collections.emptyList() : alarms);

        int written = 0;
        for (IotRouteRule rule : rules) {
            if (StringUtils.isBlank(rule.getConfigJson())) {
                continue;
            }
            String targetSummary = "";
            boolean ok = false;
            String err = null;
            try {
                JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
                validateConfig(cfg);
                targetSummary = StringUtils.trimToEmpty(cfg.getStr("host")) + "/" + StringUtils.trimToEmpty(cfg.getStr("database")) + "." + StringUtils.trimToEmpty(cfg.getStr("tableName"));
                writeSingleRoute(cfg, tenantId, productKey, deviceId, values, payloadJson, alarmsJson, nowTs);
                written++;
                ok = true;
            } catch (Exception ex) {
                err = safeErrorSummary(ex);
                log.warn("External DB write failed: ruleId={}, err={}", rule.getId(), err);
            }
            if (deliveryLogService != null) {
                String eventType = alarms != null && !alarms.isEmpty() ? "ALARM" : (values.containsKey("eventId") ? "EVENT" : "TELEMETRY");
                deliveryLogService.record(tenantId, productId, rule.getId(), ROUTE_TYPE,
                        deviceId, eventType, targetSummary, payloadJson, ok, null, err);
            }
        }
        return written;
    }

    public boolean retryDelivery(IotRouteRule rule, String productKey, String deviceId, String eventType, String payloadJson) {
        if (rule == null || StringUtils.isBlank(rule.getConfigJson())) {
            throw new ServiceException("外部数据库规则不存在或已删除", 404);
        }
        String targetSummary = "";
        boolean ok = false;
        String err = null;
        try {
            JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
            validateConfig(cfg);
            targetSummary = StringUtils.trimToEmpty(cfg.getStr("host")) + "/" + StringUtils.trimToEmpty(cfg.getStr("database")) + "." + StringUtils.trimToEmpty(cfg.getStr("tableName"));
            Map<String, Object> values = StringUtils.isBlank(payloadJson) ? Collections.<String, Object>emptyMap() : JSONUtil.parseObj(payloadJson);
            writeSingleRoute(cfg, rule.getTenantId(), productKey, deviceId, values, StringUtils.defaultIfBlank(payloadJson, "{}"), "[]", Timestamp.from(Instant.now()));
            ok = true;
        } catch (Exception ex) {
            err = safeErrorSummary(ex);
        }
        if (deliveryLogService != null) {
            deliveryLogService.record(rule.getTenantId(), rule.getProductId(), rule.getId(), ROUTE_TYPE,
                    deviceId, StringUtils.defaultIfBlank(eventType, "RETRY"), targetSummary, payloadJson, ok, null, err);
        }
        return ok;
    }

    private void writeSingleRoute(JSONObject cfg, String tenantId, String productKey, String deviceId,
                                  Map<String, Object> values, String payloadJson, String alarmsJson,
                                  Timestamp nowTs) throws Exception {
        String dbType = normalizeDbType(cfg.getStr("dbType"));
        String tableName = securityGuard.validateTableIdentifier(cfg.getStr("tableName"));
        String writeMode = normalizeWriteMode(cfg.getStr("writeMode"));
        String jdbcUrl = buildSafeJdbcUrl(cfg, dbType);
        String username = cfg.getStr("username").trim();
        String plainPassword = secretCipher.decryptSecret(cfg.getStr("password"));

        List<String> columns = new ArrayList<String>();
        List<Object> params = new ArrayList<Object>();
        if ("FIELD_MAPPING".equals(writeMode)) {
            JSONArray mappings = cfg.getJSONArray("fieldMappings");
            for (Object item : mappings) {
                JSONObject row = JSONUtil.parseObj(item);
                String sourceField = row.getStr("sourceField").trim();
                String targetColumn = securityGuard.validateSqlIdentifier(row.getStr("targetColumn"), "目标列名");
                columns.add(targetColumn);
                params.add(resolveFieldValue(sourceField, tenantId, productKey, deviceId, values, payloadJson, alarmsJson, nowTs));
            }
        } else {
            columns.addAll(Arrays.asList("device_id", "product_key", "tenant_id", "payload_json", "alarms_json", "reported_at"));
            params.add(deviceId);
            params.add(StringUtils.defaultString(productKey));
            params.add(tenantId);
            params.add(payloadJson);
            params.add(alarmsJson);
            params.add(nowTs);
        }

        String placeholders = StringUtils.repeat("?", ", ", columns.size());
        String sql = "INSERT INTO " + tableName + " (" + StringUtils.join(columns, ", ") + ") VALUES (" + placeholders + ")";

        try (Connection conn = connectionOpener.open(jdbcUrl, username, plainPassword);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setQueryTimeout(5);
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            ps.executeUpdate();
        }
    }

    static Object resolveFieldValue(String sourceField, String tenantId, String productKey, String deviceId,
                                    Map<String, Object> values, String payloadJson, String alarmsJson, Timestamp nowTs) {
        if ("$deviceId".equals(sourceField)) {
            return deviceId;
        }
        if ("$productKey".equals(sourceField)) {
            return StringUtils.defaultString(productKey);
        }
        if ("$tenantId".equals(sourceField)) {
            return tenantId;
        }
        if ("$reportedAt".equals(sourceField)) {
            return nowTs;
        }
        if ("$payloadJson".equals(sourceField)) {
            return payloadJson;
        }
        if ("$alarmsJson".equals(sourceField)) {
            return alarmsJson;
        }
        Object val = values.get(sourceField);
        if (val instanceof Map || val instanceof List) {
            return JSONUtil.toJsonStr(val);
        }
        return val;
    }

    public static String buildSafeJdbcUrl(JSONObject cfg, String dbType) {
        String host = cfg.getStr("host").trim();
        int port = resolvePort(cfg, dbType);
        String db = cfg.getStr("database").trim();
        boolean useSsl = Boolean.TRUE.equals(cfg.getBool("useSsl"));

        if ("POSTGRESQL".equals(dbType)) {
            return "jdbc:postgresql://" + host + ":" + port + "/" + urlEncodeSegment(db)
                    + "?connectTimeout=3&socketTimeout=5" + (useSsl ? "&ssl=true" : "");
        }
        if ("SQLSERVER".equals(dbType)) {
            boolean trustCert = cfg.getBool("trustServerCertificate", !useSsl);
            return "jdbc:sqlserver://" + host + ":" + port + ";databaseName=" + db
                    + ";loginTimeout=3;encrypt=" + useSsl + ";trustServerCertificate=" + trustCert;
        }
        if ("ORACLE".equals(dbType)) {
            if (useSsl) {
                return "jdbc:oracle:thin:@(DESCRIPTION=(ADDRESS=(PROTOCOL=TCPS)(HOST=" + host + ")(PORT=" + port
                        + "))(CONNECT_DATA=(SERVICE_NAME=" + db + ")))";
            }
            return "jdbc:oracle:thin:@//" + host + ":" + port + "/" + db;
        }
        return "jdbc:mysql://" + host + ":" + port + "/" + urlEncodeSegment(db)
                + "?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai"
                + "&connectTimeout=3000&socketTimeout=5000"
                + "&allowLoadLocalInfile=false&autoDeserialize=false&allowMultiQueries=false"
                + "&useSSL=" + useSsl;
    }

    private static boolean checkTableExists(Connection conn, String tableName) throws SQLException {
        String schema = null;
        String bareTable = tableName;
        int dot = tableName.indexOf('.');
        if (dot > 0) {
            schema = tableName.substring(0, dot);
            bareTable = tableName.substring(dot + 1);
        }
        DatabaseMetaData meta = conn.getMetaData();
        String[] candidates = new String[] {bareTable, bareTable.toUpperCase(Locale.ROOT), bareTable.toLowerCase(Locale.ROOT)};
        for (String name : candidates) {
            try (ResultSet rs = meta.getTables(null, schema, name, new String[] {"TABLE", "VIEW"})) {
                if (rs.next()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> findMissingColumns(Connection conn, String tableName, JSONObject cfg) {
        List<String> expected = new ArrayList<String>();
        String writeMode = normalizeWriteMode(cfg.getStr("writeMode"));
        if ("FIELD_MAPPING".equals(writeMode)) {
            JSONArray mappings = cfg.getJSONArray("fieldMappings");
            if (mappings != null) {
                for (Object item : mappings) {
                    JSONObject row = JSONUtil.parseObj(item);
                    String col = StringUtils.trimToEmpty(row.getStr("targetColumn"));
                    if (StringUtils.isNotBlank(col)) expected.add(col);
                }
            }
        } else {
            expected.addAll(Arrays.asList("device_id", "product_key", "tenant_id", "payload_json", "alarms_json", "reported_at"));
        }
        if (expected.isEmpty()) {
            return Collections.emptyList();
        }
        String schema = null;
        String bareTable = tableName;
        int dot = tableName.indexOf('.');
        if (dot > 0) {
            schema = tableName.substring(0, dot);
            bareTable = tableName.substring(dot + 1);
        }
        Set<String> existing = new HashSet<String>();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String[] candidates = new String[] {bareTable, bareTable.toUpperCase(Locale.ROOT), bareTable.toLowerCase(Locale.ROOT)};
            for (String candidate : candidates) {
                try (ResultSet rs = meta.getColumns(null, schema, candidate, null)) {
                    while (rs.next()) {
                        String colName = rs.getString("COLUMN_NAME");
                        if (StringUtils.isNotBlank(colName)) {
                            existing.add(colName.toLowerCase(Locale.ROOT));
                        }
                    }
                }
                if (!existing.isEmpty()) break;
            }
        } catch (SQLException ignored) {
            return Collections.emptyList();
        }
        if (existing.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> missing = new ArrayList<String>();
        for (String col : expected) {
            if (!existing.contains(col.toLowerCase(Locale.ROOT))) {
                missing.add(col);
            }
        }
        return missing;
    }

    private static String describeSslSemantics(String dbType, JSONObject cfg) {
        boolean useSsl = Boolean.TRUE.equals(cfg.getBool("useSsl"));
        if (!useSsl) return "明文连接（未启用 SSL/TLS）";
        if ("ORACLE".equals(dbType)) return "使用 TCPS 协议建立 TLS 连接（需目标库监听 TCPS 端口及信任库）";
        if ("SQLSERVER".equals(dbType)) {
            boolean trustCert = cfg.getBool("trustServerCertificate", false);
            return trustCert ? "启用 TLS 加密（已允许信任服务端证书）" : "启用 TLS 加密并校验证书链";
        }
        if ("POSTGRESQL".equals(dbType)) return "启用 PostgreSQL ssl=true";
        return "启用 MySQL useSSL=true";
    }

    private static String normalizeDbType(String raw) {
        String type = StringUtils.upperCase(StringUtils.defaultIfBlank(raw, "MYSQL").trim(), Locale.ROOT);
        if (!SUPPORTED_TYPES.contains(type)) {
            throw new ServiceException("不支持的外部数据库类型: " + raw + "（支持 MySQL/PostgreSQL/SQL Server/Oracle）", 400);
        }
        return type;
    }

    private static String normalizeWriteMode(String raw) {
        String mode = StringUtils.upperCase(StringUtils.defaultIfBlank(raw, "STANDARD_JSON").trim(), Locale.ROOT);
        if (!"STANDARD_JSON".equals(mode) && !"FIELD_MAPPING".equals(mode)) {
            throw new ServiceException("不支持的写入模式: " + raw, 400);
        }
        return mode;
    }

    private static int resolvePort(JSONObject cfg, String dbType) {
        Integer port = cfg.getInt("port");
        if (port != null) {
            return port;
        }
        if ("POSTGRESQL".equals(dbType)) return 5432;
        if ("SQLSERVER".equals(dbType)) return 1433;
        if ("ORACLE".equals(dbType)) return 1521;
        return 3306;
    }

    private static String urlEncodeSegment(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException ex) {
            return s;
        }
    }

    private static String safeErrorSummary(Exception ex) {
        String msg = ex == null ? "未知错误" : StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName());
        return StringUtils.left(msg, 220);
    }
}
