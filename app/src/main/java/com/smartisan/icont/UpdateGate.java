package com.smartisan.icont;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * 启动时的更新提醒：查到比当前版本新就弹一张与全局同风格的卡片，
 * 用户可选「下载并安装」或「稍后」。选稍后则同一版本 24 小时内不再自动打扰，
 * 「我的 → 检查更新」随时还能手动弹。
 */
final class UpdateGate {

    private UpdateGate() {}

    private static final String PREF = "update_gate";
    private static final long QUIET = 24L * 60 * 60 * 1000;
    private static boolean asked;

    static void maybe(final Activity a) {
        if (asked || a == null || a.isFinishing()) return;
        // 「我的 → 自动检查更新」关掉后，启动就不再打扰；手动检查走 MineActivity，不看这个开关
        if (!Updater.autoCheck(a)) return;
        asked = true;
        final SharedPreferences sp = a.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        Updater.check(new Updater.OnCheck() {
            @Override public void done(final Updater.Release r, String error) {
                // 查不到就按没有更新处理，不打扰
                if (r == null || a.isFinishing()) return;
                if (!Updater.newer(r.version(), Updater.currentVersion(a))) return;
                String tag = sp.getString("later_tag", "");
                long at = sp.getLong("later_at", 0);
                if (r.tag.equals(tag) && System.currentTimeMillis() - at < QUIET) return;
                UpdateCard.show(a, r, new Runnable() {
                    @Override public void run() {
                        sp.edit().putString("later_tag", r.tag)
                                .putLong("later_at", System.currentTimeMillis()).apply();
                    }
                });
            }
        });
    }
}
