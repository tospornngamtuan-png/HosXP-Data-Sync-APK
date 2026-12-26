# HOSxP Data Sync Web Dashboard

เว็บ PHP ที่แสดงข้อมูลจริงจาก MySQL/MariaDB ตาม SQL และหน้าสถานะในแอป Android ไม่ได้ฝัง Grafana และไม่เก็บรหัสผ่านฐานข้อมูลไว้ใน browser

## สิ่งที่ต้องมี

- PHP 8.0 ขึ้นไป พร้อมส่วนขยาย `pdo_mysql` และ `openssl`
- MySQL/MariaDB ที่เครื่อง PHP server ติดต่อได้ผ่าน LAN หรือ VPN
- เว็บเซิร์ฟเวอร์ที่รองรับ HTTPS

## ติดตั้ง

1. อัปโหลดโฟลเดอร์ `web-dashboard` ไปยัง PHP server และตั้ง Document Root ให้ชี้ไปที่ `web-dashboard/public` ไฟล์ `app-config.php` และโฟลเดอร์ `storage` ต้องอยู่นอก Document Root
2. คัดลอก `app-config.example.php` เป็น `app-config.php` ที่โฟลเดอร์ `web-dashboard` (โฟลเดอร์เดียวกับ `public` และ `storage`)
3. สร้างรหัสผ่านสำหรับเข้าเว็บและกุญแจเข้ารหัสด้วย PHP CLI:

   ```powershell
   php -r "echo password_hash('ใส่รหัสผ่านเว็บที่เดายาก', PASSWORD_DEFAULT), PHP_EOL;"
   php -r "echo bin2hex(random_bytes(32)), PHP_EOL;"
   ```

4. นำ hash และค่า hex ที่ได้ไปแทนค่าใน `app-config.php`:

   ```php
   <?php
   return [
       'web_password_hash' => 'ผลลัพธ์จาก password_hash',
       'encryption_key' => 'ผลลัพธ์ hex จำนวน 64 ตัวอักษร',
   ];
   ```

   อย่าเผยแพร่หรือ commit `app-config.php` หากทำกุญแจเข้ารหัสหาย จะถอดรหัสค่าฐานข้อมูลที่บันทึกไว้ไม่ได้
5. ให้ PHP เขียนโฟลเดอร์ `storage` ได้ โฟลเดอร์นี้จะเก็บค่าฐานข้อมูลที่เข้ารหัสแล้ว และควรอยู่บนดิสก์ที่เข้าถึงได้เฉพาะบัญชี PHP/ผู้ดูแลระบบ
6. เปิด URL ของเว็บ เข้าสู่ระบบด้วยรหัสผ่านเว็บ แล้วกด **ตั้งค่าฐานข้อมูล** เพื่อกรอก Host, Port, Database, Username และ Password จากนั้นกด **ทดสอบการเชื่อมต่อ** และบันทึก

หากเว็บโฮสต์ไม่สามารถตั้ง Document Root เป็น `public` ได้ ให้ขอผู้ให้บริการตั้งค่าให้ หรือปรับตำแหน่ง config/storage ให้พ้นจาก Document Root ก่อน อย่าอัปโหลด `app-config.php` หรือไฟล์ `storage/settings.enc` ไว้ในพื้นที่ที่เว็บเข้าถึงได้โดยตรง

## เชื่อมต่อฐานข้อมูล

- กรอกข้อมูลฐานหลักสำหรับ Dashboard **OPD Pathiu**
- เพิ่มฐานในส่วน **ฐานข้อมูลสำหรับ Sync** ทีละเครื่อง เช่น `Master`, `Slave 1` และ `Slave 2`
- ช่องรหัสผ่านเว้นว่างได้เมื่อแก้ไขข้อมูล เพื่อใช้รหัสผ่านที่บันทึกไว้เดิม
- รหัสผ่านถูกเข้ารหัส AES-256-GCM บน PHP server; API จะไม่ส่งค่ารหัสผ่านกลับไปที่ browser
- เปิด TLS ไว้ และใส่ path ของไฟล์ CA บน PHP server หาก MySQL ใช้ CA เฉพาะ
- ตั้ง MySQL account แบบอ่านอย่างเดียวเฉพาะ schema/table ที่ต้องใช้ และจำกัด IP/firewall ให้รับเฉพาะ PHP server ผ่าน LAN/VPN อย่าเปิด MySQL port สู่ Internet
- การอ่าน `Master log file/position` อาจต้องเพิ่มสิทธิ์ replication status ให้บัญชี MySQL ตามเวอร์ชันของ MySQL/MariaDB

## ข้อมูลที่แสดง

- **HOSxP Data Sync Status**: จำนวน record ในตาราง `ovst`, `vn_stat`, `an_stat`, `opdscreen`, `opitemrece`, `ipt`, `ovstdiag`, `ovst_doctor_diag`, `lab_order`, `lab_head`, `er_regist`, `patient`, `person`, จำนวนผู้รับบริการวันนี้ และสถานะ Binary Log ของแต่ละฐาน
- **OPD Pathiu**: ผู้รับบริการวันนี้, ค่าใช้จ่าย OPD/IPD, Admit, Diag, Authen Code, Claim Code, ประเภทผู้รับบริการ, ห้องตรวจ, สิทธิ์, หอผู้ป่วย, ยา 10 อันดับ และ TOP Doctor DxTxt
- ตั้งรอบรีเฟรชได้ 1, 5, 10, 15 หรือ 30 นาที การรีเฟรชทำงานขณะเปิดหน้า Dashboard อยู่เท่านั้น

หน้าเว็บต้องเข้าถึงได้ผ่าน HTTPS เมื่อใช้งานจริง ส่วนฐานข้อมูลต้องเข้าถึงได้จาก PHP server ด้วย หาก PHP และ MySQL อยู่คนละเครือข่าย ให้เชื่อมผ่าน VPN/เครือข่ายที่อนุมัติและตั้ง firewall ให้เหมาะสม
