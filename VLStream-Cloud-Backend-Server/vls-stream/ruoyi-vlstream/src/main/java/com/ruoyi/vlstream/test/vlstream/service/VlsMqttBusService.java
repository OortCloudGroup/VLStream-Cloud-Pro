/*
 * SPDX-FileCopyrightText: 2021 RuoYi-Flowable-Plus
 * SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
 * SPDX-License-Identifier: MIT
 * Created by: RuoYi-Flowable-Plus
 * Updated by: ChaoQun Lei
 */

package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Dispatcher;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV3Protocol;
import com.ruoyi.vlstream.test.vlstream.config.VlsModelDispatchProperties;
import com.ruoyi.vlstream.test.vlstream.config.VlsMqttProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.annotation.Resource;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Maintains the shared VLS MQTT device-bus connection and publishes handler replies. */
@Slf4j
@Service
public class VlsMqttBusService {

	@Resource
	private VlsMqttProperties mqttProperties;

	@Resource
	private VlsModelDispatchProperties dispatchProperties;

	@Resource
	private VlsMqttInboundDispatcher inboundDispatcher;

	@Autowired(required = false)
	private DeviceEventFlowDiagnostics diagnostics;

	@Lazy
	@Autowired(required = false)
	private VlsMqttV3Dispatcher v3Dispatcher;

	private final Object clientMonitor = new Object();
	private final ExecutorService inboundExecutor = Executors.newFixedThreadPool(2, runnable -> {
		Thread thread = new Thread(runnable, "vls-mqtt-inbound");
		thread.setDaemon(true);
		return thread;
	});
	// Protocol replies have a deadline. A burst of buffered measurement frames must not
	// block a Smart configuration reply behind database writes.
	private final ExecutorService smartReplyExecutor = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "vls-smart-reply");
		thread.setDaemon(true);
		return thread;
	});
	private final ScheduledExecutorService connectionExecutor =
		Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "vls-mqtt-connect");
			thread.setDaemon(true);
			return thread;
		});
	private MqttClient client;

	@PostConstruct
	public void initialize() {
		connectionExecutor.scheduleWithFixedDelay(
			this::connectIfNecessary, 0, 10, TimeUnit.SECONDS);
	}

	void connectIfNecessary() {
		try {
			ensureConnected();
		} catch (Exception ex) {
			log.warn("VLS MQTT device bus connection failed, retrying in 10 seconds: {}:{} - {}",
				mqttProperties.getHost(), mqttProperties.getPort(), ex.getMessage());
		}
	}

	public void publish(String topic, Object payload) {
		if (!isAllowedTopic(topic)) {
			throw new IllegalArgumentException("Invalid VLS MQTT device bus topic: " + topic);
		}
		try {
			MqttClient connectedClient = ensureConnected();
			MqttMessage message = new MqttMessage(
				JSONUtil.toJsonStr(payload).getBytes(StandardCharsets.UTF_8));
			message.setQos(qos());
			message.setRetained(false);
			connectedClient.publish(topic, message);
		} catch (Exception ex) {
			throw new IllegalStateException("VLS MQTT publish failed: " + ex.getMessage(), ex);
		}
	}

	private MqttClient ensureConnected() throws Exception {
		synchronized (clientMonitor) {
			if (client != null && client.isConnected()) {
				return client;
			}
			closeClient();
			String brokerUrl = VlsBusTls.uri(mqttProperties);
			String clientId = StringUtils.defaultIfBlank(
				dispatchProperties.getMqttClientId(), "vls-model-dispatch-backend");
			client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
			client.setCallback(callback());
			client.connect(connectOptions());
			subscribeDeviceBus(client);
			return client;
		}
	}

	private MqttCallbackExtended callback() {
		return new MqttCallbackExtended() {
			@Override
			public void connectComplete(boolean reconnect, String serverURI) {
				if (reconnect && client != null) {
					try {
						subscribeDeviceBus(client);
					} catch (Exception ex) {
						log.error("Failed to restore VLS MQTT device bus subscription", ex);
					}
				}
			}

			@Override
			public void connectionLost(Throwable cause) {
				log.warn("VLS MQTT device bus connection lost: {}",
					cause == null ? "unknown" : cause.getMessage());
			}

			@Override
			public void messageArrived(String topic, MqttMessage message) {
				String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
				ExecutorService lane = isSmartReply(topic, payload) ? smartReplyExecutor : inboundExecutor;
				lane.submit(() -> handleIncomingMessage(topic, payload));
			}

			@Override
			public void deliveryComplete(IMqttDeliveryToken token) {
				// QoS delivery completion is not a hardware business acknowledgement.
			}
		};
	}

	static boolean isSmartReply(String topic, String payload) {
		if (topic == null || !topic.startsWith("vlstream/v2.2/dev/") || payload == null
			|| !payload.contains(VlsMqttProtocol.SMART_RULE)) return false;
		try {
			JSONObject envelope = JSONUtil.parseObj(payload);
			return VlsMqttProtocol.DEVICE_TO_PLATFORM.equals(envelope.getStr("msgDir"))
				&& VlsMqttProtocol.AI_BIZ.equals(envelope.getStr("mainBizType"))
				&& VlsMqttProtocol.SMART_RULE.equals(envelope.getStr("subBizType"));
		} catch (RuntimeException malformed) {
			return false;
		}
	}

	void handleIncomingMessage(String topic, String payload) {
		if (diagnostics != null) diagnostics.record(DeviceEventFlowDiagnostics.Counter.MQTT_RECEIVED);
		if (VlsMqttV3Protocol.isUpTopic(topic)) {
			if (v3Dispatcher != null) {
				JSONObject v3Reply = v3Dispatcher.dispatch(topic, payload);
				if (v3Reply != null && StringUtils.isNotBlank(v3Reply.getStr("deviceId"))) {
					publish(VlsMqttV3Protocol.deviceDownTopic(v3Reply.getStr("deviceId")), v3Reply);
				}
			}
			return;
		}
		JSONObject reply = inboundDispatcher.dispatch(topic, payload);
		if (reply != null) {
			publish(topic, reply);
		}
	}

	private void subscribeDeviceBus(MqttClient mqttClient) throws Exception {
		mqttClient.subscribe(VlsMqttProtocol.BUS_TOPIC_FILTER, qos());
		log.info("Subscribed to VLS 2.2 device bus: {}", VlsMqttProtocol.BUS_TOPIC_FILTER);
		mqttClient.subscribe(VlsMqttV3Protocol.UP_TOPIC_FILTER, qos());
		log.info("Subscribed to VLS 3.0 device uplink: {}", VlsMqttV3Protocol.UP_TOPIC_FILTER);
	}

	private boolean isAllowedTopic(String topic) {
		return StringUtils.isNotBlank(topic)
			&& (topic.matches("vlstream/v2\\.2/dev/[^/+#]+/bus") || VlsMqttV3Protocol.isDownTopic(topic));
	}

	private int qos() {
		return 1;
	}

	MqttConnectOptions connectOptions() {
		MqttConnectOptions options = new MqttConnectOptions();
		// Reconnection is exclusively owned by connectionExecutor. Enabling Paho's
		// automatic reconnect at the same time can create a second client with the
		// same client ID and make the broker repeatedly take over the old session.
		options.setAutomaticReconnect(false);
		options.setCleanSession(false);
		options.setConnectionTimeout(defaultInt(mqttProperties.getConnectionTimeoutSeconds(), 10));
		options.setKeepAliveInterval(defaultInt(mqttProperties.getKeepAliveSeconds(), 60));
		if (StringUtils.isNotBlank(mqttProperties.getUsername())) {
			options.setUserName(mqttProperties.getUsername());
		}
		if (StringUtils.isNotBlank(mqttProperties.getPassword())) {
			options.setPassword(mqttProperties.getPassword().toCharArray());
		}
		VlsBusTls.configure(mqttProperties, options);
		return options;
	}

	private int defaultInt(Integer value, int fallback) {
		return value == null || value <= 0 ? fallback : value;
	}

	@PreDestroy
	public void destroy() {
		connectionExecutor.shutdownNow();
		inboundExecutor.shutdownNow();
		smartReplyExecutor.shutdownNow();
		synchronized (clientMonitor) {
			closeClient();
		}
	}

	private void closeClient() {
		if (client == null) {
			return;
		}
		try {
			if (client.isConnected()) {
				client.disconnect();
			}
			client.close();
		} catch (Exception ex) {
			log.debug("Failed to close VLS MQTT device bus client", ex);
		} finally {
			client = null;
		}
	}
}
