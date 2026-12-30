/*
 * SPDX-FileCopyrightText: 2021 RuoYi-Flowable-Plus
 * SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
 * SPDX-License-Identifier: MIT
 * Created by: RuoYi-Flowable-Plus
 * Updated by: ChaoQun Lei
 */

package com.ruoyi.vlstream.test.vlstream.service;

import com.ruoyi.vlstream.pro.iot.observation.ObservationBindings;
import com.ruoyi.vlstream.pro.iot.observation.CameraReportHandler;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ruoyi.vlstream.pro.iot.mqtt.VlsMqttV2CompatBridge;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

/** Validates VLS MQTT envelopes and delegates them to registered business handlers. */
@Slf4j
@Service
@RequiredArgsConstructor
public class VlsMqttInboundDispatcher {
	@Autowired
	private ObservationBindings observations;

	private final List<VlsMqttMessageHandler> messageHandlers;

	@Autowired(required = false)
	private DeviceEventFlowDiagnostics diagnostics;

	@Autowired(required = false)
	private VlsMqttV2CompatBridge v2CompatBridge;

	public JSONObject dispatch(String topic, String rawPayload) {
		try {
			JSONObject envelope = JSONUtil.parseObj(rawPayload);
			if (!VlsMqttProtocol.VERSION.equals(envelope.getStr("protocolVersion"))
				|| !VlsMqttProtocol.DEVICE_TO_PLATFORM.equals(envelope.getStr("msgDir"))) {
				record(DeviceEventFlowDiagnostics.Counter.MQTT_IGNORED_ENVELOPE);
				return null;
			}
			record(DeviceEventFlowDiagnostics.Counter.MQTT_DEVICE_ENVELOPE);
			String deviceId = envelope.getStr("deviceId");
			if (!StringUtils.equals(topic, VlsMqttProtocol.deviceBusTopic(deviceId))) {
				record(DeviceEventFlowDiagnostics.Counter.MQTT_TOPIC_REJECTED);
				log.warn("Ignoring VLS message on another device bus: topic={}, deviceId={}",
					topic, deviceId);
				return null;
			}
			String mainBizType = envelope.getStr("mainBizType");
			String subBizType = envelope.getStr("subBizType");
			if (observations != null && observations.dataOnly(deviceId)
                && (VlsMqttProtocol.FACE_EVENT.equals(subBizType) || VlsMqttProtocol.STRUCT_EVENT.equals(subBizType)
                    || "snapshot".equals(subBizType))) {
                return null;
            }
            if (VlsMqttProtocol.isDeviceBiz(mainBizType) && VlsMqttProtocol.STATE.equals(subBizType)) {
				record(DeviceEventFlowDiagnostics.Counter.MQTT_DEVICE_STATE);
			} else if (VlsMqttProtocol.AI_BIZ.equals(mainBizType)) {
				if (VlsMqttProtocol.FACE_EVENT.equals(subBizType)) record(DeviceEventFlowDiagnostics.Counter.MQTT_AI_FACE);
				if (VlsMqttProtocol.STRUCT_EVENT.equals(subBizType)) record(DeviceEventFlowDiagnostics.Counter.MQTT_AI_STRUCT);
			}
			for (VlsMqttMessageHandler handler : messageHandlers) {
				if (handler.supports(mainBizType, subBizType)) {
					JSONObject result = handler.handle(envelope, rawPayload);
					if (!(handler instanceof CameraReportHandler)) bridgeToProQuietly(envelope, rawPayload);
					return result;
				}
			}
			bridgeToProQuietly(envelope, rawPayload);
			log.debug("No VLS MQTT handler registered: mainBizType={}, subBizType={}",
				mainBizType, subBizType);
			record(DeviceEventFlowDiagnostics.Counter.MQTT_UNSUPPORTED);
			return null;
		} catch (Exception ex) {
			record(DeviceEventFlowDiagnostics.Counter.MQTT_DISPATCH_ERROR);
			log.error("Failed to dispatch VLS MQTT message: topic={}, cause={}", topic, ex.getClass().getSimpleName());
			return null;
		}
	}

	private void bridgeToProQuietly(JSONObject envelope, String rawPayload) {
		if (v2CompatBridge == null) return;
		try {
			v2CompatBridge.bridgeInbound(envelope, rawPayload);
		} catch (Exception bridgeEx) {
			log.warn("v2.2 compat bridge failed quietly: {}", bridgeEx.getMessage());
		}
	}

	private void record(DeviceEventFlowDiagnostics.Counter counter) {
		if (diagnostics != null) diagnostics.record(counter);
	}
}
