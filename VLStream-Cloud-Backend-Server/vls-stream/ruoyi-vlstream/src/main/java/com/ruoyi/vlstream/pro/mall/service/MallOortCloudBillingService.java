package com.ruoyi.vlstream.pro.mall.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.test.vlstream.compute.ComputePlatformAuthorization;
import com.ruoyi.vlstream.test.vlstream.compute.billing.BillingPayer;
import com.ruoyi.vlstream.test.vlstream.compute.billing.ExactQuota;
import com.ruoyi.vlstream.test.vlstream.compute.billing.ExternalBillingGateway;
import com.ruoyi.vlstream.test.vlstream.compute.billing.ExternalBillingGateway.Result;
import com.ruoyi.vlstream.test.vlstream.compute.billing.ExternalBillingGateway.Status;
import com.ruoyi.vlstream.test.vlstream.compute.billing.ExternalBillingProperties;
import com.ruoyi.vlstream.test.vlstream.compute.billing.FundingContracts;
import com.ruoyi.vlstream.test.vlstream.compute.billing.NewApiBillingClient;
import lombok.Value;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class MallOortCloudBillingService {
    @Autowired(required = false) private ExternalBillingProperties billingProperties;
    @Autowired(required = false) private ExternalBillingGateway billingGateway;
    @Autowired(required = false) private ComputePlatformAuthorization platformAuthorization;

    public Map<String, Object> getBillingStatus() {
        return status(isConfigured(), configurationReason(), billingProperties == null ? null : billingProperties.getMerchantId());
    }

    public static Map<String, Object> unavailableStatus() {
        return status(false, "平台计费模块未装配", null);
    }

    private static Map<String, Object> status(boolean configured, String reason, String merchantId) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("configured", configured);
        status.put("reason", reason);
        status.put("merchantId", merchantId);
        return status;
    }

    private boolean isConfigured() {
        return billingProperties != null && billingProperties.hasMerchantConfiguration()
                && billingGateway != null && billingGateway.supportsAtomicCapture();
    }

    private String configurationReason() {
        return billingProperties == null ? "平台计费模块未装配"
                : StringUtils.defaultIfBlank(billingProperties.merchantConfigurationReason(), "已就绪");
    }

    protected BillingPayer resolvePayer() {
        if (platformAuthorization != null && billingGateway instanceof NewApiBillingClient) {
            try {
                BillingPayer payer = platformAuthorization.resolveBillingPayer((NewApiBillingClient) billingGateway);
                if (payer != null) return payer;
            } catch (ServiceException ex) {
                if (Integer.valueOf(503).equals(ex.getCode())) throw ex;
            } catch (IllegalArgumentException ex) {
                throw new ServiceException("请先通过 OortCloud 平台账号授权登录后再执行扣费订购", 401);
            }
        }
        throw new ServiceException("请先通过 OortCloud 平台账号授权登录后再执行扣费订购", 401);
    }

    public ChargeReceipt charge(String billingBusinessId, long amountCents, String reason) {
        if (amountCents <= 0) return new ChargeReceipt(null, null, "0", null, null);
        if (!isConfigured()) throw new ServiceException("尚未配置 OortCloud 计费商户凭据（" + configurationReason()
                + "），无法执行标准订购扣费；请先配置计费参数，或改用免费试用/管理员授信", 503);
        if (StringUtils.isBlank(billingBusinessId) || billingBusinessId.length() > 128)
            throw new ServiceException("计费业务编号无效", 400);

        BillingPayer payer = resolvePayer();
        String merchant = billingProperties.getMerchantId();
        String reference = DigestUtils.sha256Hex(billingBusinessId);
        String version;
        BigInteger quota;
        try {
            JsonNode cfg = billingGateway.config();
            if (cfg == null || cfg.has("error") && !cfg.path("error").asText("").isEmpty()
                    || cfg.has("success") && !cfg.path("success").booleanValue()) throw new IllegalArgumentException();
            if (cfg.has("data")) cfg = cfg.path("data");
            version = cfg.path("conversion_version").asText();
            if (StringUtils.isBlank(version) || !"CNY".equals(cfg.path("settlement_currency").asText("CNY")))
                throw new IllegalArgumentException();
            JsonNode rate = cfg.path("quota_per_currency_unit");
            BigInteger numerator = ExactQuota.integer(rate.path("numerator").asText(), true);
            BigInteger denominator = ExactQuota.integer(rate.path("denominator").asText(), true).multiply(BigInteger.valueOf(100));
            quota = BigInteger.valueOf(amountCents).multiply(numerator).add(denominator).subtract(BigInteger.ONE).divide(denominator);
            ExactQuota.integer(quota.toString(), true);
        } catch (RuntimeException ex) {
            throw new ServiceException("无法确认 OortCloud 计费兑换比例，扣费已中止", 502);
        }

        requireBalance(payer.userId, quota);
        String amount = quota.toString();
        String holdKey = "mall-hold-" + reference;
        ObjectNode hold = FundingContracts.hold(merchant, holdKey, payer.userId, amount,
                Long.toString(System.currentTimeMillis() + 300_000L), reason);
        Result held;
        try {
            held = billingGateway.createHold(holdKey, hold.toString());
        } catch (RuntimeException ex) {
            throw new ServiceException("OortCloud 冻结额度未成功确认", 502);
        }
        if (!succeeded(held) || held.charge == null) throw new ServiceException("OortCloud 冻结额度未成功确认", 502);
        String holdId = held.charge.path("hold_id").asText();
        try {
            ExactQuota.integer(holdId, true);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("OortCloud 冻结凭据无效", 502);
        }

        String chargeKey = "mall-charge-" + reference;
        ObjectNode capture = JsonNodeFactory.instance.objectNode();
        capture.put("merchant_id", merchant).put("merchant_charge_id", chargeKey).put("usage_session_id", billingBusinessId)
                .put("hold_id", Long.parseLong(holdId)).put("user_id", Long.parseLong(payer.userId)).put("charge_quota", amount)
                .put("business_type", "VLS_MALL").put("conversion_version", version);
        Result captured;
        try {
            captured = billingGateway.capture(chargeKey, capture.toString());
        } catch (RuntimeException ex) {
            captured = Result.of(Status.UNKNOWN);
        }
        if (!succeeded(captured)) {
            String releaseKey = "mall-release-" + reference;
            boolean released;
            try {
                released = succeeded(billingGateway.releaseHold(holdId, releaseKey,
                        FundingContracts.release(merchant, releaseKey, payer.userId, amount).toString()));
            } catch (RuntimeException ex) {
                released = false;
            }
            throw new ServiceException("OortCloud 扣费失败，" + (released ? "已释放冻结额度: " : "冻结额度释放未确认: ")
                    + (captured == null ? Status.UNKNOWN : captured.status), 502);
        }
        if (captured.charge == null || StringUtils.isBlank(captured.charge.path("charge_id").asText())
                || !amount.equals(captured.charge.path("charged_quota").asText()))
            throw new ServiceException("OortCloud 扣款回执不一致，请核对账单", 502);
        return new ChargeReceipt(captured.charge.path("charge_id").asText(), holdId, amount, payer.userId, version);
    }

    private void requireBalance(String userId, BigInteger quota) {
        try {
            Result balance = billingGateway.balance(userId);
            if (balance != null && balance.status == Status.NOT_AUTHORIZED)
                throw new ServiceException("OortCloud 账户尚未授权扣费权限，请先完成平台计费授权", 403);
            if (!succeeded(balance) || balance.charge == null) throw new IllegalArgumentException();
            if (ExactQuota.integer(balance.charge.path("available_quota").asText(), false).compareTo(quota) < 0)
                throw new ServiceException("OortCloud 账户可用余额不足，请先充值后再试", 402);
        } catch (ServiceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new ServiceException("无法查询 OortCloud 账户余额，扣费已中止", 502);
        }
    }

    private static boolean succeeded(Result result) {
        return result != null && result.status == Status.SUCCEEDED;
    }

    @Value
    public static class ChargeReceipt {
        String chargeId;
        String holdId;
        String chargedQuota;
        String payerPlatformUserId;
        String conversionVersion;

        String remark(String prefix) {
            String suffix = "chargeId=" + chargeId + "; chargedQuota=" + chargedQuota;
            return StringUtils.left(StringUtils.defaultString(prefix), 498 - suffix.length()) + "; " + suffix;
        }
    }
}
