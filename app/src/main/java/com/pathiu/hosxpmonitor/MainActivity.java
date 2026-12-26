package com.pathiu.hosxpmonitor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.view.ViewGroup;
import android.content.pm.PackageManager;
import androidx.core.content.ContextCompat;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int NOTIFICATION_PERMISSION_REQUEST = 741;
    private static final int INK = Color.rgb(25, 43, 40);
    private static final int MUTED = Color.rgb(100, 116, 111);
    private static final int PAPER = Color.rgb(244, 247, 245);
    private static final int TEAL = Color.rgb(68, 205, 158);
    private static final int BLUE = Color.rgb(83, 160, 244);
    private static final int DASH_BG = Color.rgb(17, 19, 23);
    private static final int DASH_PANEL = Color.rgb(30, 34, 41);
    private static final int DASH_BORDER = Color.rgb(79, 87, 99);
    private static final int DASH_TEXT = Color.rgb(229, 232, 238);
    private static final int DASH_MUTED = Color.rgb(190, 198, 210);

    private String currentDashboard;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoRefresh = () -> {
        if (currentDashboard != null) loadDashboard(currentDashboard);
    };
    private LinearLayout root;
    private Switch backgroundMonitorSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showHome();
    }

    private void showHome() {
        currentDashboard = null;
        mainHandler.removeCallbacks(autoRefresh);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(30), dp(24), dp(24));
        root.setBackgroundColor(DASH_BG);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        logo.setContentDescription("Hosxp Data Sync icon");
        heading.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView brand = text("PATHIU HOSPITAL", 13, DASH_MUTED, true);
        brand.setPadding(dp(10), 0, 0, 0);
        heading.addView(brand, new LinearLayout.LayoutParams(0, dp(42), 1));
        Button help = dashboardIconButton("?", "วิธีใช้");
        help.setOnClickListener(view -> showHelp());
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        helpParams.setMargins(0, 0, dp(8), 0);
        heading.addView(help, helpParams);
        Button settings = dashboardIconButton("⚙", "ตั้งค่าฐานข้อมูล");
        settings.setOnClickListener(view -> showSettings());
        heading.addView(settings, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(heading);

        TextView title = text("Hosxp Data\nSync", 36, DASH_TEXT, true);
        title.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.setMargins(0, dp(28), 0, dp(8));
        root.addView(title, titleParams);

        TextView caption = text("ปะทิว  ·  MySQL", 14, DASH_MUTED, false);
        root.addView(caption);

        View divider = new View(this);
        divider.setBackgroundColor(DASH_BORDER);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
        dividerParams.setMargins(0, dp(24), 0, dp(18));
        root.addView(divider, dividerParams);

        addDashboardButton("01", "HOSxP Data Sync Status", "จำนวนข้อมูลในตารางหลัก", "sync", TEAL);
        addDashboardButton("02", "OPD Pathiu", "ยอดผู้ป่วยและสถิติโรงพยาบาล", "opd", BLUE);
        addBackgroundMonitorControl(root);

        DatabaseClient.Config config = DatabaseClient.load(this);
        String connection = config.host.isEmpty() ? "ยังไม่ได้ตั้งค่าฐานข้อมูล  ·  แตะ ⚙ เพื่อตั้งค่า"
            : "MySQL  ·  " + config.host + ":" + config.port + "/" + config.database;
        TextView connectionStatus = text(connection, 12, DASH_MUTED, false);
        LinearLayout.LayoutParams connectionParams = new LinearLayout.LayoutParams(-1, -2);
        connectionParams.setMargins(0, dp(18), 0, 0);
        root.addView(connectionStatus, connectionParams);
        root.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(developerBadge());
        ScrollView homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true);
        homeScroll.setClipToPadding(false);
        homeScroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        setContentView(homeScroll);
        animateChildren(root);
    }

    private LinearLayout developerBadge() {
        LinearLayout badge = new LinearLayout(this);
        badge.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageView portrait = new ImageView(this);
        portrait.setImageResource(R.drawable.ic_developer);
        portrait.setContentDescription("ผู้พัฒนา");
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(dp(36), dp(36));
        imageParams.setMargins(dp(8), 0, 0, 0);
        TextView name = text("ผู้พัฒนา\nนายทศพร งามเถื่อน", 11, DASH_MUTED, false);
        name.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        badge.addView(name);
        badge.addView(portrait, imageParams);
        return badge;
    }

    private void addBackgroundMonitorControl(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(background(DASH_PANEL, dp(8), DASH_BORDER));
        TextView heading = text("แจ้งเตือน Sync เบื้องหลัง", 14, DASH_TEXT, true);
        card.addView(heading);
        TextView detail = text("ตรวจจำนวนข้อมูล Master/Slave แม้ปิดหน้าแอป และแจ้งเมื่อค่าต่างหรือขาดการเชื่อมต่อ",
                11, DASH_MUTED, false);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.setMargins(0, dp(4), 0, dp(8));
        card.addView(detail, detailParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView intervalLabel = text(backgroundInterval() + " นาที", 13, DASH_TEXT, true);
        controls.addView(intervalLabel, new LinearLayout.LayoutParams(0, -2, 1));
        Button interval = dashboardIconButton("รอบ ▾", "เลือกรอบตรวจเบื้องหลัง");
        interval.setTextSize(12);
        interval.setOnClickListener(view -> showBackgroundIntervalMenu(interval, intervalLabel));
        controls.addView(interval, new LinearLayout.LayoutParams(dp(92), dp(42)));
        backgroundMonitorSwitch = new Switch(this);
        backgroundMonitorSwitch.setText("เปิด");
        backgroundMonitorSwitch.setTextColor(DASH_TEXT);
        backgroundMonitorSwitch.setTextSize(12);
        backgroundMonitorSwitch.setChecked(backgroundMonitorEnabled());
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-2, dp(48));
        switchParams.setMargins(dp(8), 0, 0, 0);
        controls.addView(backgroundMonitorSwitch, switchParams);
        backgroundMonitorSwitch.setOnCheckedChangeListener((button, enabled) -> {
            if (enabled && Build.VERSION.SDK_INT >= 33
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        NOTIFICATION_PERMISSION_REQUEST);
                return;
            }
            setBackgroundMonitoring(enabled);
        });
        card.addView(controls);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(8), 0, 0);
        parent.addView(card, params);
    }

    private boolean backgroundMonitorEnabled() {
        return getSharedPreferences("background_monitor", MODE_PRIVATE).getBoolean("enabled", false);
    }

    private int backgroundInterval() {
        return getSharedPreferences("background_monitor", MODE_PRIVATE).getInt("interval_minutes", 15);
    }

    private void setBackgroundMonitoring(boolean enabled) {
        getSharedPreferences("background_monitor", MODE_PRIVATE).edit()
                .putBoolean("enabled", enabled)
                .putString("last_status", "")
                .apply();
        if (enabled) SyncMonitorWorker.schedule(this, backgroundInterval());
        else SyncMonitorWorker.cancel(this);
    }

    private void showBackgroundIntervalMenu(View anchor, TextView label) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int[] options = {15, 30, 60};
        for (int index = 0; index < options.length; index++) {
            menu.getMenu().add(0, options[index], index, options[index] + " นาที");
        }
        menu.setOnMenuItemClickListener(item -> {
            int minutes = item.getItemId();
            getSharedPreferences("background_monitor", MODE_PRIVATE).edit()
                    .putInt("interval_minutes", minutes).apply();
            label.setText(minutes + " นาที");
            if (backgroundMonitorEnabled()) SyncMonitorWorker.schedule(this, minutes);
            return true;
        });
        menu.show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST && backgroundMonitorSwitch != null) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            backgroundMonitorSwitch.setChecked(granted);
            setBackgroundMonitoring(granted);
            if (!granted) showMessage("ต้องอนุญาตการแจ้งเตือน", "เปิด Notifications ให้ Hosxp Data Sync ใน Android Settings");
        }
    }

    private void showHelp() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(8));
        TextView instructions = text("เริ่มต้น\n"
                + "1. แตะปุ่มตั้งค่า แล้วกรอก Host, Port, Database, Username และ Password\n"
                + "2. กดทดสอบการเชื่อมต่อ แล้วกดบันทึก\n\n"
                + "OPD Pathiu\nดูยอดผู้มาใช้บริการวันนี้ ค่าใช้จ่าย การวินิจฉัย สิทธิ์ ห้องตรวจ หอผู้ป่วย และ TOP 10 ยา\n\n"
                + "HOSxP Data Sync Status\nเพิ่ม Master/Slave ได้จากปุ่มจัดการฐานบนหน้าสถานะ ระบบจะเทียบจำนวนข้อมูลและแสดงผลต่างเป็นสีแดง\n\n"
                + "รีเฟรชอัตโนมัติ\nเลือกช่วงเวลาได้จากปุ่มนาทีบนแถบด้านบนของ dashboard\n\n"
                + "แจ้งเตือนเบื้องหลัง\nเปิดสวิตช์บนหน้าแรก ระบบตรวจได้ทุก 15 หรือ 30 นาที แม้ปิดหน้าแอป โดย Android อาจเลื่อนเวลาตรวจเพื่อประหยัดแบตเตอรี่\n\n"
                + "เชื่อมต่อฐานข้อมูลผ่าน LAN/VPN เท่านั้น และควรใช้บัญชี MySQL แบบอ่านอย่างเดียว",
                13, INK, false);
        content.addView(instructions);
        LinearLayout.LayoutParams developerParams = new LinearLayout.LayoutParams(-1, -2);
        developerParams.setMargins(0, dp(18), 0, 0);
        content.addView(developerBadge(), developerParams);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        new AlertDialog.Builder(this)
                .setTitle("วิธีใช้ Hosxp Data Sync")
                .setView(scroll)
                .setPositiveButton("ปิด", null)
                .show();
    }

    private void addDashboardButton(String number, String title, String subtitle,
                                    String dashboard, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(background(DASH_PANEL, dp(8), DASH_BORDER));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView index = text(number, 13, accent, true);
        row.addView(index, new LinearLayout.LayoutParams(dp(42), -2));
        TextView name = text(title, 17, DASH_TEXT, true);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = text("›", 28, accent, false);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(26), dp(30)));
        card.addView(row);

        TextView detail = text(subtitle, 13, DASH_MUTED, false);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.setMargins(dp(42), dp(8), 0, 0);
        card.addView(detail, detailParams);
        card.setOnClickListener(view -> loadDashboard(dashboard));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.setMargins(0, 0, 0, dp(12));
        root.addView(card, cardParams);
    }

    private void loadDashboard(String dashboard) {
        if ("sync".equals(dashboard)) {
            loadSyncDashboard();
            return;
        }
        DatabaseClient.Config config;
        try {
            config = DatabaseClient.load(this);
        } catch (RuntimeException exception) {
            showMessage("อ่านค่าฐานข้อมูลไม่ได้", "กรุณาตั้งค่าการเชื่อมต่อใหม่");
            showSettings();
            return;
        }
        if (config.host.isEmpty() || config.password.isEmpty()) {
            showSettings();
            return;
        }

        currentDashboard = dashboard;
        String title = "OPD Pathiu";
        showLoading(title);
        executor.execute(() -> {
            try {
                Map<String, String> metrics = DatabaseClient.loadOpdMetrics(config);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && dashboard.equals(currentDashboard)) {
                        showOpdDashboard(title, metrics);
                        scheduleAutoRefresh();
                    }
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && dashboard.equals(currentDashboard)) {
                        showConnectionError(title, dashboard, DatabaseClient.describeConnectionError(exception));
                        scheduleAutoRefresh();
                    }
                });
            }
        });
    }

    private void loadSyncDashboard() {
        List<DatabaseClient.SyncSource> sources;
        try {
            sources = DatabaseClient.loadSyncSources(this);
        } catch (Exception exception) {
            showMessage("อ่านรายการฐานข้อมูลไม่ได้", "เปิดตั้งค่า Sync แล้วบันทึกรายการฐานข้อมูลใหม่");
            return;
        }
        if (sources.isEmpty()) {
            showSyncSourceManager();
            return;
        }

        currentDashboard = "sync";
        String title = "MASTER SLAVE Sync Status";
        Map<String, Map<String, String>> results = new ConcurrentHashMap<>();
        for (DatabaseClient.SyncSource source : sources) {
            results.put(source.name, java.util.Collections.singletonMap("__loading", "กำลังเชื่อมต่อ"));
        }
        showSyncComparison(title, sources, results);
        AtomicInteger remaining = new AtomicInteger(sources.size());
        for (DatabaseClient.SyncSource source : sources) {
            executor.execute(() -> {
                try {
                    results.put(source.name, DatabaseClient.loadSyncMetrics(source.config));
                } catch (Exception exception) {
                    results.put(source.name, java.util.Collections.singletonMap(
                            "__error", DatabaseClient.describeConnectionError(exception)));
                }
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && "sync".equals(currentDashboard)) {
                        showSyncComparison(title, sources, results);
                        if (remaining.decrementAndGet() == 0) scheduleAutoRefresh();
                    }
                });
            });
        }
    }

    private void showSyncSourceManager() {
        currentDashboard = "sync_manager";
        mainHandler.removeCallbacks(autoRefresh);
        List<DatabaseClient.SyncSource> sources;
        try {
            sources = DatabaseClient.loadSyncSources(this);
        } catch (Exception exception) {
            sources = new ArrayList<>();
        }
        final int nextSourceNumber = sources.size() + 1;

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(16));
        root.setBackgroundColor(PAPER);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = iconButton("‹", "กลับไปหน้าสถานะ");
        back.setOnClickListener(view -> backFromSyncManager());
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = text("ฐานข้อมูล Sync", 17, INK, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(12), 0, dp(12));
        for (int index = 0; index < sources.size(); index++) {
            DatabaseClient.SyncSource source = sources.get(index);
            final int sourceIndex = index;
            LinearLayout card = section(source.name);
            card.addView(text(source.config.host + ":" + source.config.port + "/"
                    + source.config.database, 12, MUTED, false));
            LinearLayout actions = new LinearLayout(this);
            Button edit = actionButton("แก้ไข");
            edit.setOnClickListener(view -> showSyncSourceForm(source, sourceIndex));
            actions.addView(edit, new LinearLayout.LayoutParams(0, dp(46), 1));
            Button remove = actionButton("ลบ");
            remove.setOnClickListener(view -> new AlertDialog.Builder(this)
                    .setTitle("ลบ " + source.name + "?")
                    .setMessage("ค่าการเชื่อมต่อของฐานนี้จะถูกลบจากอุปกรณ์")
                    .setNegativeButton("ยกเลิก", null)
                    .setPositiveButton("ลบ", (dialog, which) -> {
                        try {
                            List<DatabaseClient.SyncSource> updated = DatabaseClient.loadSyncSources(this);
                            updated.remove(sourceIndex);
                            DatabaseClient.saveSyncSources(this, updated);
                            showSyncSourceManager();
                        } catch (Exception exception) {
                            showMessage("ลบไม่ได้", "บันทึกรายการฐานข้อมูลไม่สำเร็จ");
                        }
                    }).show());
            LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(dp(84), dp(46));
            removeParams.setMargins(dp(8), 0, 0, 0);
            actions.addView(remove, removeParams);
            LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
            actionsParams.setMargins(0, dp(8), 0, 0);
            card.addView(actions, actionsParams);
            list.addView(card);
        }
        if (sources.isEmpty()) list.addView(text("ยังไม่มีฐานข้อมูล เพิ่ม Master หรือ Slave เพื่อเริ่มเปรียบเทียบ", 14, MUTED, false));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        Button add = actionButton("＋  เพิ่มฐานข้อมูล");
        add.setOnClickListener(view -> showSyncSourceForm(null, -1));
        root.addView(add, new LinearLayout.LayoutParams(-1, dp(52)));
        setContentView(root);
    }

    private void backFromSyncManager() {
        try {
            if (DatabaseClient.loadSyncSources(this).isEmpty()) showHome();
            else loadSyncDashboard();
        } catch (Exception exception) {
            showHome();
        }
    }

    private void showSyncSourceForm(DatabaseClient.SyncSource existing, int editIndex) {
        List<DatabaseClient.SyncSource> sources;
        try {
            sources = DatabaseClient.loadSyncSources(this);
        } catch (Exception exception) {
            sources = new ArrayList<>();
        }
        final int nextSourceNumber = sources.size() + 1;
        DatabaseClient.Config seed;
        if (existing != null) {
            seed = existing.config;
        } else if (!sources.isEmpty()) {
            seed = sources.get(0).config;
        } else {
            seed = DatabaseClient.load(this);
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(4), dp(16), dp(4));
        EditText nameInput = addSettingField(form, "ชื่อเครื่อง", "เช่น Master, Slave 1, Slave 2",
                "ชื่อที่ใช้แสดง", InputType.TYPE_CLASS_TEXT,
            existing == null ? (sources.isEmpty() ? "Master" : "Slave " + sources.size()) : existing.name);
        EditText hostInput = addSettingField(form, "Host / IP", "IP ของ MySQL เครื่องนี้",
                "เช่น 192.168.1.253", InputType.TYPE_CLASS_TEXT,
                existing == null ? "" : seed.host);
        EditText portInput = addSettingField(form, "Port", "พอร์ต MySQL", "3306",
                InputType.TYPE_CLASS_NUMBER, seed.port.isEmpty() ? "3306" : seed.port);
        EditText databaseInput = addSettingField(form, "Database", "ชื่อฐานข้อมูล",
                "hos", InputType.TYPE_CLASS_TEXT, seed.database.isEmpty() ? "hos" : seed.database);
        EditText usernameInput = addSettingField(form, "Username", "บัญชี MySQL ของเครื่องนี้",
                "pth", InputType.TYPE_CLASS_TEXT, seed.username);
        EditText passwordInput = addSettingField(form, "Password", "เว้นว่างเพื่อใช้รหัสที่คัดลอกจากฐานแรก",
                "รหัสผ่าน", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, "");
        CheckBox tls = new CheckBox(this);
        tls.setText("ใช้ TLS (แนะนำ)");
        tls.setChecked(seed.useTls);
        form.addView(tls);
        TextView status = text("ค่ารหัสผ่านถูกเก็บแบบเข้ารหัส", 12, MUTED, false);
        LinearLayout testRow = new LinearLayout(this);
        testRow.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar testSpinner = new ProgressBar(this);
        testSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));
        testSpinner.setVisibility(View.GONE);
        testRow.addView(testSpinner, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout.LayoutParams testStatusParams = new LinearLayout.LayoutParams(0, -2, 1);
        testStatusParams.setMargins(dp(8), 0, 0, 0);
        testRow.addView(status, testStatusParams);
        form.addView(testRow);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        DatabaseClient.Config previous = seed;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "เพิ่มฐานข้อมูล" : "แก้ไข " + existing.name)
                .setView(scroll)
                .setNegativeButton("ยกเลิก", null)
                .setPositiveButton("บันทึก", (closed, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) name = "Database " + nextSourceNumber;
                    String password = passwordInput.getText().toString();
                    if (password.isEmpty()) password = previous.password;
                    DatabaseClient.Config config = new DatabaseClient.Config(
                            hostInput.getText().toString().trim(), portInput.getText().toString().trim(),
                            databaseInput.getText().toString().trim(), usernameInput.getText().toString().trim(),
                            password, tls.isChecked());
                    try {
                        List<DatabaseClient.SyncSource> updated = DatabaseClient.loadSyncSources(this);
                        for (int index = 0; index < updated.size(); index++) {
                            if (index != editIndex && updated.get(index).name.equalsIgnoreCase(name)) {
                                showMessage("ชื่อซ้ำ", "กรุณาใช้ชื่อฐานข้อมูลที่ไม่ซ้ำกัน");
                                return;
                            }
                        }
                        DatabaseClient.SyncSource source = new DatabaseClient.SyncSource(name, config);
                        if (editIndex >= 0 && editIndex < updated.size()) updated.set(editIndex, source);
                        else updated.add(source);
                        DatabaseClient.saveSyncSources(this, updated);
                        showSyncSourceManager();
                    } catch (Exception exception) {
                        showMessage("บันทึกไม่ได้", "ตรวจค่าที่กรอกแล้วลองใหม่");
                    }
                })
                .setNeutralButton("ทดสอบ", (closed, which) -> { })
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            String password = passwordInput.getText().toString();
            if (password.isEmpty()) password = previous.password;
            DatabaseClient.Config config = new DatabaseClient.Config(
                    hostInput.getText().toString().trim(), portInput.getText().toString().trim(),
                    databaseInput.getText().toString().trim(), usernameInput.getText().toString().trim(),
                    password, tls.isChecked());
            status.setText("กำลังทดสอบ…");
            testSpinner.setVisibility(View.VISIBLE);
            view.setEnabled(false);
            executor.execute(() -> {
                try {
                    DatabaseClient.testConnection(config);
                    runOnUiThread(() -> {
                        if (dialog.isShowing()) {
                            status.setText("เชื่อมต่อสำเร็จ");
                            status.setTextColor(TEAL);
                            testSpinner.setVisibility(View.GONE);
                            view.setEnabled(true);
                        }
                    });
                } catch (Exception exception) {
                    String detail = DatabaseClient.describeConnectionError(exception);
                    runOnUiThread(() -> {
                        if (dialog.isShowing()) {
                            status.setText("เชื่อมต่อไม่ได้: " + detail);
                            status.setTextColor(Color.rgb(174, 66, 53));
                            testSpinner.setVisibility(View.GONE);
                            view.setEnabled(true);
                        }
                    });
                }
            });
        }));
        dialog.show();
    }

    private void showSyncComparison(String title, List<DatabaseClient.SyncSource> sources,
                                    Map<String, Map<String, String>> results) {
        currentDashboard = "sync";
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DASH_BG);
        root.setPadding(dp(12), dp(8), dp(12), 0);
        addDashboardHeader(title);

        ScrollView verticalScroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(20));
        content.addView(text("สถานะล่าสุด  ·  " + updateTime(), 12, DASH_MUTED, false));
        ArrayList<String> rows = new ArrayList<>();
        rows.add("visits_today");
        rows.add("__section:Replication");
        rows.add("Master log file");
        rows.add("Master log position");
        rows.add("__section:COUNT-MASTER");
        String[] tables = {"ovst", "vn_stat", "an_stat", "opdscreen", "opitemrece", "ipt",
                "ovstdiag", "ovst_doctor_diag", "lab_order", "lab_head", "er_regist", "patient", "person"};
        java.util.Collections.addAll(rows, tables);
        addComparisonTable(content, sources, results, rows.toArray(new String[0]), false);
        verticalScroll.addView(content);
        root.addView(verticalScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        animateChildren(content);
    }

    private void addComparisonTable(LinearLayout parent, List<DatabaseClient.SyncSource> sources,
                                   Map<String, Map<String, String>> results, String[] rows,
                                   boolean logRows) {
        HorizontalScrollView horizontalScroll = new HorizontalScrollView(this);
        horizontalScroll.setHorizontalScrollBarEnabled(true);
        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        String firstColumn = rows.length == 1 && "visits_today".equals(rows[0])
            ? "ผู้มาใช้บริการวันนี้" : logRows ? "Replication" : "Table";
        addTableCell(header, firstColumn, dp(126), true, DASH_TEXT);
        for (DatabaseClient.SyncSource source : sources) {
            LinearLayout sourceHeader = new LinearLayout(this);
            sourceHeader.setOrientation(LinearLayout.VERTICAL);
            sourceHeader.setPadding(dp(6), dp(4), dp(6), dp(4));
            sourceHeader.addView(text(source.name, 12, DASH_TEXT, true));
            sourceHeader.addView(text(source.config.host, 10, DASH_MUTED, false));
            Map<String, String> sourceMetrics = results.get(source.name);
            boolean connected = sourceMetrics != null && !sourceMetrics.containsKey("__error");
            if (sourceMetrics != null && sourceMetrics.containsKey("__loading")) {
                LinearLayout loading = new LinearLayout(this);
                loading.setGravity(Gravity.CENTER_VERTICAL);
                ProgressBar spinner = new ProgressBar(this);
                spinner.setIndeterminate(true);
                spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BLUE));
                loading.addView(spinner, new LinearLayout.LayoutParams(dp(14), dp(14)));
                TextView loadingText = text("กำลังโหลด", 10, DASH_MUTED, true);
                LinearLayout.LayoutParams loadingTextParams = new LinearLayout.LayoutParams(-2, -2);
                loadingTextParams.setMargins(dp(4), 0, 0, 0);
                loading.addView(loadingText, loadingTextParams);
                sourceHeader.addView(loading);
            } else {
                sourceHeader.addView(text(connected ? "● เชื่อมต่อแล้ว" : "● ขาดการเชื่อมต่อ",
                        10, connected ? TEAL : Color.rgb(255, 105, 105), true));
            }
            header.addView(sourceHeader, new LinearLayout.LayoutParams(dp(128), dp(70)));
        }
        table.addView(header);

        for (String rowName : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (rowName.startsWith("__section:")) {
                addTableCell(row, rowName.substring("__section:".length()), dp(126), true, DASH_TEXT);
                for (int index = 0; index < sources.size(); index++) {
                    addTableCell(row, "", dp(128), false, DASH_TEXT);
                }
                table.addView(row);
                View sectionDivider = new View(this);
                sectionDivider.setBackgroundColor(DASH_BORDER);
                table.addView(sectionDivider, new LinearLayout.LayoutParams(-1, dp(1)));
                continue;
            }
                addTableCell(row, "visits_today".equals(rowName) ? "วันนี้" : rowName,
                    dp(126), true, DASH_TEXT);
            String firstValue = null;
            boolean valuesMatch = true;
            boolean hasAllValues = true;
            ArrayList<String> rowValues = new ArrayList<>();
            for (DatabaseClient.SyncSource source : sources) {
                Map<String, String> metrics = results.get(source.name);
                String value = metrics == null ? null : metrics.get(rowName);
                if (metrics != null && metrics.containsKey("__error")) value = "เชื่อมต่อไม่ได้";
                rowValues.add(value);
                if (value == null || "เชื่อมต่อไม่ได้".equals(value)) {
                    hasAllValues = false;
                } else if (firstValue == null) {
                    firstValue = value;
                } else if (!firstValue.equals(value)) {
                    valuesMatch = false;
                }
                }
                for (String value : rowValues) {
                    int color = "เชื่อมต่อไม่ได้".equals(value) ? Color.rgb(255, 105, 105)
                        : !hasAllValues || value == null ? DASH_MUTED
                        : valuesMatch ? TEAL : Color.rgb(255, 105, 105);
                addTableCell(row, value == null ? "—" : formatValue(value), dp(128), false, color);
            }
            table.addView(row);
            View divider = new View(this);
            divider.setBackgroundColor(Color.rgb(225, 232, 227));
            table.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        horizontalScroll.addView(table);
        parent.addView(horizontalScroll);

        if (!logRows) {
            for (DatabaseClient.SyncSource source : sources) {
                Map<String, String> metrics = results.get(source.name);
                if (metrics != null && metrics.containsKey("__error")) {
                    TextView error = text(source.name + ": " + metrics.get("__error"), 12,
                            Color.rgb(255, 105, 105), false);
                    parent.addView(error);
                }
            }
        }
    }

    private void addTableCell(LinearLayout row, String value, int width, boolean label, int color) {
        row.addView(tableCell(value, label, color), new LinearLayout.LayoutParams(width, dp(42)));
    }

    private TextView tableCell(String value, boolean label, int color) {
        TextView cell = text(value, 12, color, label);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setMaxLines(2);
        cell.setPadding(dp(6), dp(4), dp(6), dp(4));
        return cell;
    }

    private void showLoading(String title) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(16), dp(24), dp(24));
        root.setBackgroundColor(DASH_BG);
        addDashboardHeader(title);
        LinearLayout loading = new LinearLayout(this);
        loading.setOrientation(LinearLayout.VERTICAL);
        loading.setGravity(Gravity.CENTER);
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));
        loading.addView(spinner, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView label = text("กำลังอ่านข้อมูลจากฐานข้อมูล…", 15, DASH_TEXT, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-2, -2);
        labelParams.setMargins(0, dp(12), 0, 0);
        loading.addView(label, labelParams);
        root.addView(loading, new LinearLayout.LayoutParams(-1, 0, 1));
        animateChildren(loading);
        setContentView(root);
    }

    private void showOpdDashboard(String title, Map<String, String> metrics) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DASH_BG);
        root.setPadding(dp(20), dp(12), dp(20), 0);
        addDashboardHeader(title);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(10), 0, dp(24));

        TextView connection = text("● เชื่อมต่อฐานข้อมูล  ·  อัปเดต " + updateTime(), 12, TEAL, true);
        LinearLayout.LayoutParams connectionParams = new LinearLayout.LayoutParams(-1, dp(32));
        list.addView(connection, connectionParams);

        LinearLayout totals = new LinearLayout(this);
        totals.setOrientation(LinearLayout.HORIZONTAL);
        String[] totalKeys = {"visits_today", "ค่าใช้จ่าย OPD วันนี้", "ค่าใช้จ่าย IPD วันนี้",
                "IPD รับใหม่", "รวม Admit เดือนนี้"};
        String[] totalLabels = {"ผู้มาใช้บริการวันนี้", "ค่าใช้จ่าย OPD วันนี้", "ค่าใช้จ่าย IPD วันนี้",
            "IPD รับใหม่", "รวม Admit เดือนนี้"};
        int[] totalColors = {Color.rgb(87, 148, 242), Color.rgb(115, 191, 105),
                Color.rgb(193, 113, 220), Color.rgb(50, 116, 217), Color.rgb(230, 111, 37)};
        for (int index = 0; index < totalLabels.length; index++) {
            String label = totalLabels[index];
            addOpdTile(totals, label, metrics.get(totalKeys[index]), totalColors[index]);
        }
        HorizontalScrollView totalScroll = new HorizontalScrollView(this);
        totalScroll.setHorizontalScrollBarEnabled(false);
        totalScroll.addView(totals);
        list.addView(totalScroll);

        addOpdStatusPair(list, metrics, "Diag ครบ", "Diag ไม่ครบ");
        addOpdStatusPair(list, metrics, "Authen Code ครบ", "Authen Code ไม่ครบ");
        addOpdStatusPair(list, metrics, "Claim Code เบิกจ่ายครบ", "Claim Code เบิกจ่ายไม่ครบ");
        addBarSection(list, metrics, "OPD", "จำนวนผู้รับบริการแยก OPD");
        addBarSection(list, metrics, "จำนวนผู้รับบริการ ตามห้องตรวจ", "จำนวนผู้รับบริการ ตามห้องตรวจ");
        addBarSection(list, metrics, "จำนวนผู้รับบริการ ตามสิทธิ์", "จำนวนผู้รับบริการ ตามสิทธิ์");
        addBarSection(list, metrics, "ผู้ป่วยในตามหอผู้ป่วย", "จำนวนผู้ป่วยในตามตึก");
        addMetricSection(list, metrics, "OPD TOP 10 DRUG");
        addMetricSection(list, metrics, "TOP Doctor DxTxt");

        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        animateChildren(list);
    }

    private void addOpdTile(LinearLayout row, String label, String value, int accent) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(12), dp(10), dp(12), dp(10));
        tile.setBackground(background(DASH_PANEL, dp(8), DASH_BORDER));
        tile.addView(text(label, 12, DASH_MUTED, true));
        TextView number = text(formatValue(value == null ? "0" : value), 22, accent, true);
        number.setGravity(Gravity.CENTER);
        tile.addView(number, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(148), dp(94));
        params.setMargins(0, 0, dp(8), dp(4));
        row.addView(tile, params);
    }

    private void addOpdStatusPair(LinearLayout list, Map<String, String> metrics,
                                  String leftLabel, String rightLabel) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addOpdTile(row, leftLabel, metrics.get(leftLabel), TEAL);
        addOpdTile(row, rightLabel, metrics.get(rightLabel), Color.rgb(190, 58, 67));
        list.addView(row);
    }

    private void addBarSection(LinearLayout list, Map<String, String> metrics,
                               String prefix, String title) {
        LinearLayout section = opdSection(title);
        int maxValue = 0;
        ArrayList<Map.Entry<String, String>> values = new ArrayList<>();
        for (Map.Entry<String, String> entry : metrics.entrySet()) {
            if (entry.getKey().startsWith(prefix + " · ")) {
                values.add(entry);
                maxValue = Math.max(maxValue, parseInt(entry.getValue()));
            }
        }
        if (values.isEmpty()) {
            section.addView(text("ไม่มีข้อมูล", 13, DASH_MUTED, false));
        } else {
            for (Map.Entry<String, String> entry : values) {
                addBarRow(section, entry.getKey().substring(prefix.length() + 3),
                        entry.getValue(), maxValue, BLUE);
            }
        }
        list.addView(section);
    }

    private void addMetricSection(LinearLayout list, Map<String, String> metrics, String title) {
        LinearLayout section = opdSection(title);
        ArrayList<Map.Entry<String, String>> values = new ArrayList<>();
        int maxValue = 0;
        for (Map.Entry<String, String> entry : metrics.entrySet()) {
            if (entry.getKey().startsWith(title + " · ")) {
                values.add(entry);
                maxValue = Math.max(maxValue, parseInt(entry.getValue()));
            }
        }
        String singleValue = metrics.get(title);
        if (singleValue != null) addPlainMetricRow(section, title, singleValue, TEAL);
        for (Map.Entry<String, String> entry : values) {
            addBarRow(section, entry.getKey().substring(title.length() + 3),
                    entry.getValue(), maxValue, BLUE);
        }
        if (singleValue == null && values.isEmpty()) section.addView(text("ไม่มีข้อมูล", 13, DASH_MUTED, false));
        list.addView(section);
    }

    private void addPlainMetricRow(LinearLayout parent, String label, String value, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(label, 12, MUTED, false);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(formatValue(value), 20, color, true));
        parent.addView(row, new LinearLayout.LayoutParams(-1, dp(34)));
    }

    private LinearLayout opdSection(String title) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(12), dp(12), dp(12), dp(8));
        section.setBackground(background(DASH_PANEL, dp(8), DASH_BORDER));
        TextView heading = text(title, 14, DASH_TEXT, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.setMargins(0, 0, 0, dp(8));
        section.addView(heading, headingParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(8));
        section.setLayoutParams(params);
        return section;
    }

    private LinearLayout section(String title) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(12), dp(12), dp(12), dp(8));
        section.setBackground(background(Color.WHITE, dp(8), Color.rgb(225, 232, 227)));
        TextView heading = text(title, 14, INK, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.setMargins(0, 0, 0, dp(8));
        section.addView(heading, headingParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(8));
        section.setLayoutParams(params);
        return section;
    }

    private void addBarRow(LinearLayout section, String label, String rawValue, int maxValue, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(label, 12, DASH_MUTED, false);
        row.addView(name, new LinearLayout.LayoutParams(dp(120), -2));
        android.widget.FrameLayout track = new android.widget.FrameLayout(this);
        track.setBackground(background(Color.rgb(42, 45, 51), dp(4), Color.rgb(42, 45, 51)));
        View bar = new View(this);
        bar.setBackground(background(color, dp(4), color));
        android.widget.FrameLayout.LayoutParams barParams = new android.widget.FrameLayout.LayoutParams(
                Math.max(dp(4), dp(150) * parseInt(rawValue) / Math.max(1, maxValue)), dp(12));
        track.addView(bar, barParams);
        row.addView(track, new LinearLayout.LayoutParams(0, dp(16), 1));
        TextView value = text(formatValue(rawValue), 13, Color.rgb(193, 113, 220), true);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.addView(value, new LinearLayout.LayoutParams(dp(42), -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(28));
        row.setLayoutParams(params);
        section.addView(row);
    }

    private int parseInt(String value) {
        try {
            return (int) Double.parseDouble(value);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private void addDashboardHeader(String title) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = dashboardIconButton("‹", "กลับหน้าหลัก");
        back.setOnClickListener(view -> showHome());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView heading = text(title, 15, DASH_TEXT, true);
        heading.setSingleLine(true);
        bar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        if ("sync".equals(currentDashboard)) {
            Button sources = dashboardIconButton("▤", "จัดการฐานข้อมูล Sync");
            sources.setTextSize(16);
            sources.setOnClickListener(view -> showSyncSourceManager());
            bar.addView(sources, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        Button interval = dashboardIconButton(refreshLabel(), "เลือกรอบรีเฟรชอัตโนมัติ");
        interval.setTextSize(12);
        interval.setOnClickListener(view -> showRefreshMenu(interval));
        bar.addView(interval, new LinearLayout.LayoutParams(dp(54), dp(48)));
        Button refresh = dashboardIconButton("↻", "โหลดข้อมูลใหม่");
        refresh.setOnClickListener(view -> {
            if (currentDashboard != null) loadDashboard(currentDashboard);
        });
        bar.addView(refresh, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(bar);
    }

    private int refreshMinutes() {
        return getSharedPreferences("dashboard_preferences", MODE_PRIVATE).getInt("refresh_minutes", 5);
    }

    private String refreshLabel() {
        return refreshMinutes() + "m ▾";
    }

    private void showRefreshMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        int[] options = {1, 5, 10, 15, 30};
        for (int index = 0; index < options.length; index++) {
            int minutes = options[index];
            menu.getMenu().add(0, minutes, index, minutes + " นาที");
        }
        menu.setOnMenuItemClickListener(item -> {
            getSharedPreferences("dashboard_preferences", MODE_PRIVATE).edit()
                    .putInt("refresh_minutes", item.getItemId()).apply();
            anchor.setContentDescription("รีเฟรชทุก " + item.getItemId() + " นาที");
            if (anchor instanceof Button) ((Button) anchor).setText(refreshLabel());
            scheduleAutoRefresh();
            return true;
        });
        menu.show();
    }

    private void scheduleAutoRefresh() {
        mainHandler.removeCallbacks(autoRefresh);
        if (currentDashboard != null) {
            mainHandler.postDelayed(autoRefresh, refreshMinutes() * 60_000L);
        }
    }

    private String updateTime() {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    private void animateChildren(ViewGroup group) {
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            child.setAlpha(0f);
            child.setTranslationY(dp(8));
            child.animate().alpha(1f).translationY(0f).setStartDelay(index * 35L)
                    .setDuration(240L).start();
        }
    }

    private void addMetric(LinearLayout list, String label, String rawValue, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(background(Color.WHITE, dp(10), Color.rgb(225, 232, 227)));
        TextView name = text(label, 14, INK, false);
        card.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(formatValue(rawValue), 18, accent, true);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        card.addView(value, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(10));
        list.addView(card, params);
    }

    private void showConnectionError(String title, String dashboard, String detail) {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(16), dp(24), dp(24));
        root.setBackgroundColor(DASH_BG);
        addDashboardHeader(title);
        TextView message = text("เชื่อมต่อฐานข้อมูลไม่สำเร็จ\n" + detail, 15, DASH_TEXT, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(28), 0, dp(18));
        root.addView(message, params);
        Button settings = actionButton("ตั้งค่าการเชื่อมต่อ");
        settings.setOnClickListener(view -> showSettings());
        root.addView(settings, new LinearLayout.LayoutParams(-1, dp(52)));
        Button retry = actionButton("ลองอีกครั้ง");
        retry.setOnClickListener(view -> loadDashboard(dashboard));
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(-1, dp(52));
        retryParams.setMargins(0, dp(10), 0, 0);
        root.addView(retry, retryParams);
        setContentView(root);
    }

    private void showSettings() {
        DatabaseClient.Config saved;
        try {
            saved = DatabaseClient.load(this);
        } catch (RuntimeException exception) {
            saved = new DatabaseClient.Config("", "3306", "hos", "", "");
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(4), dp(20), dp(2));
        EditText hostInput = addSettingField(form, "Host / IP", "ที่อยู่เครื่อง MySQL ในเครือข่าย",
            "เช่น 192.168.1.253", InputType.TYPE_CLASS_TEXT,
            saved.host.isEmpty() ? "192.168.1.253" : saved.host);
        EditText portInput = addSettingField(form, "Port", "พอร์ต MySQL (ค่าปกติคือ 3306)",
            "3306", InputType.TYPE_CLASS_NUMBER, saved.port.isEmpty() ? "3306" : saved.port);
        EditText databaseInput = addSettingField(form, "Database", "ชื่อฐานข้อมูลบนเครื่อง MySQL",
            "เช่น hos", InputType.TYPE_CLASS_TEXT, saved.database.isEmpty() ? "hos" : saved.database);
        EditText usernameInput = addSettingField(form, "Username", "บัญชี MySQL ที่ใช้ดูข้อมูล",
            "เช่น pth", InputType.TYPE_CLASS_TEXT, saved.username.isEmpty() ? "pth" : saved.username);
        EditText passwordInput = addSettingField(form, "Password", "รหัสผ่าน; เว้นว่างเพื่อใช้รหัสที่บันทึกไว้",
            "รหัสผ่าน MySQL", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, "");
        CheckBox tlsOption = new CheckBox(this);
        tlsOption.setText("ใช้ TLS (แนะนำ)");
        tlsOption.setTextSize(14);
        tlsOption.setTextColor(INK);
        tlsOption.setChecked(saved.useTls);
        form.addView(tlsOption);
        TextView tlsNote = text("ถ้า MySQL server ไม่รองรับ TLS ให้เอาเครื่องหมายออก "
            + "การปิด TLS จะส่งข้อมูลและรหัสผ่านโดยไม่เข้ารหัส ใช้เฉพาะ LAN/VPN ที่เชื่อถือได้", 11, MUTED, false);
        form.addView(tlsNote);
        TextView note = text("รหัสผ่านเก็บแบบเข้ารหัสบนเครื่องนี้เท่านั้น\n"
            + "ใช้ Wi-Fi โรงพยาบาล/VPN และบัญชีอ่านอย่างเดียว; อย่าเปิด MySQL สู่อินเทอร์เน็ต", 12, MUTED, false);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.setMargins(0, dp(8), 0, 0);
        form.addView(note, noteParams);
        TextView testStatus = text("ยังไม่ได้ทดสอบการเชื่อมต่อ", 12, MUTED, false);
        LinearLayout testStatusRow = new LinearLayout(this);
        testStatusRow.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar settingsSpinner = new ProgressBar(this);
        settingsSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));
        settingsSpinner.setVisibility(View.GONE);
        testStatusRow.addView(settingsSpinner, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(0, -2, 1);
        statusParams.setMargins(dp(8), dp(10), 0, 0);
        testStatusRow.addView(testStatus, statusParams);
        form.addView(testStatusRow);

        ScrollView formScroll = new ScrollView(this);
        formScroll.addView(form);

        DatabaseClient.Config previous = saved;
        AlertDialog settingsDialog = new AlertDialog.Builder(this)
                .setTitle("ตั้งค่าฐานข้อมูล MySQL")
            .setView(formScroll)
                .setNegativeButton("ยกเลิก", (dialog, which) -> { })
                .setPositiveButton("บันทึก", (dialog, which) -> {
                    String password = passwordInput.getText().toString();
                    if (password.isEmpty()) password = previous.password;
                    DatabaseClient.Config config = new DatabaseClient.Config(
                            hostInput.getText().toString().trim(),
                            portInput.getText().toString().trim(),
                            databaseInput.getText().toString().trim(),
                            usernameInput.getText().toString().trim(),
                            password, tlsOption.isChecked());
                    try {
                        DatabaseClient.save(this, config);
                        showHome();
                    } catch (Exception exception) {
                        showMessage("บันทึกไม่ได้", "ไม่สามารถเข้ารหัสและบันทึกค่าฐานข้อมูลได้");
                    }
                })
                .setNeutralButton("ทดสอบ", (dialog, which) -> { })
                .create();
        settingsDialog.setOnShowListener(ignored -> settingsDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            String password = passwordInput.getText().toString();
            if (password.isEmpty()) password = previous.password;
            DatabaseClient.Config config = new DatabaseClient.Config(
                    hostInput.getText().toString().trim(),
                    portInput.getText().toString().trim(),
                    databaseInput.getText().toString().trim(),
                    usernameInput.getText().toString().trim(), password, tlsOption.isChecked());
            testStatus.setText("กำลังทดสอบ…");
            testStatus.setTextColor(MUTED);
            settingsSpinner.setVisibility(View.VISIBLE);
            view.setEnabled(false);
            executor.execute(() -> {
                try {
                    DatabaseClient.testConnection(config);
                    runOnUiThread(() -> {
                        if (!isFinishing() && settingsDialog.isShowing()) {
                            testStatus.setText("เชื่อมต่อสำเร็จ (SELECT 1 ผ่าน)");
                            testStatus.setTextColor(TEAL);
                            settingsSpinner.setVisibility(View.GONE);
                            view.setEnabled(true);
                        }
                    });
                } catch (Exception exception) {
                    String detail = DatabaseClient.describeConnectionError(exception);
                    runOnUiThread(() -> {
                        if (!isFinishing() && settingsDialog.isShowing()) {
                            testStatus.setText("เชื่อมต่อไม่สำเร็จ: " + detail);
                            testStatus.setTextColor(Color.rgb(174, 66, 53));
                            settingsSpinner.setVisibility(View.GONE);
                            view.setEnabled(true);
                        }
                    });
                }
            });
        }));
        settingsDialog.show();
    }

    private EditText addSettingField(LinearLayout form, String label, String description,
                                     String hint, int inputType, String value) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        TextView heading = text(label, 13, INK, true);
        group.addView(heading);
        TextView detail = text(description, 11, MUTED, false);
        group.addView(detail);
        EditText field = input(hint, inputType);
        field.setText(value);
        group.addView(field);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(6));
        form.addView(group, params);
        return field;
    }

    private EditText input(String hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(inputType);
        return field;
    }

    private Button actionButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(INK);
        button.setBackground(background(Color.WHITE, dp(10), Color.rgb(225, 232, 227)));
        return button;
    }

    private String formatValue(String value) {
        try {
            return NumberFormat.getNumberInstance(Locale.US).format(Double.parseDouble(value));
        } catch (NumberFormatException exception) {
            return value;
        }
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton("ตกลง", null).show();
    }

    private Button iconButton(String icon, String description) {
        Button button = new Button(this);
        button.setText(icon);
        button.setTextSize(20);
        button.setTextColor(INK);
        button.setContentDescription(description);
        button.setBackground(background(Color.WHITE, dp(10), Color.rgb(225, 232, 227)));
        return button;
    }

    private Button dashboardIconButton(String icon, String description) {
        Button button = new Button(this);
        button.setText(icon);
        button.setTextSize(20);
        button.setTextColor(DASH_TEXT);
        button.setContentDescription(description);
        button.setBackground(background(DASH_PANEL, dp(10), DASH_BORDER));
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable background(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() {
        if ("sync_manager".equals(currentDashboard)) backFromSyncManager();
        else if (currentDashboard != null) showHome();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(autoRefresh);
        executor.shutdownNow();
        super.onDestroy();
    }
}