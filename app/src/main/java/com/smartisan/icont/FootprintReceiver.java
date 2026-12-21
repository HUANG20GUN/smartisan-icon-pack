package com.smartisan.icont;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 足迹每日壁纸的闹钟接收器。
 * 开机 / 覆盖安装后补一次（关机那几天错过的），闹钟到点设当天的并排明天。
 * 真正的解码与设壁纸在 FootprintAuto 的后台线程里做，这里只用 goAsync 拖住进程别再被回收。
 */
public class FootprintReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (action == null) return;
        final Context c = context.getApplicationContext();

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            // 关机 / 升级会清掉闹钟，这里重新排；顺手补设一张，别让用户开机看到旧图。
            // 设壁纸要解码，是异步的，同样用 goAsync 拖住进程，设完再 finish
            if (!FootprintAuto.enabled(c)) return;
            FootprintAuto.scheduleNext(c);
            final PendingResult pr = goAsync();
            FootprintAuto.applyToday(c, false, new Runnable() {
                @Override public void run() { pr.finish(); }
            });
        } else if (FootprintAuto.ACTION_DAILY.equals(action)) {
            final PendingResult pr = goAsync();
            FootprintAuto.applyToday(c, false, new Runnable() {
                @Override public void run() {
                    FootprintAuto.scheduleNext(c);
                    FootprintWidgetProvider.refreshAll(c);
                    pr.finish();
                }
            });
        }
    }
}
