package com.pathiu.hosxpmonitor;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class SyncMonitorWorker extends Worker {
    private static final String CHANNEL_ID = "hosxp_sync_alerts";
    private static final String WORK_NAME = "hosxp_sync_background_monitor";
    private static final String[] TABLES = {"ovst", "vn_stat", "an_stat", "opdscreen", "opitemrece",
            "ipt", "ovstdiag", "ovst_doctor_diag", "lab_order", "lab_head", "er_regist", "patient", "person"};

    public SyncMonitorWorker(Context context, WorkerParameters parameters) {
        super(context, parameters);
    }

    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        try {
            List<DatabaseClient.SyncSource> sources = DatabaseClient.loadSyncSources(context);
            if (sources.size() < 2) return Result.success();

            Map<String, Map<String, String>> results = new LinkedHashMap<>();
            ArrayList<String> unavailable = new ArrayList<>();
            for (DatabaseClient.SyncSource source : sources) {
                try {
                    results.put(source.name, DatabaseClient.loadSyncMetrics(source.config));
                } catch (Exception exception) {
                    unavailable.add(source.name);
                }
            }

            LinkedHashMap<String, String> mismatches = new LinkedHashMap<>();
            for (String table : TABLES) {
                boolean complete = true;
                long min = Long.MAX_VALUE;
                long max = Long.MIN_VALUE;
                ArrayList<String> values = new ArrayList<>();
                for (DatabaseClient.SyncSource source : sources) {
                    Map<String, String> metrics = results.get(source.name);
                    String value = metrics == null ? null : metrics.get(table);
                    if (value == null) {
                        complete = false;
                    } else {
                        long count;
                        try {
                            count = Long.parseLong(value);
                        } catch (NumberFormatException exception) {
                            complete = false;
                            continue;
                        }
                        min = Math.min(min, count);
                        max = Math.max(max, count);
                        values.add(source.name + "=" + value);
                    }
                }
                long tolerance = "visits_today".equals(table) ? 5 : 0;
                if (complete && max - min > tolerance) {
                    String label = "visits_today".equals(table) ? "ผู้มาใช้บริการวันนี้" : table;
                    mismatches.put(table, label + " (" + String.join(", ", values) + ")");
                }
            }

            String fingerprint = "diff=" + mismatches
                    + "|offline=" + String.join(",", unavailable);
            reportStatus(context, fingerprint, mismatches, unavailable);
            return Result.success();
        } catch (Exception exception) {
            return Result.retry();
        }
    }

    private void reportStatus(Context context, String fingerprint, Map<String, String> mismatches,
                              List<String> unavailable) {
        android.content.SharedPreferences preferences = context.getSharedPreferences(
                "background_monitor", Context.MODE_PRIVATE);
        String previous = preferences.getString("last_status", "");
        if (fingerprint.equals(previous)) return;
        if (mismatches.isEmpty() && unavailable.isEmpty()) {
            preferences.edit().putString("last_status", fingerprint).apply();
            return;
        }

        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return;
        preferences.edit().putString("last_status", fingerprint).apply();

        ensureNotificationChannel(context);
        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        boolean hasDifferences = !mismatches.isEmpty();
        boolean visitsDiffer = mismatches.containsKey("visits_today");
        String title = visitsDiffer ? "ผู้มาใช้บริการต่างกันเกิน 5" :
            hasDifferences ? "พบข้อมูล Sync ไม่ตรงกัน" : "เชื่อมต่อฐานข้อมูลไม่ได้";
        ArrayList<String> lines = new ArrayList<>();
        if (hasDifferences) lines.addAll(mismatches.values());
        if (!unavailable.isEmpty()) lines.add("ขาดการเชื่อมต่อ: " + String.join(", ", unavailable));
        String message = String.join(" · ", lines);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH);
        NotificationManagerCompat.from(context).notify(1, notification.build());
    }

    private void ensureNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                        "HOSxP Sync alerts", NotificationManager.IMPORTANCE_HIGH));
            }
        }
    }

    static void schedule(Context context, int minutes) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(SyncMonitorWorker.class,
                Math.max(15, minutes), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE, request);
    }

    static void cancel(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
    }
}