package com.oortcloud.vlstream.gateway.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 设备会话表：支持多设备（修正官方 Demo 单变量 lLoginID 只支持一台设备的问题）
 */
public class DeviceRegistry {

    private final Map<String, DeviceSession> byDeviceId = new ConcurrentHashMap<>();
    private final Map<Integer, String> loginToDevice = new ConcurrentHashMap<>();
    private final Map<String, String> serialToDevice = new ConcurrentHashMap<>();
    private final Map<String, String> ipToDevice = new ConcurrentHashMap<>();

    public synchronized void online(DeviceSession session) {
        DeviceSession previous = byDeviceId.put(session.getDeviceId(), session);
        if (previous != null) {
            removeIndexes(previous);
        }
        if (session.getLoginId() != null) {
            loginToDevice.put(session.getLoginId(), session.getDeviceId());
        }
        if (session.getSerial() != null && !session.getSerial().isBlank()) {
            serialToDevice.put(session.getSerial(), session.getDeviceId());
        }
        if (session.getIp() != null && !session.getIp().isBlank()) {
            ipToDevice.put(session.getIp(), session.getDeviceId());
        }
    }

    public synchronized Optional<DeviceSession> offlineByLogin(int loginId) {
        String deviceId = loginToDevice.remove(loginId);
        if (deviceId == null) {
            return Optional.empty();
        }
        DeviceSession session = byDeviceId.get(deviceId);
        if (session == null || !Integer.valueOf(loginId).equals(session.getLoginId())) {
            return Optional.empty();
        }
        byDeviceId.remove(deviceId);
        removeIndexes(session);
        return Optional.of(session);
    }

    private void removeIndexes(DeviceSession session) {
        if (session.getLoginId() != null) {
            loginToDevice.remove(session.getLoginId(), session.getDeviceId());
        }
        if (session.getSerial() != null) {
            serialToDevice.remove(session.getSerial(), session.getDeviceId());
        }
        if (session.getIp() != null) {
            ipToDevice.remove(session.getIp(), session.getDeviceId());
        }
    }

    public synchronized Optional<DeviceSession> byDeviceId(String deviceId) {
        return deviceId == null ? Optional.empty() : Optional.ofNullable(byDeviceId.get(deviceId));
    }

    public synchronized Optional<DeviceSession> byLogin(int loginId) {
        return Optional.ofNullable(loginToDevice.get(loginId)).map(byDeviceId::get);
    }

    public synchronized Optional<DeviceSession> bySerial(String serial) {
        return serial == null ? Optional.empty() : Optional.ofNullable(serialToDevice.get(serial)).map(byDeviceId::get);
    }

    public synchronized Optional<DeviceSession> byIp(String ip) {
        return ip == null ? Optional.empty() : Optional.ofNullable(ipToDevice.get(ip)).map(byDeviceId::get);
    }

    public synchronized Collection<DeviceSession> all() {
        return new ArrayList<>(byDeviceId.values());
    }

    public synchronized void clear() {
        byDeviceId.clear();
        loginToDevice.clear();
        serialToDevice.clear();
        ipToDevice.clear();
    }
}
