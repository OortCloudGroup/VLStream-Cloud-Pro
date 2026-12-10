package com.ruoyi.vlstream.pro.mall.sim;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.mall.entity.VlsSimCard;
import com.ruoyi.vlstream.pro.mall.spi.ManualMockSimProvider;
import com.ruoyi.vlstream.pro.mall.spi.SimCarrierProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service("httpSimCarrierProvider")
@RequiredArgsConstructor
public class HttpSimCarrierProvider implements SimCarrierProvider {
    private final SimCarrierConfigService configs;
    private final ManualMockSimProvider fallback;

    @Override public String getProviderCode() { return "HTTP_CARRIER"; }

    @Override public SimUsageSnapshot queryUsage(VlsSimCard card) {
        VlsSimCarrierConfig config = configs.find(card.getTenantId());
        if (config == null || !Integer.valueOf(1).equals(config.getEnabled())) return fallback.queryUsage(card);
        try {
            SimUsageSnapshot snapshot = configs.fetch(config, card.getIccid(), card.getCarrier());
            configs.status(config, "SUCCESS", null);
            return snapshot;
        } catch (Exception ex) {
            String error = SimCarrierConfigService.diagnostic(ex);
            configs.status(config, "FAILED", error);
            throw new ServiceException(error, 502);
        }
    }
}
