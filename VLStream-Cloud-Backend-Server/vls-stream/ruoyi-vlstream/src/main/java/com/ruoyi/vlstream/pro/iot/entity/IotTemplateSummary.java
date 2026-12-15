package com.ruoyi.vlstream.pro.iot.entity;

import lombok.Getter;
import lombok.Setter;

/** Lightweight catalogue row. Never expose gateway settings or executable scripts in search results. */
@Getter
@Setter
public class IotTemplateSummary extends IotProduct {
    private int codecCount;
    private int endpointCount;
    private boolean hasModbus;
    private boolean hasSnmp;
}
