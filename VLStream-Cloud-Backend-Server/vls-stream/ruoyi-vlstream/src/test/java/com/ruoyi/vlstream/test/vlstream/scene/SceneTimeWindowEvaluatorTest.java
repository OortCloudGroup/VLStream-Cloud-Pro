package com.ruoyi.vlstream.test.vlstream.scene;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class SceneTimeWindowEvaluatorTest {

    private SceneScheduleRule rule(Long id, String name, String kind, String weekdays,
                                   String start, String end, String eventType, Long algoId) {
        SceneScheduleRule r = new SceneScheduleRule();
        r.setId(id);
        r.setRuleName(name);
        r.setDeviceProtocol("VLSTREAM");
        r.setDeviceRowId("101");
        r.setChannelId("1");
        r.setScheduleKind(kind);
        r.setWeekdaysJson(weekdays);
        r.setStartTime(start);
        r.setEndTime(end);
        r.setEventType(eventType);
        r.setAlgorithmId(algoId);
        r.setAlgorithmName(eventType + "检测");
        r.setEnabled(true);
        r.setPriority(10);
        return r;
    }

    @Test
    void dailyAndWeeklyWindowsEvaluateInBeijingTime() {
        SceneScheduleRule daily = rule(1L, "白班安全帽", "DAILY", "[1,2,3,4,5,6,7]", "08:00", "18:00", "NO_HELMET", 1L);
        assertTrue(SceneTimeWindowEvaluator.isActiveAt(daily, ZonedDateTime.parse("2026-12-28T09:30:00+08:00")));
        assertFalse(SceneTimeWindowEvaluator.isActiveAt(daily, ZonedDateTime.parse("2026-12-28T19:00:00+08:00")));

        // 2026-12-28 is Monday (1); 2026-12-27 is Sunday (7)
        SceneScheduleRule weekdayOnly = rule(2L, "工作日周界", "WEEKLY", "[1,2,3,4,5]", "08:00", "18:00", "INTRUSION", 2L);
        assertTrue(SceneTimeWindowEvaluator.isActiveAt(weekdayOnly, ZonedDateTime.parse("2026-12-28T10:00:00+08:00")));
        assertFalse(SceneTimeWindowEvaluator.isActiveAt(weekdayOnly, ZonedDateTime.parse("2026-12-27T10:00:00+08:00")));

        SceneScheduleRule once = rule(3L, "临时巡检", "ONCE", "[]", "14:00", "16:00", "FIRE", 3L);
        once.setValidFrom("2026-12-28");
        once.setValidTo("2026-12-28");
        assertTrue(SceneTimeWindowEvaluator.isActiveAt(once, ZonedDateTime.parse("2026-12-28T15:00:00+08:00")));
        assertFalse(SceneTimeWindowEvaluator.isActiveAt(once, ZonedDateTime.parse("2026-12-29T15:00:00+08:00")));
    }

    @Test
    void crossMidnightWindowMatchesLateNightAndEarlyMorning() {
        SceneScheduleRule night = rule(10L, "夜间入侵", "DAILY", "[1,2,3,4,5,6,7]", "22:00", "06:00", "INTRUSION", 2L);
        assertTrue(SceneTimeWindowEvaluator.isActiveAt(night, ZonedDateTime.parse("2026-12-28T23:30:00+08:00")));
        assertTrue(SceneTimeWindowEvaluator.isActiveAt(night, ZonedDateTime.parse("2026-12-29T02:30:00+08:00")));
        assertFalse(SceneTimeWindowEvaluator.isActiveAt(night, ZonedDateTime.parse("2026-12-29T10:00:00+08:00")));
    }

    @Test
    void detectsOverlapsAndComputesNextSwitch() {
        SceneScheduleRule a = rule(1L, "白班A", "DAILY", "[1,2,3,4,5,6,7]", "08:00", "14:00", "FIRE", 5L);
        SceneScheduleRule b = rule(2L, "午班B", "DAILY", "[1,2,3,4,5,6,7]", "13:00", "18:00", "FIRE", 5L);
        SceneScheduleRule c = rule(3L, "晚班C", "DAILY", "[1,2,3,4,5,6,7]", "19:00", "21:00", "FIRE", 5L);

        List<Map<String, Object>> conflicts = SceneTimeWindowEvaluator.detectOverlaps(Arrays.asList(a, b, c));
        assertEquals(1, conflicts.size());
        assertEquals("白班A", conflicts.get(0).get("ruleAName"));
        assertEquals("午班B", conflicts.get(0).get("ruleBName"));

        ZonedDateTime next = SceneTimeWindowEvaluator.nextSwitchAfter(
                Arrays.asList(a, c), ZonedDateTime.parse("2026-12-28T15:00:00+08:00"));
        assertNotNull(next);
        assertEquals(19, next.getHour());
        assertEquals(0, next.getMinute());
    }
}
