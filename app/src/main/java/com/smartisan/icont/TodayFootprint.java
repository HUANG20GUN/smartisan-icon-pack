package com.smartisan.icont;

import java.util.Calendar;

/**
 * 从「足迹」壁纸的日期里挑出离今天最近的一张。
 * 纯计算，不依赖安卓环境，方便单独验证。
 */
final class TodayFootprint {

    private TodayFootprint() { }

    /**
     * @param dates 每张壁纸的日期，格式 yyyy-MM-dd，无法解析的传 null
     * @return 最合适的那张在数组里的序号；一张都解析不了时返回 -1
     */
    static int pick(String[] dates, int month, int day) {
        int best = -1;
        int bestAge = Integer.MAX_VALUE;
        for (int i = 0; i < dates.length; i++) {
            int age = age(dates[i], month, day);
            if (age >= 0 && age < bestAge) {
                bestAge = age;
                best = i;
            }
        }
        return best;
    }

    /**
     * 这张壁纸的日期距离今天过去了多少天（0 到 364）。
     * 两个日期都放在同一个平年里算，不受今年是否闰年影响。
     *
     * @return 天数；日期无法解析时返回 -1
     */
    static int age(String date, int month, int day) {
        if (date == null || date.length() != 10 || date.charAt(4) != '-' || date.charAt(7) != '-') {
            return -1;
        }
        int om;
        int od;
        try {
            om = Integer.parseInt(date.substring(5, 7));
            od = Integer.parseInt(date.substring(8, 10));
        } catch (NumberFormatException e) {
            return -1;
        }
        if (om < 1 || om > 12 || od < 1 || od > 31 || month < 1 || month > 12 || day < 1 || day > 31) {
            return -1;
        }
        Calendar a = Calendar.getInstance();
        a.clear();
        a.set(2025, om - 1, od, 0, 0, 0);
        Calendar b = Calendar.getInstance();
        b.clear();
        b.set(2025, month - 1, day, 0, 0, 0);
        long diff = b.getTimeInMillis() - a.getTimeInMillis();
        int days = (int) (diff / 86400000L);
        if (days < 0) days += 365;
        return days;
    }

    /**
     * 这张壁纸的日期离今天还有多少天，只算今天之后的（1 到 364）。
     * 用它挑出「即将到来」的足迹，数字越小越近。
     *
     * @return 天数；是今天或今天之前的、以及日期无法解析时，返回 -1
     */
    static int ahead(String date, int month, int day) {
        int age = age(date, month, day);
        return age <= 0 ? -1 : 365 - age;
    }

    /** 日期里的年份；解析不了返回 0 */
    static int year(String date) {
        if (date == null || date.length() != 10) return 0;
        try {
            return Integer.parseInt(date.substring(0, 4));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
