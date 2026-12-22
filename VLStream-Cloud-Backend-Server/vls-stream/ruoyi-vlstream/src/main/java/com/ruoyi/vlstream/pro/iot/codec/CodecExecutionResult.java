package com.ruoyi.vlstream.pro.iot.codec;

import lombok.Data;
import java.util.*;

@Data
public class CodecExecutionResult {
    private boolean success;
    private String codecType;
    private String error;
    private Map<String,Object> parsedProperties = new LinkedHashMap<>();
    private List<String> matchedTokens = new ArrayList<>();
    private String rawHex;
    private String encodedHex;
    private String encodedText;
    private String compiledLua;
    private String executionEngine;
    private long elapsedMs;
}
