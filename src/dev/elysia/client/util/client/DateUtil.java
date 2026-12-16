package dev.elysia.client.util.client;

import dev.elysia.client.util.Util;

import java.util.Calendar;

/**
 * 日期获取工具类
 * 自己维护月份和日期后缀列表，避免依赖 SimpleDateFormat 的 Locale 问题
 *
 * 缓存策略：
 * - 所有时间数据每秒刷新一次 (System.currentTimeMillis 差值判断)
 * - 首次调用触发初始化，之后直接读缓存字段，零 Calendar 对象创建
 * - 适用于每帧渲染的 HUD 水印场景，避免高频 GC
 */
public class DateUtil extends Util {

    // 1. 月份列表 (索引 1-12 对应 1-12 月)
    public static final String[] MONTHS = {
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
    };

    // 2. 日期后缀列表 (1st ~ 31st)
    //    索引 0 占位不用，索引 1-31 对应 1-31 日
    public static final String[] DAYS = {
            "",       // 占位，索引 0 不使用
            "1st",  "2nd",  "3rd",  "4th",  "5th",  "6th",  "7th",
            "8th",  "9th",  "10th", "11th", "12th", "13th", "14th",
            "15th", "16th", "17th", "18th", "19th", "20th", "21st",
            "22nd", "23rd", "24th", "25th", "26th", "27th", "28th",
            "29th", "30th", "31st"
    };

    // ==================== 缓存字段 ====================
    // 上次刷新时间戳 (毫秒)，0 表示尚未初始化
    private static long lastUpdate = 0L;

    // 缓存的具体值
    private static int cachedYear;
    private static int cachedMonth;    // 0-11
    private static int cachedDay;      // 1-31
    private static int cachedHour;     // 0-23
    private static int cachedMinute;
    private static int cachedSecond;

    // 缓存的字符串，避免每帧重复拼接
    private static String cachedMonthName = "";
    private static String cachedDayName = "";
    private static String cachedYearStr = "";
    private static String cachedTimeStr = "";
    private static String cachedFullDate = "";
    private static String cachedShortDate = "";

    /**
     * 每秒刷新一次缓存。所有 getter 首先调用此方法。
     * 使用 nanoTime 无关的 currentTimeMillis 差值，1 秒粒度足够
     */
    private static void updateIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastUpdate < 1000L && lastUpdate != 0L) {
            return;
        }
        lastUpdate = now;

        Calendar cal = Calendar.getInstance();
        cachedYear   = cal.get(Calendar.YEAR);
        cachedMonth  = cal.get(Calendar.MONTH);           // 0-11
        cachedDay    = cal.get(Calendar.DAY_OF_MONTH);    // 1-31
        cachedHour   = cal.get(Calendar.HOUR_OF_DAY);     // 0-23
        cachedMinute = cal.get(Calendar.MINUTE);
        cachedSecond = cal.get(Calendar.SECOND);

        cachedMonthName = MONTHS[cachedMonth];
        cachedDayName   = DAYS[cachedDay];
        cachedYearStr   = String.valueOf(cachedYear);
        cachedTimeStr   = String.format("%02d:%02d:%02d", cachedHour, cachedMinute, cachedSecond);
        cachedFullDate  = cachedMonthName + " " + cachedDayName + ", " + cachedYearStr + " " + cachedTimeStr;
        cachedShortDate = cachedMonthName.substring(0, 3) + " " + cachedDayName;
    }

    /**
     * 强制手动刷新缓存 (例如跨天切换、时区变更后调用)
     */
    public static void refresh() {
        lastUpdate = 0L;
        updateIfNeeded();
    }

    // ==================== 对外 API (全部走缓存) ====================

    /**
     * 获取当前月份的英文名称，例如 "December"
     */
    public static String getMonth() {
        updateIfNeeded();
        return cachedMonthName;
    }

    /**
     * 获取当前日期带后缀，例如 "11th"
     */
    public static String getDay() {
        updateIfNeeded();
        return cachedDayName;
    }

    /**
     * 获取当前年份，例如 "2026"
     */
    public static String getYear() {
        updateIfNeeded();
        return cachedYearStr;
    }

    /**
     * 获取当前小时 (24 小时制)
     */
    public static int getHour() {
        updateIfNeeded();
        return cachedHour;
    }

    /**
     * 获取当前分钟
     */
    public static int getMinute() {
        updateIfNeeded();
        return cachedMinute;
    }

    /**
     * 获取当前秒数
     */
    public static int getSecond() {
        updateIfNeeded();
        return cachedSecond;
    }

    /**
     * 获取格式化的当前时间，例如 "12:34:56"
     */
    public static String getTime() {
        updateIfNeeded();
        return cachedTimeStr;
    }

    /**
     * 获取完整日期时间字符串，例如 "December 11th, 2026 12:34:56"
     * 常用于 HUD 水印 / 客户端标题显示
     */
    public static String getFullDate() {
        updateIfNeeded();
        return cachedFullDate;
    }

    /**
     * 获取简短日期字符串，例如 "Dec 11"
     * 取月份前 3 个字母，纯英文环境安全 (不依赖 Locale)
     */
    public static String getShortDate() {
        updateIfNeeded();
        return cachedShortDate;
    }
}