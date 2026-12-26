package com.pathiu.hosxpmonitor;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;

final class DatabaseClient {
    private static final String PREFS = "database_connection";
    private static final String KEY_ALIAS = "hosxp_database_key";

    static final class Config {
        final String host;
        final String port;
        final String database;
        final String username;
        final String password;
        final boolean useTls;

        Config(String host, String port, String database, String username, String password) {
            this(host, port, database, username, password, true);
        }

        Config(String host, String port, String database, String username, String password, boolean useTls) {
            this.host = host;
            this.port = port;
            this.database = database;
            this.username = username;
            this.password = password;
            this.useTls = useTls;
        }
    }

    static final class SyncSource {
        final String name;
        final Config config;

        SyncSource(String name, Config config) {
            this.name = name;
            this.config = config;
        }
    }

    private DatabaseClient() { }

    static Config load(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            return new Config(
                    decrypt(preferences.getString("host", "")),
                    decrypt(preferences.getString("port", "")),
                    decrypt(preferences.getString("database", "")),
                    decrypt(preferences.getString("username", "")),
                    decrypt(preferences.getString("password", "")),
                    preferences.getBoolean("use_tls", true));
        } catch (Exception exception) {
            throw new IllegalStateException("อ่านค่าการเชื่อมต่อที่เข้ารหัสไม่ได้", exception);
        }
    }

    static void save(Context context, Config config) throws Exception {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        editor.putString("host", encrypt(config.host));
        editor.putString("port", encrypt(config.port));
        editor.putString("database", encrypt(config.database));
        editor.putString("username", encrypt(config.username));
        editor.putString("password", encrypt(config.password));
        editor.putBoolean("use_tls", config.useTls);
        editor.apply();
    }

    static List<SyncSource> loadSyncSources(Context context) throws Exception {
        String stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("sync_sources", "");
        ArrayList<SyncSource> sources = new ArrayList<>();
        if (stored.isEmpty()) {
            Config legacy = load(context);
            if (!legacy.host.isEmpty()) sources.add(new SyncSource("Master", legacy));
            if (!sources.isEmpty()) saveSyncSources(context, sources);
            return sources;
        }

        JSONArray array = new JSONArray(stored);
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.getJSONObject(index);
            Config config = new Config(
                    decrypt(item.getString("host")),
                    decrypt(item.getString("port")),
                    decrypt(item.getString("database")),
                    decrypt(item.getString("username")),
                    decrypt(item.getString("password")),
                    item.optBoolean("useTls", true));
            sources.add(new SyncSource(item.optString("name", "Database " + (index + 1)), config));
        }
        return sources;
    }

    static void saveSyncSources(Context context, List<SyncSource> sources) throws Exception {
        JSONArray array = new JSONArray();
        for (SyncSource source : sources) {
            JSONObject item = new JSONObject();
            item.put("name", source.name);
            item.put("host", encrypt(source.config.host));
            item.put("port", encrypt(source.config.port));
            item.put("database", encrypt(source.config.database));
            item.put("username", encrypt(source.config.username));
            item.put("password", encrypt(source.config.password));
            item.put("useTls", source.config.useTls);
            array.put(item);
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("sync_sources", array.toString()).apply();
    }

    static Map<String, String> loadSyncMetrics(Config config) throws Exception {
        LinkedHashMap<String, String> metrics = new LinkedHashMap<>();
        String[][] tables = {
                {"จำนวนครั้งรับบริการ", "ovst"},
                {"สถิติผู้ป่วยนอก", "vn_stat"},
                {"สถิติผู้ป่วยใน", "an_stat"},
                {"คัดกรองผู้ป่วยนอก", "opdscreen"},
                {"รายการค่าใช้จ่าย", "opitemrece"},
                {"ข้อมูล Admit", "ipt"},
                {"การวินิจฉัย", "ovstdiag"},
                {"วินิจฉัยโดยแพทย์", "ovst_doctor_diag"},
                {"รายการตรวจ Lab", "lab_order"},
                {"ผลตรวจ Lab", "lab_head"},
                {"ข้อมูลห้องฉุกเฉิน", "er_regist"},
                {"ทะเบียนผู้ป่วย", "patient"},
                {"ทะเบียนบุคคล", "person"}
        };
        try (Connection connection = connect(config); Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(10);
            for (String[] table : tables) {
                try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM `" + table[1] + "`")) {
                    result.next();
                    metrics.put(table[1], result.getString(1));
                }
            }
            metrics.put("visits_today", scalar(connection,
                    "SELECT COUNT(*) FROM ovst WHERE vstdate = CURDATE()"));
            addMasterLogStatus(connection, metrics);
        }
        return metrics;
    }

    private static void addMasterLogStatus(Connection connection, Map<String, String> metrics) {
        String[] queries = {"SHOW MASTER STATUS", "SHOW BINARY LOG STATUS"};
        for (String query : queries) {
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(5);
                try (ResultSet result = statement.executeQuery(query)) {
                    if (result.next()) {
                        metrics.put("Master log file", result.getString(1));
                        metrics.put("Master log position", result.getString(2));
                        return;
                    }
                }
            } catch (java.sql.SQLException ignored) {
                // Try the alternate command supported by newer MySQL versions.
            }
        }
        metrics.put("Master log status", "ไม่มีข้อมูลหรือไม่มีสิทธิ์อ่าน");
    }

    static String describeConnectionError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof javax.net.ssl.SSLException) {
                return "TLS กับ MySQL ไม่สำเร็จ ตรวจสอบว่า server รองรับ TLS และใบรับรองถูกต้อง";
            }
            if (cause instanceof java.net.UnknownHostException) {
                return "หา Host ไม่พบ ตรวจสอบ IP และการตั้งค่าเครือข่าย";
            }
            if (cause instanceof java.net.ConnectException
                    || cause instanceof java.net.SocketTimeoutException
                    || cause instanceof java.net.NoRouteToHostException) {
                return "ไปไม่ถึง Host/Port ตรวจสอบ Wi-Fi/VPN, การตั้งค่าเครือข่าย และ firewall";
            }
            if (cause instanceof java.sql.SQLException) {
                java.sql.SQLException sqlError = (java.sql.SQLException) cause;
                int code = sqlError.getErrorCode();
                String state = sqlError.getSQLState();
                if (code == 1045 || "28000".equals(state)) {
                    return "MySQL ปฏิเสธบัญชี ตรวจ Username/Password และสิทธิ์จากเครื่องนี้";
                }
                if (code == 1044 || code == 1049) {
                    return "เข้า Database ไม่ได้ ตรวจชื่อฐานข้อมูลและสิทธิ์ของบัญชี";
                }
                if (code == 1130) {
                    return "MySQL ไม่อนุญาตการเชื่อมต่อจาก IP ของเครื่องนี้";
                }
                String message = sqlError.getMessage();
                if (message != null && (message.toLowerCase(Locale.ROOT).contains("ssl")
                        || message.toLowerCase(Locale.ROOT).contains("tls"))) {
                    return "TLS กับ MySQL ไม่สำเร็จ ตรวจการตั้งค่า TLS/ใบรับรองของ server";
                }
                if (state != null && state.startsWith("08")) {
                    return "การเชื่อมต่อ MySQL หลุด ตรวจเครือข่าย, VPN และ firewall";
                }
            }
        }
        return "ตรวจ Host, Port, Database, Username/Password และสิทธิ์อ่านข้อมูล";
    }

    static Map<String, String> loadOpdMetrics(Config config) throws Exception {
        LinkedHashMap<String, String> metrics = new LinkedHashMap<>();
        try (Connection connection = connect(config)) {
            metrics.put("visits_today", scalar(connection,
                "SELECT COUNT(*) FROM ovst WHERE vstdate = CURDATE()"));
            metrics.put("ค่าใช้จ่าย OPD วันนี้", scalar(connection,
                    "SELECT COALESCE(SUM(op.sum_price), 0) FROM ovst v "
                            + "LEFT JOIN opitemrece op ON v.vn = op.vn WHERE v.vstdate = CURDATE()"));
            metrics.put("ค่าใช้จ่าย IPD วันนี้", scalar(connection,
                "SELECT COALESCE(SUM(op.sum_price), 0) FROM ipt i "
                    + "LEFT JOIN opitemrece op ON i.an = op.an WHERE i.dchdate IS NULL"));
            metrics.put("IPD รับใหม่", scalar(connection,
                "SELECT COUNT(*) FROM ipt WHERE dchdate IS NULL AND regdate = CURDATE()"));
            metrics.put("รวม Admit เดือนนี้", scalar(connection,
                    "SELECT COUNT(*) FROM ipt WHERE YEAR(regdate) = YEAR(CURDATE()) "
                            + "AND MONTH(regdate) = MONTH(CURDATE())"));
            metrics.put("Diag ครบ", scalar(connection,
                "SELECT COUNT(*) FROM vn_stat WHERE vstdate = CURDATE() "
                    + "AND pdx IS NOT NULL AND pdx <> ''"));
            metrics.put("Diag ไม่ครบ", scalar(connection,
                "SELECT COUNT(*) FROM vn_stat WHERE vstdate = CURDATE() "
                    + "AND (pdx IS NULL OR pdx = '')"));
            metrics.put("Authen Code ครบ", scalar(connection,
                "SELECT COUNT(*) FROM ovst o LEFT JOIN visit_pttype v ON v.vn = o.vn "
                    + "WHERE o.vstdate = CURDATE() AND v.auth_code IS NOT NULL AND v.auth_code <> ''"));
            metrics.put("Authen Code ไม่ครบ", scalar(connection,
                "SELECT COUNT(*) FROM ovst o LEFT JOIN patient p ON p.hn = o.hn "
                    + "LEFT JOIN visit_pttype v ON v.vn = o.vn WHERE o.vstdate = CURDATE() "
                    + "AND (v.auth_code IS NULL OR v.auth_code = '') AND p.nationality = 99 "
                    + "AND o.pttype <> 10 AND o.an IS NOT NULL"));
            metrics.put("Claim Code เบิกจ่ายครบ", scalar(connection,
                "SELECT COUNT(*) FROM ovst o LEFT JOIN rcpt_debt v ON v.vn = o.vn "
                    + "JOIN pttype p ON p.pttype = v.pttype WHERE o.vstdate = CURDATE() "
                    + "AND p.pttype_eclaim_id = '17' AND v.sss_approval_code > 0"));
            metrics.put("Claim Code เบิกจ่ายไม่ครบ", scalar(connection,
                "SELECT GREATEST((SELECT COUNT(*) FROM ovst o JOIN pttype p ON p.pttype = o.pttype "
                    + "WHERE o.vstdate = CURDATE() AND p.pttype_eclaim_id = '17') - "
                    + "(SELECT COUNT(*) FROM ovst o LEFT JOIN rcpt_debt v ON v.vn = o.vn "
                    + "JOIN pttype p ON p.pttype = v.pttype WHERE o.vstdate = CURDATE() "
                    + "AND p.pttype_eclaim_id = '17' AND v.sss_approval_code > 0), 0)"));
            addGroupedMetrics(connection, metrics, "OPD", 
                "SELECT COALESCE(vt.visit_type_name, CONCAT('ประเภท ', v.visit_type)), COUNT(*) "
                    + "FROM ovst v LEFT JOIN visit_type vt ON vt.visit_type = v.visit_type "
                    + "WHERE v.vstdate = CURDATE() AND v.visit_type IS NOT NULL "
                    + "GROUP BY v.visit_type ORDER BY v.visit_type");
            addGroupedMetrics(connection, metrics, "จำนวนผู้รับบริการ ตามห้องตรวจ",
                "SELECT COALESCE(d.department, 'ไม่ระบุห้องตรวจ'), COUNT(*) "
                    + "FROM ovst v LEFT JOIN kskdepartment d ON d.depcode = v.main_dep "
                    + "WHERE v.vstdate = CURDATE() GROUP BY v.main_dep "
                    + "ORDER BY COUNT(*) DESC LIMIT 10");
            addGroupedMetrics(connection, metrics, "จำนวนผู้รับบริการ ตามสิทธิ์",
                "SELECT COALESCE(e.name, 'ไม่ระบุสิทธิ์'), COUNT(v.vn) "
                    + "FROM ovst v LEFT JOIN visit_pttype vt ON vt.vn = v.vn "
                    + "LEFT JOIN pttype pt ON pt.pttype = vt.pttype "
                    + "LEFT JOIN pttype_eclaim e ON e.code = pt.pttype_eclaim_id "
                    + "WHERE v.vstdate = CURDATE() AND vt.pttype_number = 1 "
                    + "GROUP BY pt.pttype_eclaim_id ORDER BY COUNT(*) DESC LIMIT 10");
            addGroupedMetrics(connection, metrics, "ผู้ป่วยในตามหอผู้ป่วย",
                    "SELECT COALESCE(r.name, 'ไม่ระบุหอผู้ป่วย'), COUNT(*) "
                            + "FROM ipt i LEFT JOIN iptadm a ON a.an = i.an "
                            + "LEFT JOIN roomno r ON r.roomno = a.roomno "
                            + "WHERE i.dchdate IS NULL GROUP BY a.roomno ORDER BY COUNT(*) DESC LIMIT 10");
            addGroupedMetrics(connection, metrics, "OPD TOP 10 DRUG",
                    "SELECT COALESCE(di.name, op.icode), SUM(op.sum_price) "
                            + "FROM opitemrece op LEFT JOIN drugitems di ON di.icode = op.icode "
                            + "WHERE op.vstdate = CURDATE() AND op.sub_type = 1 AND op.vn IS NOT NULL "
                            + "GROUP BY op.icode ORDER BY SUM(op.sum_price) DESC, COUNT(*) DESC LIMIT 10");
            metrics.put("TOP Doctor DxTxt", scalar(connection,
                "SELECT COUNT(*) FROM ovst o LEFT JOIN ovst_doctor_diag d ON d.vn = o.vn "
                    + "WHERE o.vstdate = CURDATE() AND o.diag_text IS NOT NULL "
                    + "AND o.diag_text <> '' AND (d.diag_text IS NULL OR d.diag_text = '')"));
        }
        return metrics;
    }

    private static String scalar(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(10);
            try (ResultSet result = statement.executeQuery(sql)) {
                return result.next() ? result.getString(1) : "0";
            }
        }
    }

    private static void addGroupedMetrics(Connection connection, Map<String, String> metrics,
                                          String heading, String sql) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            try (ResultSet result = statement.executeQuery()) {
                int row = 1;
                while (result.next()) {
                    metrics.put(heading + " · " + row + "  " + result.getString(1), result.getString(2));
                    row++;
                }
                if (row == 1) metrics.put(heading, "ไม่มีข้อมูล");
            }
        }
    }

    private static Connection connect(Config config) throws Exception {
        if (config.host.isEmpty() || config.database.isEmpty() || config.username.isEmpty()
                || config.password.isEmpty()) {
            throw new IllegalArgumentException("กรุณากรอก Host, Database, Username และ Password ให้ครบ");
        }
        if (!config.host.matches("[A-Za-z0-9.:-]+") || !config.port.matches("[0-9]{1,5}")
                || !config.database.matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException("รูปแบบ Host, Port หรือ Database ไม่ถูกต้อง");
        }
        int port = Integer.parseInt(config.port);
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Port ไม่ถูกต้อง");

        Class.forName("org.mariadb.jdbc.Driver");
        Properties properties = new Properties();
        properties.setProperty("user", config.username);
        properties.setProperty("password", config.password);
        properties.setProperty("connectTimeout", "5000");
        properties.setProperty("socketTimeout", "10000");
        properties.setProperty("sslMode", config.useTls ? "trust" : "disable");
        return DriverManager.getConnection("jdbc:mariadb://" + config.host + ":" + port
                + "/" + config.database, properties);
    }

    static void testConnection(Config config) throws Exception {
        try (Connection connection = connect(config);
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (ResultSet result = statement.executeQuery("SELECT 1")) {
                if (!result.next() || result.getInt(1) != 1) {
                    throw new java.sql.SQLException("Connection test query returned no result");
                }
            }
        }
    }

    private static String encrypt(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey());
        byte[] encrypted = cipher.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] combined = new byte[cipher.getIV().length + encrypted.length];
        System.arraycopy(cipher.getIV(), 0, combined, 0, cipher.getIV().length);
        System.arraycopy(encrypted, 0, combined, cipher.getIV().length, encrypted.length);
        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    private static String decrypt(String value) throws Exception {
        if (value.isEmpty()) return "";
        byte[] combined = Base64.decode(value, Base64.NO_WRAP);
        byte[] iv = new byte[12];
        byte[] encrypted = new byte[combined.length - iv.length];
        System.arraycopy(combined, 0, iv, 0, iv.length);
        System.arraycopy(combined, iv.length, encrypted, 0, encrypted.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(encrypted), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static SecretKey getKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) keyStore.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}