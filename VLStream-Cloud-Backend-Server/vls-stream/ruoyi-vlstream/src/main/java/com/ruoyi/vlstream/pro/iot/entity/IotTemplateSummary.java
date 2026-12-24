package com.ruoyi.vlstream.pro.iot.entity;

import lombok.Getter;
import lombok.Setter;

/** Lightweight catalogue row. Never expose gateway settings or executable scripts in search results. */
@Getter
@Setter
public class IotTemplateSummary extends IotProduct {
    private String templateSource;
    private String deploymentUid;
    private String templateVersion;
    private int propertyCount;
    private int eventCount;
    private int serviceCount;
    private int codecCount;
    private Integer verifiedCodecCount;
    private Integer templateCodecCount;
    private String parserVerifyStatus;
    private int endpointCount;
    private boolean hasModbus;
    private boolean hasSnmp;
}
