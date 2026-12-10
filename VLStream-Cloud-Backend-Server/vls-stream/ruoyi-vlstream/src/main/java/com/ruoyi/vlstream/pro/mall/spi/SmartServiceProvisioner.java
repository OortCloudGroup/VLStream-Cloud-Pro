package com.ruoyi.vlstream.pro.mall.spi;

import com.ruoyi.vlstream.pro.mall.entity.VlsServiceCatalog;
import com.ruoyi.vlstream.pro.mall.entity.VlsSmartServiceBinding;
import lombok.AllArgsConstructor;
import lombok.Data;

public interface SmartServiceProvisioner {

    ProvisionResult provision(VlsSmartServiceBinding binding, VlsServiceCatalog sku);

    @Data
    @AllArgsConstructor
    class ProvisionResult {
        private String dispatchStatus;
        private String externalProvisionRef;
        private String detail;
    }
}
