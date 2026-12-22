package br.com.forja.runtime;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Calendar;

/** Lembrete diário dos apps gerados (etapa Notificações da Forja). */
public class ReminderReceiver extends BroadcastReceiver {

    static final String CHANNEL_ID = "forja-lembretes";

    @Override
    public void onReceive(Context context, Intent intent) {
        JSONObject config = readConfig(context);
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(context, config);
            return;
        }
        showNotification(context,
                config.optString("reminderTitle", config.optString("appName", "Lembrete")),
                config.optString("reminderBody", ""));
        schedule(context, config);
    }

    static void schedule(Context context, JSONObject config) {
        if (!config.optBoolean("reminderEnabled", false)) return;
        String time = config.optString("reminderTime", "09:00");
        int hour = 9, minute = 0;
        try {
            String[] parts = time.split(":");
            hour = Integer.parseInt(parts[0]);
            minute = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {
        }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, hour);
        next.set(Calendar.MINUTE, minute);
        next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) {
            next.add(Calendar.DAY_OF_YEAR, 1);
        }
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.setAction("br.com.forja.REMINDER");
        PendingIntent pending = PendingIntent.getBroadcast(context, 7, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 31 && alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pending);
            } else {
                alarms.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pending);
            }
        } catch (Exception ignored) {
            alarms.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pending);
        }
    }

    static void showNotification(Context context, String title, String body) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Lembretes", NotificationManager.IMPORTANCE_DEFAULT);
            manager.createNotificationChannel(channel);
        }
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 8, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new android.app.Notification.Builder(context, CHANNEL_ID)
                : new android.app.Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(body))
                .setContentIntent(pending)
                .setAutoCancel(true);
        manager.notify((int) (System.currentTimeMillis() % 100000), builder.build());
    }

    static JSONObject readConfig(Context context) {
        try (InputStream in = context.getAssets().open("forja/config.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return new JSONObject(out.toString("UTF-8"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}
