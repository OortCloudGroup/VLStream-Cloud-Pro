package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.helper.TenantContextHolder;
import com.ruoyi.vlstream.pro.iot.entity.IotRouteRule;
import com.ruoyi.vlstream.pro.iot.entity.IotRuleAlarmLog;
import com.ruoyi.vlstream.pro.iot.mapper.IotRouteRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Asynchronous message queue forwarder supporting RabbitMQ, Kafka, and external MQTT brokers.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IotMqDispatcher {

    public static final String ROUTE_TYPE = "MQ";
    private static final Set<String> SUPPORTED_MQ_TYPES = new HashSet<String>(
            Arrays.asList("RABBITMQ", "KAFKA", "MQTT")
    );
    private static final Set<String> KAFKA_PROTOCOLS = new HashSet<String>(
            Arrays.asList("PLAINTEXT", "SASL_PLAINTEXT", "SASL_SSL")
    );
    private static final Set<String> KAFKA_MECHANISMS = new HashSet<String>(
            Arrays.asList("PLAIN", "SCRAM-SHA-256", "SCRAM-SHA-512")
    );
    private static final Pattern SAFE_KAFKA_TOPIC = Pattern.compile("^[A-Za-z0-9._${}-]{1,180}$");

    @FunctionalInterface
    public interface MqSender {
        void send(JSONObject cfg, String plainPassword, String plainSaslPassword,
                  String destination, String jsonPayload) throws Exception;
    }

    private final IotRouteRuleMapper routeRuleMapper;
    private final IotSecurityGuard securityGuard;
    private final IotRouteSecretCipher secretCipher;
    private MqSender mqSender = IotMqDispatcher::defaultSend;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private IotRouteDeliveryLogService deliveryLogService;

    void setDeliveryLogService(IotRouteDeliveryLogService deliveryLogService) {
        this.deliveryLogService = deliveryLogService;
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "vls-iot-mq");
        thread.setDaemon(true);
        return thread;
    });

    public void setMqSender(MqSender sender) {
        this.mqSender = sender == null ? IotMqDispatcher::defaultSend : sender;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public void validateConfig(JSONObject cfg) {
        if (cfg == null) {
            throw new ServiceException("消息队列配置不能为空", 400);
        }
        String mqType = normalizeMqType(cfg.getStr("mqType"));
        if ("RABBITMQ".equals(mqType)) {
            boolean useTls = Boolean.TRUE.equals(cfg.getBool("useTls"));
            int port = cfg.getInt("port", useTls ? 5671 : 5672);
            securityGuard.validateInfraEndpoint(cfg.getStr("host"), port, "RabbitMQ");
            if (StringUtils.isBlank(cfg.getStr("exchange")) && StringUtils.isBlank(cfg.getStr("routingKey"))) {
                throw new ServiceException("RabbitMQ Exchange 与 Routing Key 不能同时为空", 400);
            }
            return;
        }
        if ("KAFKA".equals(mqType)) {
            List<String> normalizedServers = parseAndValidateKafkaServers(cfg.getStr("bootstrapServers"));
            cfg.set("bootstrapServers", StringUtils.join(normalizedServers, ","));
            String topic = StringUtils.trimToEmpty(cfg.getStr("topic"));
            if (!SAFE_KAFKA_TOPIC.matcher(topic).matches()) {
                throw new ServiceException("Kafka Topic 不能为空且仅支持字母、数字、点、短横线、下划线及占位符", 400);
            }
            String protocol = StringUtils.upperCase(StringUtils.defaultIfBlank(cfg.getStr("securityProtocol"), "PLAINTEXT").trim(), Locale.ROOT);
            if (!KAFKA_PROTOCOLS.contains(protocol)) {
                throw new ServiceException("不支持的 Kafka 安全协议: " + protocol, 400);
            }
            if (protocol.startsWith("SASL")) {
                String mechanism = StringUtils.upperCase(StringUtils.defaultIfBlank(cfg.getStr("saslMechanism"), "PLAIN").trim(), Locale.ROOT);
                if (!KAFKA_MECHANISMS.contains(mechanism)) {
                    throw new ServiceException("不支持的 Kafka SASL 认证机制: " + mechanism, 400);
                }
                if (StringUtils.isBlank(firstNonBlank(cfg.getStr("saslUsername"), cfg.getStr("username")))) {
                    throw new ServiceException("启用 Kafka SASL 认证时用户名不能为空", 400);
                }
            }
            return;
        }
        boolean useTls = Boolean.TRUE.equals(cfg.getBool("useTls"));
        int port = cfg.getInt("port", useTls ? 8883 : 1883);
        securityGuard.validateInfraEndpoint(cfg.getStr("host"), port, "MQTT Broker");
        String topic = StringUtils.trimToEmpty(cfg.getStr("topic"));
        if (StringUtils.isBlank(topic) || topic.contains("+") || topic.contains("#")) {
            throw new ServiceException("MQTT 转发 Topic 不能为空且不能包含 + / # 通配符", 400);
        }
        int qos = cfg.getInt("qos", 1);
        if (qos != 0 && qos != 1) {
            throw new ServiceException("MQTT 转发 QoS 仅支持 0 或 1", 400);
        }
    }

    public Map<String, Object> testConnection(JSONObject cfg) {
        validateConfig(cfg);
        String mqType = normalizeMqType(cfg.getStr("mqType"));
        String plainPassword = secretCipher.decryptSecret(cfg.getStr("password"));
        String plainSaslPassword = firstNonBlank(
                secretCipher.decryptSecret(cfg.getStr("saslPassword")),
                plainPassword
        );
        long startMs = System.currentTimeMillis();

        try {
            if ("RABBITMQ".equals(mqType)) {
                ConnectionFactory factory = buildRabbitFactory(cfg, plainPassword);
                try (Connection conn = factory.newConnection();
                     Channel channel = conn.createChannel()) {
                    String exchange = StringUtils.trimToEmpty(cfg.getStr("exchange"));
                    if (StringUtils.isNotBlank(exchange)) {
                        channel.exchangeDeclarePassive(exchange);
                    }
                }
                return connectionResult(startMs, "RabbitMQ Broker 连接与鉴权通过（仅代表可连通发包，不代表下游消费者订阅已就绪）");
            }
            if ("KAFKA".equals(mqType)) {
                Properties props = buildKafkaProps(cfg, plainSaslPassword, true);
                try (AdminClient admin = AdminClient.create(props)) {
                    String clusterId = admin.describeCluster().clusterId().get(4, TimeUnit.SECONDS);
                    return connectionResult(startMs, "Kafka Broker 连通 (" + StringUtils.defaultIfBlank(clusterId, "OK") + ")，仅代表可连通发包，不代表下游消费者订阅已就绪");
                }
            }
            MqttClient client = buildMqttClient(cfg);
            try {
                client.connect(buildMqttOptions(cfg, plainPassword));
                client.disconnect();
            } finally {
                try {
                    client.close();
                } catch (Exception ignored) {
                }
            }
            return connectionResult(startMs, "MQTT Broker 连接与鉴权通过（仅代表可连通发包，不代表下游消费者订阅已就绪）");
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException(mqType + " 连接测试失败: " + safeErrorSummary(ex), 400);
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
                log.warn("Async IoT MQ dispatch error: productId={}, deviceId={}, err={}",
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

    public void dispatchEventAsync(String tenantId, String productId, String productKey, String deviceId,
                                   String eventId, Map<String, Object> params) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, eventId)) {
            return;
        }
        final Map<String, Object> paramsCopy = params == null ? Collections.<String, Object>emptyMap() : new LinkedHashMap<String, Object>(params);
        executor.submit(() -> {
            String prevTenant = TenantContextHolder.getTenantId();
            TenantContextHolder.setTenantId(tenantId);
            try {
                dispatchEventSync(tenantId, productId, productKey, deviceId, eventId, paramsCopy);
            } catch (Exception ex) {
                log.warn("Async IoT MQ event dispatch error: productId={}, deviceId={}, err={}",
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

    public int dispatchEventSync(String tenantId, String productId, String productKey, String deviceId,
                                 String eventId, Map<String, Object> params) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId, eventId)) {
            return 0;
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("event", "iot.event");
        payload.put("messageType", "EVENT");
        payload.put("eventId", eventId);
        payload.put("tenantId", tenantId);
        payload.put("productId", productId);
        payload.put("productKey", StringUtils.defaultString(productKey));
        payload.put("deviceId", deviceId);
        payload.put("timestamp", Instant.now().toString());
        payload.put("data", params == null ? Collections.emptyMap() : params);
        payload.put("alarms", Collections.emptyList());
        return deliverPayload(tenantId, productId, productKey, deviceId, "EVENT", JSONUtil.toJsonStr(payload));
    }

    public int dispatchTelemetrySync(String tenantId, String productId, String productKey, String deviceId,
                                     Map<String, Object> values, List<IotRuleAlarmLog> alarms) {
        if (StringUtils.isAnyBlank(tenantId, productId, deviceId) || values == null || values.isEmpty()) {
            return 0;
        }
        boolean hasAlarms = alarms != null && !alarms.isEmpty();
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("event", hasAlarms ? "iot.alarm_and_telemetry" : "iot.telemetry");
        payload.put("messageType", hasAlarms ? "ALARM" : "TELEMETRY");
        payload.put("tenantId", tenantId);
        payload.put("productId", productId);
        payload.put("productKey", StringUtils.defaultString(productKey));
        payload.put("deviceId", deviceId);
        payload.put("timestamp", Instant.now().toString());
        payload.put("data", values);
        payload.put("alarms", alarms == null ? Collections.emptyList() : alarms);
        return deliverPayload(tenantId, productId, productKey, deviceId, hasAlarms ? "ALARM" : "TELEMETRY", JSONUtil.toJsonStr(payload));
    }

    private int deliverPayload(String tenantId, String productId, String productKey, String deviceId,
                               String eventType, String jsonPayload) {
        List<IotRouteRule> rules = routeRuleMapper.selectList(new LambdaQueryWrapper<IotRouteRule>()
                .eq(IotRouteRule::getTenantId, tenantId)
                .eq(IotRouteRule::getProductId, productId)
                .eq(IotRouteRule::getRouteType, ROUTE_TYPE)
                .eq(IotRouteRule::getEnabled, 1)
                .eq(IotRouteRule::getDelFlag, "0"));
        if (rules == null || rules.isEmpty()) {
            return 0;
        }

        int sent = 0;
        for (IotRouteRule rule : rules) {
            if (StringUtils.isBlank(rule.getConfigJson())) {
                continue;
            }
            String destination = "";
            boolean ok = false;
            String err = null;
            try {
                JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
                validateConfig(cfg);
                destination = resolveDestination(cfg, productKey, deviceId);
                String plainPassword = secretCipher.decryptSecret(cfg.getStr("password"));
                String plainSaslPassword = firstNonBlank(
                        secretCipher.decryptSecret(cfg.getStr("saslPassword")),
                        plainPassword
                );
                mqSender.send(cfg, plainPassword, plainSaslPassword, destination, jsonPayload);
                sent++;
                ok = true;
            } catch (Exception ex) {
                err = safeErrorSummary(ex);
                log.warn("MQ dispatch failed: ruleId={}, err={}", rule.getId(), err);
            }
            if (deliveryLogService != null) {
                deliveryLogService.record(tenantId, productId, rule.getId(), ROUTE_TYPE,
                        deviceId, eventType, destination, jsonPayload, ok, null, err);
            }
        }
        return sent;
    }

    public boolean retryDelivery(IotRouteRule rule, String productKey, String deviceId, String eventType, String jsonPayload) {
        if (rule == null || StringUtils.isBlank(rule.getConfigJson())) {
            throw new ServiceException("MQ 规则配置不存在或已删除", 404);
        }
        String destination = "";
        boolean ok = false;
        String err = null;
        try {
            JSONObject cfg = JSONUtil.parseObj(rule.getConfigJson());
            validateConfig(cfg);
            destination = resolveDestination(cfg, productKey, deviceId);
            String plainPassword = secretCipher.decryptSecret(cfg.getStr("password"));
            String plainSaslPassword = firstNonBlank(secretCipher.decryptSecret(cfg.getStr("saslPassword")), plainPassword);
            mqSender.send(cfg, plainPassword, plainSaslPassword, destination, StringUtils.defaultIfBlank(jsonPayload, "{}"));
            ok = true;
        } catch (Exception ex) {
            err = safeErrorSummary(ex);
        }
        if (deliveryLogService != null) {
            deliveryLogService.record(rule.getTenantId(), rule.getProductId(), rule.getId(), ROUTE_TYPE,
                    deviceId, StringUtils.defaultIfBlank(eventType, "RETRY"), destination, jsonPayload, ok, null, err);
        }
        return ok;
    }

    static String resolveDestination(JSONObject cfg, String productKey, String deviceId) {
        String mqType = normalizeMqType(cfg.getStr("mqType"));
        String raw = "RABBITMQ".equals(mqType)
                ? StringUtils.defaultString(cfg.getStr("routingKey"))
                : StringUtils.defaultString(cfg.getStr("topic"));
        return raw.replace("${deviceId}", StringUtils.defaultString(deviceId))
                .replace("${productKey}", StringUtils.defaultString(productKey));
    }

    private static void defaultSend(JSONObject cfg, String plainPassword, String plainSaslPassword,
                                    String destination, String jsonPayload) throws Exception {
        String mqType = normalizeMqType(cfg.getStr("mqType"));
        if ("RABBITMQ".equals(mqType)) {
            ConnectionFactory factory = buildRabbitFactory(cfg, plainPassword);
            String exchange = StringUtils.trimToEmpty(cfg.getStr("exchange"));
            try (Connection conn = factory.newConnection();
                 Channel channel = conn.createChannel()) {
                channel.basicPublish(exchange, destination, MessageProperties.PERSISTENT_TEXT_PLAIN,
                        jsonPayload.getBytes(StandardCharsets.UTF_8));
            }
            return;
        }
        if ("KAFKA".equals(mqType)) {
            Properties props = buildKafkaProps(cfg, plainSaslPassword, false);
            try (KafkaProducer<String, String> producer = new KafkaProducer<String, String>(props)) {
                producer.send(new ProducerRecord<String, String>(destination, jsonPayload)).get(4, TimeUnit.SECONDS);
                producer.flush();
            }
            return;
        }
        MqttClient client = buildMqttClient(cfg);
        try {
            client.connect(buildMqttOptions(cfg, plainPassword));
            MqttMessage msg = new MqttMessage(jsonPayload.getBytes(StandardCharsets.UTF_8));
            msg.setQos(cfg.getInt("qos", 1));
            client.publish(destination, msg);
            client.disconnect();
        } finally {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static ConnectionFactory buildRabbitFactory(JSONObject cfg, String plainPassword) throws Exception {
        boolean useTls = Boolean.TRUE.equals(cfg.getBool("useTls"));
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(cfg.getStr("host").trim());
        factory.setPort(cfg.getInt("port", useTls ? 5671 : 5672));
        factory.setVirtualHost(StringUtils.defaultIfBlank(cfg.getStr("virtualHost"), "/"));
        if (StringUtils.isNotBlank(cfg.getStr("username"))) {
            factory.setUsername(cfg.getStr("username").trim());
        }
        if (StringUtils.isNotBlank(plainPassword)) {
            factory.setPassword(plainPassword);
        }
        factory.setConnectionTimeout(3000);
        factory.setHandshakeTimeout(3000);
        if (useTls) {
            factory.useSslProtocol();
        }
        return factory;
    }

    private static Properties buildKafkaProps(JSONObject cfg, String plainSaslPassword, boolean adminOnly) {
        Properties props = new Properties();
        props.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, cfg.getStr("bootstrapServers").trim());
        props.put(CommonClientConfigs.REQUEST_TIMEOUT_MS_CONFIG, 3000);
        props.put(CommonClientConfigs.DEFAULT_API_TIMEOUT_MS_CONFIG, 4000);
        String protocol = StringUtils.upperCase(StringUtils.defaultIfBlank(cfg.getStr("securityProtocol"), "PLAINTEXT").trim(), Locale.ROOT);
        props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, protocol);
        if (protocol.startsWith("SASL")) {
            String mechanism = StringUtils.upperCase(StringUtils.defaultIfBlank(cfg.getStr("saslMechanism"), "PLAIN").trim(), Locale.ROOT);
            props.put(SaslConfigs.SASL_MECHANISM, mechanism);
            String user = escapeJaasValue(firstNonBlank(cfg.getStr("saslUsername"), cfg.getStr("username")));
            String pass = escapeJaasValue(StringUtils.defaultString(plainSaslPassword));
            String loginModule = "PLAIN".equals(mechanism)
                    ? "org.apache.kafka.common.security.plain.PlainLoginModule"
                    : "org.apache.kafka.common.security.scram.ScramLoginModule";
            props.put(SaslConfigs.SASL_JAAS_CONFIG,
                    loginModule + " required username=\"" + user + "\" password=\"" + pass + "\";");
        }
        if (!adminOnly) {
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.ACKS_CONFIG, "1");
            props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 3000);
        }
        return props;
    }

    private static MqttClient buildMqttClient(JSONObject cfg) throws Exception {
        boolean useTls = Boolean.TRUE.equals(cfg.getBool("useTls"));
        String host = cfg.getStr("host").trim();
        int port = cfg.getInt("port", useTls ? 8883 : 1883);
        String scheme = useTls ? "ssl" : "tcp";
        String clientId = StringUtils.defaultIfBlank(cfg.getStr("clientId"),
                "vls-pro-bridge-" + UUID.randomUUID().toString().substring(0, 8));
        return new MqttClient(scheme + "://" + host + ":" + port, clientId, new MemoryPersistence());
    }

    private static MqttConnectOptions buildMqttOptions(JSONObject cfg, String plainPassword) {
        MqttConnectOptions opts = new MqttConnectOptions();
        opts.setCleanSession(true);
        opts.setConnectionTimeout(3);
        opts.setAutomaticReconnect(false);
        if (StringUtils.isNotBlank(cfg.getStr("username"))) {
            opts.setUserName(cfg.getStr("username").trim());
        }
        if (StringUtils.isNotBlank(plainPassword)) {
            opts.setPassword(plainPassword.toCharArray());
        }
        return opts;
    }

    private List<String> parseAndValidateKafkaServers(String raw) {
        if (StringUtils.isBlank(raw)) {
            throw new ServiceException("Kafka Bootstrap Servers 不能为空", 400);
        }
        List<String> normalized = new ArrayList<String>();
        for (String item : raw.split(",")) {
            String trimmed = StringUtils.trimToEmpty(item);
            if (StringUtils.isBlank(trimmed)) {
                continue;
            }
            String host = trimmed;
            int port = 9092;
            int colon = trimmed.lastIndexOf(':');
            if (colon > 0 && !trimmed.endsWith("]")) {
                host = trimmed.substring(0, colon).trim();
                try {
                    port = Integer.parseInt(trimmed.substring(colon + 1).trim());
                } catch (NumberFormatException ex) {
                    throw new ServiceException("Kafka 地址端口号格式不合法: " + trimmed, 400);
                }
            }
            securityGuard.validateInfraEndpoint(host, port, "Kafka");
            normalized.add(host + ":" + port);
        }
        if (normalized.isEmpty()) {
            throw new ServiceException("请至少填写一个有效的 Kafka 服务地址", 400);
        }
        return normalized;
    }

    private static String normalizeMqType(String raw) {
        String type = StringUtils.upperCase(StringUtils.defaultIfBlank(raw, "RABBITMQ").trim(), Locale.ROOT);
        if (!SUPPORTED_MQ_TYPES.contains(type)) {
            throw new ServiceException("不支持的消息队列类型: " + raw + "（支持 RabbitMQ/Kafka/MQTT）", 400);
        }
        return type;
    }

    private static Map<String, Object> connectionResult(long startMs, String message) {
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("connected", true);
        res.put("latencyMs", Math.max(1L, System.currentTimeMillis() - startMs));
        res.put("message", message);
        return res;
    }

    private static String escapeJaasValue(String value) {
        return StringUtils.defaultString(value)
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "");
    }

    private static String firstNonBlank(String a, String b) {
        return StringUtils.isNotBlank(a) ? a.trim() : (StringUtils.isNotBlank(b) ? b.trim() : "");
    }

    private static String safeErrorSummary(Exception ex) {
        String msg = ex == null ? "未知错误" : StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName());
        return StringUtils.left(msg, 220);
    }
}
