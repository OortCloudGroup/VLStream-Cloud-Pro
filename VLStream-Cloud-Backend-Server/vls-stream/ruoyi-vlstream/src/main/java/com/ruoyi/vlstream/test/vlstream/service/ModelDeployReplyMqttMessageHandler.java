/*
 * SPDX-FileCopyrightText: 2021 RuoYi-Flowable-Plus
 * SPDX-FileCopyrightText: 2026 OortCloud (https://vls.oortcloudsmart.com/en/)
 * SPDX-License-Identifier: MIT
 * Created by: RuoYi-Flowable-Plus
 * Updated by: ChaoQun Lei
 */

package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/** Applies hardware model deployment acknowledgements to durable dispatch tasks. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelDeployReplyMqttMessageHandler implements VlsMqttMessageHandler {

	private static final int COMPAT_FIRMWARE_DEPLOY_ERR_CODE = 50003;

	private final ModelDispatchTaskService taskService;

	@Override
	public boolean supports(String mainBizType, String subBizType) {
		return VlsMqttProtocol.AI_BIZ.equals(mainBizType)
			&& VlsMqttProtocol.MODEL_DEPLOY.equals(subBizType);
	}

	@Override
	public JSONObject handle(JSONObject envelope, String rawPayload) {
		JSONObject reply = envelope.getJSONObject("payload");
		JSONObject bizData = reply == null ? null : reply.getJSONObject("bizData");
		String sourceMsgId = reply == null ? null : reply.getStr("sourceMsgId");
		String requestId = bizData == null ? null : bizData.getStr("requestId");
		String deviceId = envelope.getStr("deviceId");
		String status = resolveReplyStatus(reply, bizData == null ? null : bizData.getStr("status"));
		String fileSha256 = bizData == null ? null : bizData.getStr("fileSha256");
		String classFileSha256 = bizData == null ? null : bizData.getStr("classFileSha256");
		String message = reply == null ? null : reply.getStr("msg");
		String errDetail = reply == null ? null : reply.getStr("errDetail");
		if (StringUtils.isNotBlank(errDetail) && !StringUtils.equals(message, errDetail)) {
			message = StringUtils.defaultString(message) + ": " + errDetail;
		}
		if (StringUtils.isAnyBlank(sourceMsgId, requestId, deviceId, status)) {
			log.warn("Ignoring incomplete model dispatch reply: deviceId={}", deviceId);
			return null;
		}
		if (!taskService.applyHardwareReply(
			sourceMsgId, requestId, deviceId, status, fileSha256, classFileSha256, message, rawPayload)) {
			log.warn("Ignoring unmatched model dispatch reply: sourceMsgId={}, requestId={}, deviceId={}",
				sourceMsgId, requestId, deviceId);
		}
		return null;
	}

	private String resolveReplyStatus(JSONObject reply, String rawStatus) {
		if (reply == null) {
			return null;
		}
		String normalized = StringUtils.upperCase(StringUtils.trimToEmpty(rawStatus));
		if (StringUtils.isBlank(normalized)) {
			return null;
		}
		Integer code = reply.getInt("code");
		Integer errCode = reply.getInt("errCode");
		String errDetail = reply.getStr("errDetail");
		boolean hasErrCode = errCode != null && errCode != 0;
		boolean compatProgressErrCode = Integer.valueOf(COMPAT_FIRMWARE_DEPLOY_ERR_CODE).equals(errCode);
		boolean compatSuccessErrCode = compatProgressErrCode && StringUtils.isBlank(errDetail);
		if (code == null || code >= 400) {
			return "FAILED";
		}
		if ("FAILED".equals(normalized)) {
			return "FAILED";
		}
		if ("SUCCESS".equals(normalized)) {
			return Integer.valueOf(200).equals(code) && (!hasErrCode || compatSuccessErrCode) ? "SUCCESS" : "FAILED";
		}
		if (isProgressStatus(normalized)) {
			// IPC firmware puts its generic errCode 50003 on 102 progress replies; other errCodes fail.
			if (Integer.valueOf(102).equals(code) && (!hasErrCode || compatProgressErrCode)) {
				return normalized;
			}
			if ((Integer.valueOf(202).equals(code) || Integer.valueOf(200).equals(code)) && !hasErrCode) {
				return normalized;
			}
			return "FAILED";
		}
		return Integer.valueOf(200).equals(code) && !hasErrCode ? normalized : "FAILED";
	}

	private boolean isProgressStatus(String status) {
		switch (status) {
			case "RECEIVED":
			case "DOWNLOADING":
			case "DOWNLOADED":
			case "VERIFYING":
			case "DEPLOYING":
				return true;
			default:
				return false;
		}
	}
}
