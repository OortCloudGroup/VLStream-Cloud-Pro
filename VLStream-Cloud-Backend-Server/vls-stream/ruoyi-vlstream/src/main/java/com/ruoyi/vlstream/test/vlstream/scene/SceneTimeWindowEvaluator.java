package com.ruoyi.vlstream.test.vlstream.scene;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 纯 Java 8 分时段场景治理窗口计算器（固定使用 Asia/Shanghai 北京时间）。
 * 支持 DAILY / WEEKLY / ONCE、跨午夜窗口（如 22:00 ~ 06:00）、冲突检测与下次切换时刻预测。
 */
public final class SceneTimeWindowEvaluator {

    public static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private SceneTimeWindowEvaluator() {
    }

    public static boolean isActiveAt(SceneScheduleRule rule, ZonedDateTime now) {
        if (rule == null || Boolean.FALSE.equals(rule.getEnabled())) {
            return false;
        }
        ZonedDateTime bj = now.withZoneSameInstant(BEIJING);
        LocalDate today = bj.toLocalDate();
        LocalTime time = bj.toLocalTime();

        LocalTime start = parseTime(rule.getStartTime(), LocalTime.MIN);
        LocalTime end = parseTime(rule.getEndTime(), LocalTime.of(23, 59));
        boolean crossMidnight = start.isAfter(end);

        if (!crossMidnight) {
            if (!isDateAllowed(rule, today)) {
                return false;
            }
            return !time.isBefore(start) && !time.isAfter(end);
        }

        // 跨午夜窗口：[start, 23:59:59] 属于当日排班；[00:00, end] 属于前一日排班
        if (!time.isBefore(start)) {
            return isDateAllowed(rule, today);
        }
        if (!time.isAfter(end)) {
            return isDateAllowed(rule, today.minusDays(1));
        }
        return false;
    }

    public static List<SceneScheduleRule> activeRulesAt(List<SceneScheduleRule> rules, ZonedDateTime now) {
        if (rules == null || rules.isEmpty()) {
            return Collections.emptyList();
        }
        List<SceneScheduleRule> active = new ArrayList<SceneScheduleRule>();
        for (SceneScheduleRule rule : rules) {
            if (isActiveAt(rule, now)) {
                active.add(rule);
            }
        }
        active.sort(Comparator.comparingInt(r -> r.getPriority() == null ? 10 : r.getPriority()));
        return active;
    }

    public static ZonedDateTime nextSwitchAfter(List<SceneScheduleRule> rules, ZonedDateTime now) {
        if (rules == null || rules.isEmpty()) {
            return null;
        }
        ZonedDateTime bj = now.withZoneSameInstant(BEIJING).withSecond(0).withNano(0);
        ZonedDateTime best = null;
        for (SceneScheduleRule rule : rules) {
            if (rule == null || Boolean.FALSE.equals(rule.getEnabled())) {
                continue;
            }
            LocalTime start = parseTime(rule.getStartTime(), LocalTime.MIN);
            LocalTime end = parseTime(rule.getEndTime(), LocalTime.of(23, 59));
            for (int dayOffset = 0; dayOffset <= 7; dayOffset++) {
                LocalDate d = bj.toLocalDate().plusDays(dayOffset);
                if (!isDateAllowed(rule, d)) {
                    continue;
                }
                ZonedDateTime candStart = ZonedDateTime.of(d, start, BEIJING);
                ZonedDateTime candEnd = start.isAfter(end)
                        ? ZonedDateTime.of(d.plusDays(1), end, BEIJING).plusMinutes(1)
                        : ZonedDateTime.of(d, end, BEIJING).plusMinutes(1);
                if (candStart.isAfter(bj) && (best == null || candStart.isBefore(best))) {
                    best = candStart;
                }
                if (candEnd.isAfter(bj) && (best == null || candEnd.isBefore(best))) {
                    best = candEnd;
                }
            }
        }
        return best;
    }

    /**
     * 检测同摄像头、同事件类型（或同算法）之间是否存在重叠的时间窗口。
     */
    public static List<Map<String, Object>> detectOverlaps(List<SceneScheduleRule> rules) {
        List<Map<String, Object>> conflicts = new ArrayList<Map<String, Object>>();
        if (rules == null || rules.size() < 2) {
            return conflicts;
        }
        for (int i = 0; i < rules.size(); i++) {
            SceneScheduleRule a = rules.get(i);
            if (a == null || Boolean.FALSE.equals(a.getEnabled())) {
                continue;
            }
            for (int j = i + 1; j < rules.size(); j++) {
                SceneScheduleRule b = rules.get(j);
                if (b == null || Boolean.FALSE.equals(b.getEnabled())) {
                    continue;
                }
                if (!a.resolvedCameraKey().equals(b.resolvedCameraKey())) {
                    continue;
                }
                boolean sameAlgo = (a.getAlgorithmId() != null && a.getAlgorithmId().equals(b.getAlgorithmId()))
                        || (a.getEventType() != null && a.getEventType().equalsIgnoreCase(b.getEventType()));
                if (!sameAlgo) {
                    continue;
                }
                if (hasWindowOverlap(a, b)) {
                    Map<String, Object> item = new LinkedHashMap<String, Object>();
                    item.put("cameraKey", a.resolvedCameraKey());
                    item.put("ruleAId", a.getId() == null ? null : String.valueOf(a.getId()));
                    item.put("ruleAName", a.getRuleName());
                    item.put("ruleBId", b.getId() == null ? null : String.valueOf(b.getId()));
                    item.put("ruleBName", b.getRuleName());
                    item.put("algorithmName", a.getAlgorithmName());
                    item.put("windowA", a.getStartTime() + "-" + a.getEndTime());
                    item.put("windowB", b.getStartTime() + "-" + b.getEndTime());
                    item.put("message", "规则「" + a.getRuleName() + "」与「" + b.getRuleName() + "」在同一摄像头时段重叠，将按优先级生效");
                    conflicts.add(item);
                }
            }
        }
        return conflicts;
    }

    static boolean hasWindowOverlap(SceneScheduleRule a, SceneScheduleRule b) {
        if (!datesRangeOverlap(a, b)) {
            return false;
        }
        Set<Integer> wa = expandWeekdays(a);
        Set<Integer> wb = expandWeekdays(b);
        List<int[]> segA = minuteSegments(a);
        List<int[]> segB = minuteSegments(b);
        for (int day = 1; day <= 7; day++) {
            boolean aOnToday = wa.contains(day);
            boolean aOnPrev = wa.contains(day == 1 ? 7 : day - 1);
            boolean bOnToday = wb.contains(day);
            boolean bOnPrev = wb.contains(day == 1 ? 7 : day - 1);
            List<int[]> dayA = segmentsForDay(segA, aOnToday, aOnPrev);
            List<int[]> dayB = segmentsForDay(segB, bOnToday, bOnPrev);
            for (int[] sa : dayA) {
                for (int[] sb : dayB) {
                    if (sa[0] <= sb[1] && sb[0] <= sa[1]) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static List<int[]> minuteSegments(SceneScheduleRule rule) {
        int s = toMinutes(parseTime(rule.getStartTime(), LocalTime.MIN));
        int e = toMinutes(parseTime(rule.getEndTime(), LocalTime.of(23, 59)));
        List<int[]> out = new ArrayList<int[]>();
        if (s <= e) {
            out.add(new int[]{s, e, 0}); // 0 = same day
        } else {
            out.add(new int[]{s, 1439, 0});
            out.add(new int[]{0, e, 1}); // 1 = spilled from previous day
        }
        return out;
    }

    private static List<int[]> segmentsForDay(List<int[]> segs, boolean onToday, boolean onPrev) {
        List<int[]> out = new ArrayList<int[]>();
        for (int[] seg : segs) {
            if (seg[2] == 0 && onToday) {
                out.add(seg);
            } else if (seg[2] == 1 && onPrev) {
                out.add(seg);
            }
        }
        return out;
    }

    private static boolean datesRangeOverlap(SceneScheduleRule a, SceneScheduleRule b) {
        LocalDate aFrom = parseDate(a.getValidFrom());
        LocalDate aTo = parseDate(a.getValidTo());
        LocalDate bFrom = parseDate(b.getValidFrom());
        LocalDate bTo = parseDate(b.getValidTo());
        if (aFrom != null && bTo != null && aFrom.isAfter(bTo)) {
            return false;
        }
        if (bFrom != null && aTo != null && bFrom.isAfter(aTo)) {
            return false;
        }
        return true;
    }

    private static boolean isDateAllowed(SceneScheduleRule rule, LocalDate date) {
        LocalDate from = parseDate(rule.getValidFrom());
        LocalDate to = parseDate(rule.getValidTo());
        if (from != null && date.isBefore(from)) {
            return false;
        }
        if (to != null && date.isAfter(to)) {
            return false;
        }
        String kind = rule.getScheduleKind() == null ? "DAILY" : rule.getScheduleKind().trim().toUpperCase(Locale.ROOT);
        if ("DAILY".equals(kind) || "ONCE".equals(kind)) {
            return true;
        }
        Set<Integer> days = expandWeekdays(rule);
        return days.contains(date.getDayOfWeek().getValue());
    }

    static Set<Integer> expandWeekdays(SceneScheduleRule rule) {
        String kind = rule.getScheduleKind() == null ? "DAILY" : rule.getScheduleKind().trim().toUpperCase(Locale.ROOT);
        Set<Integer> set = new HashSet<Integer>();
        if (!"WEEKLY".equals(kind)) {
            for (int d = 1; d <= 7; d++) {
                set.add(d);
            }
            return set;
        }
        String raw = rule.getWeekdaysJson();
        if (raw == null || raw.trim().isEmpty()) {
            for (int d = 1; d <= 7; d++) {
                set.add(d);
            }
            return set;
        }
        for (String tok : raw.replaceAll("[^0-9,]", "").split(",")) {
            if (!tok.isEmpty()) {
                int v = Integer.parseInt(tok);
                if (v >= 1 && v <= 7) {
                    set.add(v);
                }
            }
        }
        return set;
    }

    public static LocalTime parseTime(String raw, LocalTime fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        String t = raw.trim();
        if (t.length() > 5) {
            t = t.substring(0, 5);
        }
        try {
            return LocalTime.parse(t, HH_MM);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static LocalDate parseDate(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim().substring(0, 10));
        } catch (Exception ex) {
            return null;
        }
    }

    private static int toMinutes(LocalTime t) {
        return t.getHour() * 60 + t.getMinute();
    }
}
