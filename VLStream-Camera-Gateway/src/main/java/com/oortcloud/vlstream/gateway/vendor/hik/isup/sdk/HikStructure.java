package com.oortcloud.vlstream.gateway.vendor.hik.isup.sdk;

import com.sun.jna.Pointer;
import com.sun.jna.Structure;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * 海康 SDK 结构体基类：按 public 非 static 字段声明顺序作为内存布局（与官方 Java Demo 一致）
 */
public class HikStructure extends Structure {

    public static final Charset GBK = Charset.forName("GBK");

    public HikStructure() {
        super();
    }

    public HikStructure(Pointer p) {
        super(p);
    }

    @Override
    protected List<String> getFieldOrder() {
        List<String> order = new ArrayList<>();
        List<Class<?>> chain = new ArrayList<>();
        for (Class<?> cls = getClass(); cls != null && !cls.equals(HikStructure.class); cls = cls.getSuperclass()) {
            chain.add(0, cls);
        }
        for (Class<?> cls : chain) {
            for (Field field : cls.getDeclaredFields()) {
                int m = field.getModifiers();
                if (Modifier.isStatic(m) || !Modifier.isPublic(m)) {
                    continue;
                }
                order.add(field.getName());
            }
        }
        return order;
    }

    /**
     * 读取以 \0 结尾的字节串（设备侧字符串默认 GBK）
     */
    public static String str(byte[] bytes) {
        return str(bytes, GBK);
    }

    public static String str(byte[] bytes, Charset charset) {
        if (bytes == null) {
            return "";
        }
        int len = 0;
        while (len < bytes.length && bytes[len] != 0) {
            len++;
        }
        return new String(bytes, 0, len, charset).trim();
    }

    /**
     * 写入字符串到定长字节数组（截断并保证 \0 结尾）
     */
    public static void put(byte[] target, String value) {
        java.util.Arrays.fill(target, (byte) 0);
        if (value == null) {
            return;
        }
        byte[] src = value.getBytes(GBK);
        System.arraycopy(src, 0, target, 0, Math.min(src.length, target.length - 1));
    }

    /**
     * 从指针复制一份结构体（SDK 回调返回的内存在回调结束后失效）
     */
    public static <T extends Structure> T copyFrom(T struct, Pointer p, int availableLen) {
        struct.write();
        int size = struct.size();
        int len = availableLen > 0 ? Math.min(size, availableLen) : size;
        struct.getPointer().write(0, p.getByteArray(0, len), 0, len);
        struct.read();
        return struct;
    }
}
