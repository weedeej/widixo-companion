package com.cutline.companion;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ProjectNotifications {
    private static final String CHANNEL = "assistant";
    private final Activity activity;
    private final ExecutorService watcher = Executors.newSingleThreadExecutor();
    private volatile long version;
    private volatile boolean background;
    private boolean requested;
    private boolean closed;

    ProjectNotifications(Activity activity) { this.activity = activity; }

    synchronized void receive(JSONObject batch, long since) {
        if (closed) return;
        long next = batch.optLong("version");
        if (since == 0) {
            version = next;
            if (!requested && Build.VERSION.SDK_INT >= 33 &&
                    activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                requested = true;
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed())
                        activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4);
                });
            }
            return;
        }
        if (next <= version) return;
        version = next;
        JSONArray events = batch.optJSONArray("events");
        if (events == null) return;
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null || !"assistant_status".equals(event.optString("type"))) continue;
            JSONObject value = event.optJSONObject("value");
            try {
                NotificationManager manager = activity.getSystemService(NotificationManager.class);
                if (value == null) {
                    manager.cancel(1);
                    continue;
                }
                if (!manager.areNotificationsEnabled()) continue;
                manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Assistant",
                        NotificationManager.IMPORTANCE_DEFAULT));
                Intent open = new Intent(activity, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent tap = PendingIntent.getActivity(activity, 0, open, PendingIntent.FLAG_IMMUTABLE);
                String title = value.optString("status") + ": " + value.optString("project");
                manager.notify(1, new Notification.Builder(activity, CHANNEL)
                        .setSmallIcon(R.drawable.widixo).setContentTitle(title)
                        .setContentIntent(tap).setAutoCancel(true).build());
            } catch (RuntimeException ignored) {
                // A permission change must not break the editor's event stream.
            }
        }
    }

    // Keep the paired event stream live while Android pauses WebView timers.
    void background(Desktop desktop) {
        background = true;
        watcher.execute(() -> {
            while (background && version > 0) {
                long since = version;
                try {
                    receive((JSONObject) desktop.events(since), since);
                } catch (Exception offline) {
                    return;
                }
            }
        });
    }

    void foreground() { background = false; }

    synchronized void close() {
        closed = true;
        background = false;
        watcher.shutdownNow();
    }
}
