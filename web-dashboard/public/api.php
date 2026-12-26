<?php
declare(strict_types=1);

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store, private');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: same-origin');

$isHttps = isset($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off';
session_set_cookie_params([
    'httponly' => true,
    'secure' => $isHttps,
    'samesite' => 'Strict',
]);
session_start();
if (!isset($_SESSION['csrf'])) {
    $_SESSION['csrf'] = bin2hex(random_bytes(32));
}

function respond(int $status, array $body): void
{
    http_response_code($status);
    echo json_encode($body, JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function readBody(): array
{
    $raw = file_get_contents('php://input');
    $body = json_decode($raw === false ? '' : $raw, true);
    if (!is_array($body)) {
        respond(400, ['error' => 'ข้อมูลคำขอไม่ถูกต้อง']);
    }
    return $body;
}

function requireCsrf(): void
{
    $provided = $_SERVER['HTTP_X_CSRF_TOKEN'] ?? '';
    if (!is_string($provided) || !hash_equals((string) $_SESSION['csrf'], $provided)) {
        respond(403, ['error' => 'คำขอหมดอายุ กรุณาโหลดหน้าเว็บใหม่']);
    }
}

function requireLogin(): void
{
    if (($_SESSION['authenticated'] ?? false) !== true) {
        respond(401, ['error' => 'กรุณาเข้าสู่ระบบใหม่']);
    }
}

function appConfig(): array
{
    $path = dirname(__DIR__) . DIRECTORY_SEPARATOR . 'app-config.php';
    if (!is_file($path)) {
        respond(503, [
            'error' => 'ยังไม่ได้ติดตั้งระบบ กรุณาสร้าง app-config.php ตาม README ก่อนเปิดใช้งาน',
            'code' => 'APP_NOT_CONFIGURED',
        ]);
    }
    $config = require $path;
    if (!is_array($config)
        || !isset($config['web_password_hash'], $config['encryption_key'])
        || !is_string($config['web_password_hash'])
        || !is_string($config['encryption_key'])
        || strlen($config['encryption_key']) !== 64
        || !ctype_xdigit($config['encryption_key'])
        || password_get_info($config['web_password_hash'])['algo'] === null) {
        respond(503, ['error' => 'ค่าใน app-config.php ไม่ถูกต้อง', 'code' => 'APP_CONFIG_INVALID']);
    }
    return $config;
}

function storageDirectory(array $config): string
{
    $path = $config['storage_dir'] ?? dirname(__DIR__) . DIRECTORY_SEPARATOR . 'storage';
    if (!is_string($path) || $path === '') {
        throw new RuntimeException('กำหนด storage_dir ไม่ถูกต้อง');
    }
    if (!is_dir($path) && !mkdir($path, 0700, true) && !is_dir($path)) {
        throw new RuntimeException('สร้างโฟลเดอร์ storage ไม่สำเร็จ');
    }
    if (!is_writable($path)) {
        throw new RuntimeException('PHP เขียนโฟลเดอร์ storage ไม่ได้');
    }
    return $path;
}

function encryptionKey(array $config): string
{
    $key = hex2bin($config['encryption_key']);
    if ($key === false || strlen($key) !== 32) {
        throw new RuntimeException('encryption_key ต้องเป็น hex จำนวน 64 ตัวอักษร');
    }
    return $key;
}

function settingsPath(array $config): string
{
    return storageDirectory($config) . DIRECTORY_SEPARATOR . 'settings.enc';
}

function loadSettings(array $config): array
{
    $path = settingsPath($config);
    if (!is_file($path)) {
        return [
            'main' => emptyDatabase(),
            'sources' => [],
            'refreshMinutes' => 5,
        ];
    }
    $stored = file_get_contents($path);
    if ($stored === false) {
        throw new RuntimeException('อ่านการตั้งค่าฐานข้อมูลไม่ได้');
    }
    $envelope = json_decode($stored, true);
    if (!is_array($envelope) || !isset($envelope['iv'], $envelope['tag'], $envelope['data'])) {
        throw new RuntimeException('ไฟล์การตั้งค่าฐานข้อมูลเสียหาย');
    }
    $iv = base64_decode((string) $envelope['iv'], true);
    $tag = base64_decode((string) $envelope['tag'], true);
    $data = base64_decode((string) $envelope['data'], true);
    if ($iv === false || $tag === false || $data === false) {
        throw new RuntimeException('รูปแบบไฟล์การตั้งค่าฐานข้อมูลไม่ถูกต้อง');
    }
    $plain = openssl_decrypt($data, 'aes-256-gcm', encryptionKey($config), OPENSSL_RAW_DATA, $iv, $tag);
    $settings = $plain === false ? null : json_decode($plain, true);
    if (!is_array($settings)) {
        throw new RuntimeException('ถอดรหัสการตั้งค่าฐานข้อมูลไม่ได้ ตรวจ encryption_key');
    }
    return array_merge([
        'main' => emptyDatabase(),
        'sources' => [],
        'refreshMinutes' => 5,
    ], $settings);
}

function saveSettings(array $config, array $settings): void
{
    $iv = random_bytes(12);
    $tag = '';
    $json = json_encode($settings, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
    $encrypted = openssl_encrypt(
        $json,
        'aes-256-gcm',
        encryptionKey($config),
        OPENSSL_RAW_DATA,
        $iv,
        $tag
    );
    if ($encrypted === false) {
        throw new RuntimeException('เข้ารหัสการตั้งค่าฐานข้อมูลไม่ได้');
    }
    $path = settingsPath($config);
    $temporary = $path . '.' . bin2hex(random_bytes(6)) . '.tmp';
    $envelope = json_encode([
        'iv' => base64_encode($iv),
        'tag' => base64_encode($tag),
        'data' => base64_encode($encrypted),
    ], JSON_THROW_ON_ERROR);
    if (file_put_contents($temporary, $envelope, LOCK_EX) === false) {
        throw new RuntimeException('บันทึกการตั้งค่าฐานข้อมูลไม่ได้');
    }
    @chmod($temporary, 0600);
    if (!rename($temporary, $path)) {
        @unlink($temporary);
        throw new RuntimeException('บันทึกการตั้งค่าฐานข้อมูลไม่สำเร็จ');
    }
    @chmod($path, 0600);
}

function emptyDatabase(): array
{
    return [
        'host' => '',
        'port' => '3306',
        'database' => 'hos',
        'username' => '',
        'password' => '',
        'useTls' => true,
        'tlsCa' => '',
    ];
}

function publicDatabase(array $database): array
{
    return [
        'host' => $database['host'] ?? '',
        'port' => $database['port'] ?? '3306',
        'database' => $database['database'] ?? 'hos',
        'username' => $database['username'] ?? '',
        'useTls' => (bool) ($database['useTls'] ?? true),
        'tlsCa' => $database['tlsCa'] ?? '',
        'hasPassword' => !empty($database['password']),
    ];
}

function normalizeDatabase(array $input, array $previous = []): array
{
    $host = trim((string) ($input['host'] ?? ''));
    $port = trim((string) ($input['port'] ?? '3306'));
    $databaseName = trim((string) ($input['database'] ?? 'hos'));
    $username = trim((string) ($input['username'] ?? ''));
    $password = (string) ($input['password'] ?? '');
    $tlsCa = trim((string) ($input['tlsCa'] ?? ''));
    if ($password === '') {
        $password = (string) ($previous['password'] ?? '');
    }
    $validDnsName = preg_match('/^[A-Za-z0-9][A-Za-z0-9.-]*$/', $host) === 1
        && !str_contains($host, '..');
    $validIp = filter_var($host, FILTER_VALIDATE_IP) !== false;
    if ($host === '' || strlen($host) > 253 || (!$validDnsName && !$validIp)) {
        throw new InvalidArgumentException('กรุณาตรวจสอบ Host / IP');
    }
    if (!ctype_digit($port) || (int) $port < 1 || (int) $port > 65535) {
        throw new InvalidArgumentException('Port ต้องอยู่ระหว่าง 1 ถึง 65535');
    }
    if (!preg_match('/^[A-Za-z0-9_$-]{1,64}$/', $databaseName)) {
        throw new InvalidArgumentException('รูปแบบชื่อ Database ไม่ถูกต้อง');
    }
    if ($username === '' || strlen($username) > 128 || strlen($password) > 512) {
        throw new InvalidArgumentException('กรุณากรอก Username และ Password ให้ครบ');
    }
    if ($tlsCa !== '' && strlen($tlsCa) > 500) {
        throw new InvalidArgumentException('ตำแหน่งไฟล์ CA ยาวเกินไป');
    }
    return [
        'host' => $host,
        'port' => (string) (int) $port,
        'database' => $databaseName,
        'username' => $username,
        'password' => $password,
        'useTls' => filter_var($input['useTls'] ?? true, FILTER_VALIDATE_BOOLEAN),
        'tlsCa' => $tlsCa,
    ];
}

function connectDatabase(array $config): PDO
{
    if (!extension_loaded('pdo_mysql')) {
        throw new RuntimeException('PHP ยังไม่ได้เปิดใช้งานส่วนขยาย PDO MySQL (pdo_mysql)');
    }
    if (empty($config['host']) || empty($config['database']) || empty($config['username'])
        || empty($config['password'])) {
        throw new InvalidArgumentException('กรุณากรอก Host, Database, Username และ Password ให้ครบ');
    }

    $options = [
        PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
        PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
        PDO::ATTR_EMULATE_PREPARES => false,
        PDO::ATTR_TIMEOUT => 5,
    ];
    if (!empty($config['useTls'])) {
        if (!defined('PDO::MYSQL_ATTR_SSL_VERIFY_SERVER_CERT')) {
            throw new RuntimeException('PHP PDO MySQL รุ่นนี้ไม่รองรับการตรวจสอบ TLS');
        }
        $options[constant('PDO::MYSQL_ATTR_SSL_VERIFY_SERVER_CERT')] = true;
        if (!empty($config['tlsCa'])) {
            if (!is_file($config['tlsCa']) || !is_readable($config['tlsCa'])) {
                throw new InvalidArgumentException('อ่านไฟล์ TLS CA ไม่ได้');
            }
            if (!defined('PDO::MYSQL_ATTR_SSL_CA')) {
                throw new RuntimeException('PHP PDO MySQL รุ่นนี้ไม่รองรับ TLS CA');
            }
            $options[constant('PDO::MYSQL_ATTR_SSL_CA')] = $config['tlsCa'];
        }
    }
    $dsn = sprintf(
        'mysql:host=%s;port=%d;dbname=%s;charset=utf8mb4',
        $config['host'],
        (int) $config['port'],
        $config['database']
    );
    return new PDO($dsn, $config['username'], $config['password'], $options);
}

function scalar(PDO $pdo, string $sql): string
{
    $statement = $pdo->query($sql);
    $value = $statement->fetchColumn();
    return $value === false || $value === null ? '0' : (string) $value;
}

function grouped(PDO $pdo, string $sql): array
{
    $statement = $pdo->query($sql);
    $rows = [];
    foreach ($statement->fetchAll() as $row) {
        $rows[] = ['label' => (string) $row['label'], 'value' => (string) $row['value']];
    }
    return $rows ?: [['label' => 'ไม่มีข้อมูล', 'value' => '0']];
}

function loadSyncMetrics(array $config): array
{
    $tables = [
        'ovst' => 'จำนวนครั้งรับบริการ',
        'vn_stat' => 'สถิติผู้ป่วยนอก',
        'an_stat' => 'สถิติผู้ป่วยใน',
        'opdscreen' => 'คัดกรองผู้ป่วยนอก',
        'opitemrece' => 'รายการค่าใช้จ่าย',
        'ipt' => 'ข้อมูล Admit',
        'ovstdiag' => 'การวินิจฉัย',
        'ovst_doctor_diag' => 'วินิจฉัยโดยแพทย์',
        'lab_order' => 'รายการตรวจ Lab',
        'lab_head' => 'ผลตรวจ Lab',
        'er_regist' => 'ข้อมูลห้องฉุกเฉิน',
        'patient' => 'ทะเบียนผู้ป่วย',
        'person' => 'ทะเบียนบุคคล',
    ];
    $pdo = connectDatabase($config);
    $metrics = [];
    foreach (array_keys($tables) as $table) {
        $metrics[$table] = scalar($pdo, 'SELECT COUNT(*) FROM `' . $table . '`');
    }
    $metrics['visits_today'] = scalar($pdo, 'SELECT COUNT(*) FROM ovst WHERE vstdate = CURDATE()');
    $metrics['Master log status'] = 'ไม่มีข้อมูลหรือไม่มีสิทธิ์อ่าน';
    foreach (['SHOW MASTER STATUS', 'SHOW BINARY LOG STATUS'] as $sql) {
        try {
            $row = $pdo->query($sql)->fetch(PDO::FETCH_NUM);
            if ($row !== false) {
                $metrics['Master log file'] = (string) ($row[0] ?? '');
                $metrics['Master log position'] = (string) ($row[1] ?? '');
                unset($metrics['Master log status']);
                break;
            }
        } catch (PDOException $exception) {
            // MySQL and MariaDB support different replication status commands.
        }
    }
    return ['metrics' => $metrics, 'tables' => $tables];
}

function loadOpdMetrics(array $config): array
{
    $pdo = connectDatabase($config);
    $metrics = [];
    $metrics['visits_today'] = scalar($pdo, 'SELECT COUNT(*) FROM ovst WHERE vstdate = CURDATE()');
    $metrics['ค่าใช้จ่าย OPD วันนี้'] = scalar(
        $pdo,
        'SELECT COALESCE(SUM(op.sum_price), 0) FROM ovst v '
        . 'LEFT JOIN opitemrece op ON v.vn = op.vn WHERE v.vstdate = CURDATE()'
    );
    $metrics['ค่าใช้จ่าย IPD วันนี้'] = scalar(
        $pdo,
        'SELECT COALESCE(SUM(op.sum_price), 0) FROM ipt i '
        . 'LEFT JOIN opitemrece op ON i.an = op.an WHERE i.dchdate IS NULL'
    );
    $metrics['IPD รับใหม่'] = scalar(
        $pdo,
        'SELECT COUNT(*) FROM ipt WHERE dchdate IS NULL AND regdate = CURDATE()'
    );
    $metrics['รวม Admit เดือนนี้'] = scalar(
        $pdo,
        'SELECT COUNT(*) FROM ipt WHERE YEAR(regdate) = YEAR(CURDATE()) '
        . 'AND MONTH(regdate) = MONTH(CURDATE())'
    );
    $metrics['Diag ครบ'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM vn_stat WHERE vstdate = CURDATE() AND pdx IS NOT NULL AND pdx <> ''"
    );
    $metrics['Diag ไม่ครบ'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM vn_stat WHERE vstdate = CURDATE() AND (pdx IS NULL OR pdx = '')"
    );
    $metrics['Authen Code ครบ'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM ovst o LEFT JOIN visit_pttype v ON v.vn = o.vn "
        . "WHERE o.vstdate = CURDATE() AND v.auth_code IS NOT NULL AND v.auth_code <> ''"
    );
    $metrics['Authen Code ไม่ครบ'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM ovst o LEFT JOIN patient p ON p.hn = o.hn "
        . "LEFT JOIN visit_pttype v ON v.vn = o.vn WHERE o.vstdate = CURDATE() "
        . "AND (v.auth_code IS NULL OR v.auth_code = '') AND p.nationality = 99 "
        . 'AND o.pttype <> 10 AND o.an IS NOT NULL'
    );
    $metrics['Claim Code เบิกจ่ายครบ'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM ovst o LEFT JOIN rcpt_debt v ON v.vn = o.vn "
        . "JOIN pttype p ON p.pttype = v.pttype WHERE o.vstdate = CURDATE() "
        . "AND p.pttype_eclaim_id = '17' AND v.sss_approval_code > 0"
    );
    $metrics['Claim Code เบิกจ่ายไม่ครบ'] = scalar(
        $pdo,
        "SELECT GREATEST((SELECT COUNT(*) FROM ovst o JOIN pttype p ON p.pttype = o.pttype "
        . "WHERE o.vstdate = CURDATE() AND p.pttype_eclaim_id = '17') - "
        . "(SELECT COUNT(*) FROM ovst o LEFT JOIN rcpt_debt v ON v.vn = o.vn "
        . "JOIN pttype p ON p.pttype = v.pttype WHERE o.vstdate = CURDATE() "
        . "AND p.pttype_eclaim_id = '17' AND v.sss_approval_code > 0), 0)"
    );
    $metrics['OPD'] = grouped(
        $pdo,
        "SELECT COALESCE(vt.visit_type_name, CONCAT('ประเภท ', v.visit_type)) AS label, "
        . 'COUNT(*) AS value FROM ovst v '
        . 'LEFT JOIN visit_type vt ON vt.visit_type = v.visit_type '
        . 'WHERE v.vstdate = CURDATE() AND v.visit_type IS NOT NULL '
        . 'GROUP BY v.visit_type ORDER BY v.visit_type'
    );
    $metrics['จำนวนผู้รับบริการ ตามห้องตรวจ'] = grouped(
        $pdo,
        "SELECT COALESCE(d.department, 'ไม่ระบุห้องตรวจ') AS label, COUNT(*) AS value "
        . 'FROM ovst v LEFT JOIN kskdepartment d ON d.depcode = v.main_dep '
        . 'WHERE v.vstdate = CURDATE() GROUP BY v.main_dep '
        . 'ORDER BY COUNT(*) DESC LIMIT 10'
    );
    $metrics['จำนวนผู้รับบริการ ตามสิทธิ์'] = grouped(
        $pdo,
        "SELECT COALESCE(e.name, 'ไม่ระบุสิทธิ์') AS label, COUNT(v.vn) AS value "
        . 'FROM ovst v LEFT JOIN visit_pttype vt ON vt.vn = v.vn '
        . 'LEFT JOIN pttype pt ON pt.pttype = vt.pttype '
        . 'LEFT JOIN pttype_eclaim e ON e.code = pt.pttype_eclaim_id '
        . 'WHERE v.vstdate = CURDATE() AND vt.pttype_number = 1 '
        . 'GROUP BY pt.pttype_eclaim_id ORDER BY COUNT(*) DESC LIMIT 10'
    );
    $metrics['ผู้ป่วยในตามหอผู้ป่วย'] = grouped(
        $pdo,
        "SELECT COALESCE(r.name, 'ไม่ระบุหอผู้ป่วย') AS label, COUNT(*) AS value "
        . 'FROM ipt i LEFT JOIN iptadm a ON a.an = i.an '
        . 'LEFT JOIN roomno r ON r.roomno = a.roomno '
        . 'WHERE i.dchdate IS NULL GROUP BY a.roomno ORDER BY COUNT(*) DESC LIMIT 10'
    );
    $metrics['OPD TOP 10 DRUG'] = grouped(
        $pdo,
        'SELECT COALESCE(di.name, op.icode) AS label, SUM(op.sum_price) AS value '
        . 'FROM opitemrece op LEFT JOIN drugitems di ON di.icode = op.icode '
        . 'WHERE op.vstdate = CURDATE() AND op.sub_type = 1 AND op.vn IS NOT NULL '
        . 'GROUP BY op.icode ORDER BY SUM(op.sum_price) DESC, COUNT(*) DESC LIMIT 10'
    );
    $metrics['TOP Doctor DxTxt'] = scalar(
        $pdo,
        "SELECT COUNT(*) FROM ovst o LEFT JOIN ovst_doctor_diag d ON d.vn = o.vn "
        . "WHERE o.vstdate = CURDATE() AND o.diag_text IS NOT NULL "
        . "AND o.diag_text <> '' AND (d.diag_text IS NULL OR d.diag_text = '')"
    );
    return $metrics;
}

function describeDatabaseError(Throwable $error): string
{
    for ($cause = $error; $cause !== null; $cause = $cause->getPrevious()) {
        if ($cause instanceof PDOException) {
            $info = $cause->errorInfo ?? [];
            $code = (int) ($info[1] ?? 0);
            $state = (string) ($info[0] ?? $cause->getCode());
            if ($code === 1045 || $state === '28000') {
                return 'MySQL ปฏิเสธบัญชี ตรวจ Username/Password และสิทธิ์จากเครื่องเว็บ';
            }
            if ($code === 1044 || $code === 1049) {
                return 'เข้า Database ไม่ได้ ตรวจชื่อฐานข้อมูลและสิทธิ์ของบัญชี';
            }
            if ($code === 1130) {
                return 'MySQL ไม่อนุญาตการเชื่อมต่อจาก IP ของเครื่องเว็บ';
            }
            if (in_array($code, [2002, 2003, 2005, 2006], true)) {
                return 'เชื่อมต่อ Host/Port ไม่ได้ ตรวจเครือข่าย, firewall และการอนุญาต IP ของเครื่องเว็บ';
            }
            if (stripos($cause->getMessage(), 'ssl') !== false
                || stripos($cause->getMessage(), 'tls') !== false) {
                return 'เชื่อมต่อ TLS ไม่สำเร็จ ตรวจใบรับรองและตำแหน่งไฟล์ CA';
            }
            if (str_starts_with($state, '08')) {
                return 'การเชื่อมต่อ MySQL หลุด ตรวจเครือข่ายและ firewall';
            }
        }
    }
    if ($error instanceof InvalidArgumentException || $error instanceof RuntimeException) {
        return $error->getMessage();
    }
    return 'ตรวจ Host, Port, Database, Username/Password และสิทธิ์อ่านข้อมูล';
}

$action = $_GET['action'] ?? '';
$appConfig = appConfig();

try {
    if ($action === 'bootstrap' && $_SERVER['REQUEST_METHOD'] === 'GET') {
        respond(200, [
            'configured' => true,
            'authenticated' => ($_SESSION['authenticated'] ?? false) === true,
            'csrf' => $_SESSION['csrf'],
        ]);
    }

    if ($action === 'login' && $_SERVER['REQUEST_METHOD'] === 'POST') {
        requireCsrf();
        $body = readBody();
        $attempts = (int) ($_SESSION['login_attempts'] ?? 0);
        $lastAttempt = (int) ($_SESSION['last_login_attempt'] ?? 0);
        if ($attempts >= 5 && time() - $lastAttempt < 900) {
            respond(429, ['error' => 'ลองเข้าสู่ระบบหลายครั้งเกินไป กรุณารอ 15 นาที']);
        }
        if (!password_verify((string) ($body['password'] ?? ''), $appConfig['web_password_hash'])) {
            $_SESSION['login_attempts'] = $attempts + 1;
            $_SESSION['last_login_attempt'] = time();
            respond(401, ['error' => 'รหัสผ่านไม่ถูกต้อง']);
        }
        session_regenerate_id(true);
        $_SESSION['authenticated'] = true;
        $_SESSION['csrf'] = bin2hex(random_bytes(32));
        $_SESSION['login_attempts'] = 0;
        respond(200, ['ok' => true, 'csrf' => $_SESSION['csrf']]);
    }

    if ($action === 'logout' && $_SERVER['REQUEST_METHOD'] === 'POST') {
        requireLogin();
        requireCsrf();
        $_SESSION = [];
        session_regenerate_id(true);
        $_SESSION['csrf'] = bin2hex(random_bytes(32));
        respond(200, ['ok' => true]);
    }

    requireLogin();

    if ($action === 'settings' && $_SERVER['REQUEST_METHOD'] === 'GET') {
        $settings = loadSettings($appConfig);
        $sources = [];
        foreach ($settings['sources'] as $source) {
            $sources[] = [
                'id' => $source['id'],
                'name' => $source['name'],
                'config' => publicDatabase($source['config']),
            ];
        }
        respond(200, [
            'main' => publicDatabase($settings['main']),
            'sources' => $sources,
            'refreshMinutes' => (int) $settings['refreshMinutes'],
        ]);
    }

    if ($action === 'save-settings' && $_SERVER['REQUEST_METHOD'] === 'POST') {
        requireCsrf();
        $body = readBody();
        $previous = loadSettings($appConfig);
        $refresh = (int) ($body['refreshMinutes'] ?? 5);
        if (!in_array($refresh, [1, 5, 10, 15, 30], true)) {
            throw new InvalidArgumentException('รอบรีเฟรชต้องเป็น 1, 5, 10, 15 หรือ 30 นาที');
        }
        $previousById = [];
        foreach ($previous['sources'] as $source) {
            $previousById[$source['id']] = $source;
        }
        $sources = [];
        $names = [];
        $inputSources = $body['sources'] ?? [];
        if (!is_array($inputSources) || count($inputSources) > 10) {
            throw new InvalidArgumentException('เพิ่มฐานข้อมูล Sync ได้ไม่เกิน 10 เครื่อง');
        }
        foreach ($inputSources as $sourceInput) {
            if (!is_array($sourceInput)) {
                throw new InvalidArgumentException('รายการฐานข้อมูล Sync ไม่ถูกต้อง');
            }
            $id = (string) ($sourceInput['id'] ?? '');
            $name = trim((string) ($sourceInput['name'] ?? ''));
            if ($name === '' || strlen($name) > 60) {
                throw new InvalidArgumentException('กรุณาตั้งชื่อฐานข้อมูล Sync (ไม่เกิน 60 ตัวอักษร)');
            }
            $nameKey = function_exists('mb_strtolower') ? mb_strtolower($name, 'UTF-8') : strtolower($name);
            if (isset($names[$nameKey])) {
                throw new InvalidArgumentException('ชื่อฐานข้อมูล Sync ซ้ำกัน');
            }
            $names[$nameKey] = true;
            $old = $previousById[$id] ?? [];
            $sources[] = [
                'id' => $id !== '' ? $id : bin2hex(random_bytes(12)),
                'name' => $name,
                'config' => normalizeDatabase(
                    (array) ($sourceInput['config'] ?? []),
                    $old['config'] ?? $previous['main']
                ),
            ];
        }
        $mainInput = (array) ($body['main'] ?? []);
        $mainIsBlank = trim((string) ($mainInput['host'] ?? '')) === ''
            && trim((string) ($mainInput['username'] ?? '')) === ''
            && (string) ($mainInput['password'] ?? '') === ''
            && in_array(trim((string) ($mainInput['database'] ?? 'hos')), ['', 'hos'], true)
            && in_array(trim((string) ($mainInput['port'] ?? '3306')), ['', '3306'], true)
            && empty($previous['main']['host']);
        $main = $mainIsBlank
            ? array_merge(emptyDatabase(), [
                'useTls' => filter_var($mainInput['useTls'] ?? true, FILTER_VALIDATE_BOOLEAN),
                'tlsCa' => trim((string) ($mainInput['tlsCa'] ?? '')),
            ])
            : normalizeDatabase($mainInput, $previous['main']);
        saveSettings($appConfig, [
            'main' => $main,
            'sources' => $sources,
            'refreshMinutes' => $refresh,
        ]);
        respond(200, ['ok' => true]);
    }

    if ($action === 'test-connection' && $_SERVER['REQUEST_METHOD'] === 'POST') {
        requireCsrf();
        $body = readBody();
        $existingSettings = loadSettings($appConfig);
        $previous = [];
        if (($body['target'] ?? '') === 'main') {
            $previous = $existingSettings['main'];
        } elseif (($body['target'] ?? '') === 'source') {
            $previous = $existingSettings['main'];
            foreach ($existingSettings['sources'] as $source) {
                if ($source['id'] === (string) ($body['id'] ?? '')) {
                    $previous = $source['config'];
                    break;
                }
            }
        }
        $databaseInput = ($body['target'] ?? '') === 'source'
            ? (array) ($body['config'] ?? [])
            : $body;
        $connection = normalizeDatabase($databaseInput, $previous);
        $pdo = connectDatabase($connection);
        if ((string) $pdo->query('SELECT 1')->fetchColumn() !== '1') {
            throw new RuntimeException('ทดสอบ SELECT 1 ไม่สำเร็จ');
        }
        respond(200, ['ok' => true, 'message' => 'เชื่อมต่อสำเร็จ (SELECT 1 ผ่าน)']);
    }

    if ($action === 'dashboard' && $_SERVER['REQUEST_METHOD'] === 'GET') {
        $settings = loadSettings($appConfig);
        $type = $_GET['type'] ?? '';
        if ($type === 'opd') {
            try {
                respond(200, [
                    'ok' => true,
                    'updatedAt' => date(DATE_ATOM),
                    'metrics' => loadOpdMetrics($settings['main']),
                ]);
            } catch (Throwable $error) {
                respond(200, [
                    'ok' => false,
                    'error' => describeDatabaseError($error),
                ]);
            }
        }
        if ($type === 'sync') {
            $results = [];
            foreach ($settings['sources'] as $source) {
                try {
                    $results[] = [
                        'id' => $source['id'],
                        'name' => $source['name'],
                        'host' => $source['config']['host'],
                        'ok' => true,
                        'metrics' => loadSyncMetrics($source['config']),
                    ];
                } catch (Throwable $error) {
                    $results[] = [
                        'id' => $source['id'],
                        'name' => $source['name'],
                        'host' => $source['config']['host'],
                        'ok' => false,
                        'error' => describeDatabaseError($error),
                    ];
                }
            }
            respond(200, [
                'ok' => true,
                'updatedAt' => date(DATE_ATOM),
                'results' => $results,
            ]);
        }
        respond(400, ['error' => 'ไม่รู้จัก Dashboard ที่ร้องขอ']);
    }

    respond(404, ['error' => 'ไม่พบ API ที่ร้องขอ']);
} catch (InvalidArgumentException $error) {
    respond(400, ['error' => $error->getMessage()]);
} catch (Throwable $error) {
    error_log('HOSxP web dashboard error: ' . $error->getMessage());
    respond(500, ['error' => 'ระบบทำงานไม่สำเร็จ กรุณาตรวจสอบ PHP error log และการตั้งค่าเซิร์ฟเวอร์']);
}
