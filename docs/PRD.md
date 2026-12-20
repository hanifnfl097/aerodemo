# PRD teknis Crew Roster Manager: backend fase 1 (untuk Claude Code)

Dec 20, 2026 · @Hanif Naufal

## 1. Cara memakai dokumen ini di Claude Code

Dokumen ini adalah satu-satunya sumber kebenaran untuk membangun backend fase 1 Crew Roster Manager, dari repositori kosong sampai API yang bisa dicoba lewat Swagger UI. Claude Code mengerjakannya per milestone (bagian 23); manusia memeriksa hasil tiap milestone sebelum lanjut.

1. Ekspor dokumen ini sebagai Markdown dan simpan di repo sebagai `docs/PRD.md`.
2. Buat repo kosong `crew-roster`, lalu salin templat `CLAUDE.md` dari bagian 2 ke root repo.
3. Jalankan Claude Code di root repo dan mulai dengan plan mode.
4. Tempel prompt milestone M0 dari bagian 23, baca rencananya, lalu setujui eksekusi.
5. Setelah milestone selesai: jalankan `./mvnw verify`, cocokkan dengan Definition of Done milestone itu, merge ke `main`, baru lanjut ke milestone berikutnya.
6. Bila agent menemui angka, aturan, atau perilaku yang tidak tertulis di sini, ia berhenti dan bertanya. Ia tidak menebak.

Dokumen ini adalah spesifikasi, bukan kode. Nama kelas dan signature bersifat arahan: agent boleh menyesuaikan detail implementasi selama kontrak yang disebut tetap sama, yaitu tabel dan kolom, endpoint, kode pelanggaran, dan nilai batas aturan.

| Bagian | Isi | Dibaca agent saat |
| --- | --- | --- |
| 3 sampai 6 | Konteks, stack, konvensi, glosarium | Semua milestone |
| 7 dan 8 | Model data dan migrasi | M1 |
| 9 sampai 11 | Rule engine, aturan, kode pelanggaran | M3 |
| 12 sampai 14 | Konvensi API, endpoint, autentikasi | M1 sampai M5 |
| 15 dan 16 | Konkurensi, audit, alur status | M2 dan M4 |
| 17 | Solver | M5 |
| 18 dan 19 | iCal, notifikasi, data seed | M1 dan M6 |
| 20 sampai 22 | Test, keamanan, build dan CI | M0 dan semua milestone |
| 23 sampai 25 | Milestone, Definition of Done, risiko | Awal tiap milestone |

## 2. Aturan kerja untuk agent

Salin blok di bawah ke `CLAUDE.md` di root repo. Isinya dibaca agent di setiap sesi, jadi hanya memuat aturan keras dan perintah; detail ada di bagian lain dokumen ini.

```markdown
# Crew Roster Manager (AeroDemo Airways, data fiktif)

Spesifikasi lengkap: docs/PRD.md. Baca bagian yang relevan sebelum mengerjakan milestone.

## Perintah
- Build dan test semua modul: ./mvnw verify
- DB lokal: docker compose up -d postgres
- Jalankan API: ./mvnw -pl roster-api spring-boot:run -Dspring-boot.run.profiles=local
- Satu modul: ./mvnw -pl roster-rules test

## Aturan keras
1. Modul roster-rules murni Java: tanpa Spring, tanpa JPA, tanpa jam sistem (Clock disuntik). Dijaga tes ArchUnit.
2. Semua waktu di kode dan database = Instant / timestamptz (UTC). Zona Asia/Jakarta hanya untuk batas bulan dan tahun kalender dan untuk tampilan.
3. Jangan mengubah migrasi Flyway yang sudah ada. Perubahan skema = migrasi baru.
4. Nilai batas aturan hanya dari konfigurasi roster.rules.* (PRD bagian 10). Jangan hardcode angka di logika.
5. Jangan mengarang angka regulasi, endpoint, atau kolom. Bila spesifikasi diam, berhenti dan tanya.
6. Tidak ada data nyata. Semua nama, maskapai, dan rute fiktif.
7. Dependensi di luar daftar PRD bagian 4: tanya dulu.
8. Setiap perubahan perilaku punya tes. Rule engine: tes dulu, baru implementasi.
9. Jangan commit rahasia. Jangan push ke main. Jangan menjalankan perintah destruktif di luar folder repo.

## Gaya
- Kode, tabel, endpoint, pesan commit: Inggris. Penjelasan pelanggaran untuk pengguna: Indonesia, dari messages_id.properties.
- Conventional Commits. Satu milestone = satu branch = satu PR.
- Controller tipis, logika di service, aturan di roster-rules.
- DTO terpisah dari entity. Controller tidak mengembalikan entity.

## Selesai berarti
./mvnw verify hijau, OpenAPI ter-update, Definition of Done milestone terpenuhi, README diperbarui.
```

**Laporan di akhir tiap milestone.** Agent menulis ringkasan pendek: apa yang selesai, tes apa yang ditambah, penyimpangan dari spesifikasi beserta alasannya, dan pertanyaan yang tersisa. Penyimpangan tanpa alasan dianggap kesalahan.

**Kapan agent harus berhenti dan bertanya.** Angka regulasi yang tidak ada di bagian 10; dua bagian dokumen yang bertentangan; kebutuhan dependensi baru; perubahan yang memaksa migrasi pada tabel yang sudah dipakai data seed.

## 3. Ringkasan produk dan batas scope

Crew Roster Manager adalah backend REST API untuk menyusun, memvalidasi, dan menerbitkan roster bulanan pilot dan awak kabin satu maskapai fiktif, AeroDemo Airways. Nilai utamanya ada di rule engine: setiap pelanggaran batas jam terbang, jam tugas, dan istirahat dijelaskan dalam satu kalimat yang menyebut aturan, angka batas, dan kru yang terlibat.

**Skala demo.** Satu tipe pesawat fiktif (A320), sekitar 30 kru (6 captain, 6 first officer, 4 purser, 14 pramugari/pramugara), satu base (CGK), roster satu bulan, sekitar 36 pairing. Semua data fiktif dan dihasilkan oleh seed (bagian 19).

**Tiga peran.** `ADMIN` mengelola data master; `SCHEDULER` menyusun dan menerbitkan roster; `CREW` melihat jadwalnya sendiri dan mengajukan tukar jadwal atau cuti.

**Skenario demo yang harus berjalan di Swagger UI.** Scheduler login, membuat periode roster, menugaskan kru ke pairing, melihat pelanggaran beserta penjelasannya, memperbaikinya, meminta usulan solver, lalu menerbitkan roster. Kru login dan melihat jadwal serta sisa batas jamnya.

| ID | Fitur | Kelompok endpoint | Prioritas | Milestone |
| --- | --- | --- | --- | --- |
| F1 | Data kru dan kualifikasi | crew, qualifications, credentials | P0 | M1 |
| F2 | Data penerbangan dan pairing | airports, aircraft-types, flights, pairings, roster-periods | P0 | M1 dan M2 |
| F3 | Penugasan manual dengan validasi | assignments, validation | P0 | M2 dan M3 |
| F4 | Login dan peran | auth, users | P0 | M1 |
| F5 | Jadwal pribadi kru | me/schedule, me/limits | P0 | M4 |
| F6 | Audit log dan edit bersamaan | audit-events, versi optimistik | P1 | M2 dan M4 |
| F7 | Auto-suggest roster | solver-runs | P1 | M5 |
| F8 | Tukar jadwal dan cuti | swap-requests, leave-requests | P1 | M5 |
| F9 | Pengingat kedaluwarsa | notifications | P1 | M6 |
| F10 | Ekspor kalender | me/schedule.ics | P2 | M6 |
| F11 | Laporan beban kerja | reports/workload | P2 | M6 |

**Di luar scope fase 1.** Antarmuka web (fase 2), augmented crew, split duty, perpanjangan FDP, FRMS, penyesuaian aklimatisasi zona waktu, integrasi dengan sistem maskapai nyata, payroll, multi-maskapai, push notification ke ponsel, dan pengiriman email sungguhan (notifikasi hanya tersimpan di database).

**Aturan pemotongan scope.** Bila waktu mepet, urutan yang dikorbankan: F11, F10, F9, F8, F7. Rule engine dan penugasan manual (F3) tidak pernah dipotong. Endpoint baru yang ditambahkan sesudah kontrak API dibekukan bersifat tambahan dan tidak merusak kontrak.

## 4. Stack, versi, dan struktur repositori

Stack mengikuti keahlian pengembang: Java dan Spring Boot di backend, PostgreSQL sebagai database. Versi pasti dipilih agent pada M0 dan dicatat di `docs/adr/0001-versions.md`: Java 21 LTS sebagai minimum, dan Spring Boot rilis stabil terbaru yang masih mendapat dukungan open source. Agent memeriksa kecocokan springdoc-openapi, Testcontainers, jqwik, dan Flyway dengan lini Spring Boot yang dipilih sebelum menulis kode, dan tidak memakai versi milestone atau RC.

| Komponen | Pilihan | Catatan |
| --- | --- | --- |
| Bahasa | Java 21 LTS | Record, sealed interface, dan switch pattern dipakai di roster-rules |
| Framework | Spring Boot: Web MVC, Validation, Data JPA, Security, Actuator | Tanpa WebFlux |
| Build | Maven dengan Maven Wrapper, multi-module | `./mvnw verify` menjalankan semua |
| Database | PostgreSQL 16 atau lebih baru | Butuh ekstensi `btree_gist` |
| Migrasi | Flyway dengan `flyway-database-postgresql` | `ddl-auto=validate`, Hibernate tidak membuat skema |
| Autentikasi | Spring Security, resource server JWT (Nimbus) | Access token 15 menit, refresh token 7 hari disimpan sebagai hash |
| Dokumentasi API | springdoc-openapi, Swagger UI | Demo publik fase 1 |
| Solver | OR-Tools CP-SAT lewat `com.google.ortools:ortools-java` | Hanya di modul roster-solver |
| Pemetaan DTO | MapStruct | Boleh diganti mapper manual bila ada kendala |
| iCal | ical4j | Hanya untuk F10 |
| Test | JUnit 5, AssertJ, Mockito, jqwik, Testcontainers PostgreSQL, ArchUnit, Spring Security Test | Tanpa H2: tes memakai PostgreSQL sungguhan |
| Kualitas | Spotless (format), JaCoCo (cakupan) | Cakupan roster-rules minimal 90 persen baris |
| Log dan metrik | Logging terstruktur bawaan Spring Boot, Actuator, Micrometer | Profil `prod` menulis JSON |
| Kontainer | Dockerfile multi-stage, Docker Compose | Compose menjalankan postgres, api, solver |
| CI | GitHub Actions | Build, tes, dan image Docker pada tiap PR |

**Struktur repositori**

```text
crew-roster/
  pom.xml                parent POM: dependencyManagement, versi plugin
  mvnw  .mvn/
  CLAUDE.md  README.md
  docs/
    PRD.md  adr/  api/openapi.json
  http/                  berkas .http untuk tiap kelompok endpoint
  postman/               koleksi Postman
  docker/                Dockerfile api dan solver, compose.yaml
  roster-rules/          Java murni: model, aturan, engine
  roster-persistence/    entity JPA, repository, migrasi Flyway, pemuat input aturan
  roster-api/            aplikasi Spring Boot web
  roster-solver/         aplikasi Spring Boot worker tanpa web
  .github/workflows/ci.yml
```

**Arah dependensi antar modul.** `roster-api` bergantung pada `roster-persistence`; `roster-solver` bergantung pada `roster-persistence`; `roster-persistence` bergantung pada `roster-rules`; `roster-rules` tidak bergantung pada modul lain dan tidak memakai Spring atau JPA. Arah ini dijaga tes ArchUnit di M0.

**Package.** Paket dasar `com.aerodemo.roster`. Di `roster-api`, kode diatur per fitur, bukan per lapisan: `auth`, `crew`, `flight`, `pairing`, `assignment`, `validation`, `schedule`, `audit`, `swap`, `leave`, `solver`, `notification`, `report`, dan `common` (format galat, paging, konfigurasi). Tiap paket fitur memuat controller, service, dan DTO miliknya.

## 5. Konvensi kode dan arsitektur

**Lapisan.** Controller menerima dan memvalidasi request lalu memanggil service; service memegang transaksi dan logika aplikasi; repository hanya mengakses data. Aturan bisnis roster hidup di `roster-rules`, bukan di service. Controller tidak pernah mengembalikan entity; DTO berupa `record`.

**Waktu.** Semua instan waktu bertipe `Instant` di kode dan `timestamptz` di database, ditulis di JSON sebagai ISO 8601 UTC, contoh `2027-01-05T03:15:00Z`. Tanggal tanpa jam (periode roster, cuti, masa berlaku kredensial) bertipe `LocalDate` dan dibaca dalam zona `roster.calendar-zone` (default `Asia/Jakarta`). Zona itu juga menentukan batas bulan dan tahun kalender untuk aturan jam kumulatif. Kode tidak memanggil `Instant.now()` langsung; ia memakai bean `Clock`.

**Identitas.** Primary key semua tabel bertipe `uuid` dengan default `gen_random_uuid()`. API hanya memakai UUID.

**Penamaan.** Tabel dan kolom `snake_case`, nama tabel jamak (`crew_members`). Endpoint huruf kecil dengan tanda hubung (`roster-periods`). Properti JSON `camelCase`. Nilai enum `UPPER_SNAKE_CASE`.

**Injeksi dependensi.** Hanya lewat constructor. Tanpa Lombok. Tanpa `@Autowired` pada field.

**Konfigurasi.** `application.yml` dengan profil `local`, `test`, dan `prod`. Semua nilai yang berbeda antar lingkungan dibaca dari variabel lingkungan. Properti aplikasi dikelompokkan di bawah `roster.*` dan dibaca lewat `@ConfigurationProperties` berbentuk record.

**Galat.** Satu `@RestControllerAdvice` menerjemahkan semua pengecualian ke format galat bagian 12. Stack trace tidak pernah keluar ke klien.

**Log.** Header `X-Request-Id` diteruskan atau dibuat, lalu dimasukkan ke MDC. Log memuat nomor pegawai, tidak memuat nama lengkap.

**Gaya kode.** Spotless dengan google-java-format, lebar 100 kolom. Tes unit bernama `*Test`, tes integrasi bernama `*IT` dan dijalankan Failsafe.

| Keputusan | Alasan |
| --- | --- |
| Rule engine di modul Java murni | Dites cepat tanpa database, dipakai ulang oleh API dan solver, dan bisa dibaca penguji tanpa mengenal Spring |
| Pencegahan tumpang tindih lewat exclusion constraint PostgreSQL | Balapan dua permintaan bersamaan tetap ditolak database walau pemeriksaan di aplikasi lolos |
| Solver sebagai proses terpisah dengan antrean di tabel | Komputasi CPU tidak menahan API, dan worker bisa mati tanpa menjatuhkan API |
| Optimistic locking pada assignment dan periode | Dua scheduler yang mengedit bersamaan mendapat HTTP 409, bukan saling menimpa |
| Nilai batas aturan di konfigurasi | Angka regulasi bisa dikoreksi setelah ditinjau pilot tanpa mengubah logika |
| Penjelasan pelanggaran dibuat di engine | Pesan sama untuk API, solver, dan nanti frontend |

Setiap keputusan arsitektur baru yang tidak ada di dokumen ini dicatat agent sebagai ADR pendek di `docs/adr/`, berisi konteks, keputusan, dan alasan.

## 6. Glosarium domain

Istilah di bawah dipakai persis seperti ini di kode, tabel, dan API. Definisi sengaja disederhanakan untuk demo dan bukan kutipan regulasi.

| Istilah | Definisi dalam sistem ini |
| --- | --- |
| Roster | Kumpulan penugasan seluruh kru untuk satu periode roster |
| Periode roster (`roster_period`) | Rentang tanggal bulanan, berstatus `DRAFT`, `PUBLISHED`, atau `ARCHIVED` |
| Leg | Satu penerbangan dari satu bandara ke bandara lain dengan jam berangkat dan tiba terjadwal |
| Pairing | Urutan leg yang dikerjakan satu set kru sebagai satu paket, bisa mencakup beberapa hari dan menginap di luar base |
| Duty | Satu hari kerja dalam pairing: dari lapor sampai bebas tugas. Satu pairing berisi satu atau lebih duty |
| Report time | Waktu lapor kru = keberangkatan leg pertama duty dikurangi `report-offset` (kokpit 60 menit, kabin 75 menit, dapat dikonfigurasi) |
| Release time | Waktu bebas tugas = kedatangan leg terakhir duty ditambah 30 menit (dapat dikonfigurasi) |
| FDP | Flight duty period: release time dikurangi report time untuk satu duty |
| Flight time | Jumlah waktu terjadwal tiap leg (kedatangan dikurangi keberangkatan). Pendekatan block time terjadwal, bukan jam aktual |
| Istirahat | Selang antara release time satu duty dan report time duty berikutnya milik kru yang sama |
| Layover | Istirahat yang dijalani di luar base di tengah pairing |
| Base | Bandara asal kru; semua kru demo berbasis di CGK |
| Posisi | Peran di pesawat: `CAPTAIN`, `FIRST_OFFICER`, `PURSER`, `FLIGHT_ATTENDANT` |
| Komplemen | Jumlah kru per posisi yang dibutuhkan suatu tipe pesawat |
| Kualifikasi | Type rating: izin kru mengawaki tipe pesawat tertentu pada rentang tanggal tertentu |
| Kredensial | Dokumen atau pelatihan berbatas waktu: lisensi, medical, pelatihan berkala |
| Absensi | Rentang tanggal kru tidak boleh ditugaskan: cuti, sakit, pelatihan |
| Penugasan (`assignment`) | Penempatan satu kru pada satu posisi di satu pairing |
| Pelanggaran (`violation`) | Temuan rule engine: kode, tingkat keparahan, kru dan penugasan terkait, nilai aktual dan batas, serta kalimat penjelasan |
| Tingkat keparahan | `ERROR` bila melanggar batas yang tak boleh dilewati; `WARNING` bila mendekati batas atau melanggar pedoman lunak |
| Validasi dry-run | Pemeriksaan penugasan yang diusulkan tanpa menyimpannya |
| Solver run | Satu permintaan usulan roster otomatis beserta statusnya |
| Terbit (`publish`) | Mengunci periode roster agar kru dapat melihatnya; perubahan sesudahnya lewat jalur khusus |

## 7. Model data: enum dan tabel lengkap

Skema di bawah adalah kontrak untuk migrasi Flyway (bagian 8). Nama tabel dan kolom tidak boleh diubah tanpa memperbarui dokumen ini.

**Konvensi semua tabel.** Setiap tabel punya `id uuid primary key default gen_random_uuid()` dan `created_at timestamptz not null default now()`. Tabel bertanda (V) juga punya `updated_at timestamptz not null default now()` dan `version bigint not null default 0` untuk optimistic locking JPA (`@Version`). Enum disimpan sebagai `varchar` dengan CHECK constraint, bukan tipe enum PostgreSQL, supaya migrasi sederhana. Foreign key memakai `ON DELETE RESTRICT`. Tidak ada penghapusan lunak: data master dinonaktifkan lewat kolom status.

**Enum**

| Enum | Nilai |
| --- | --- |
| `role_group` | `COCKPIT`, `CABIN` |
| `position` | `CAPTAIN`, `FIRST_OFFICER` (kelompok `COCKPIT`); `PURSER`, `FLIGHT_ATTENDANT` (kelompok `CABIN`) |
| `user_role` | `ADMIN`, `SCHEDULER`, `CREW` |
| `crew_status` | `ACTIVE`, `INACTIVE` |
| `credential_type` | `LICENSE`, `MEDICAL`, `RECURRENT_TRAINING`, `SEP_TRAINING` |
| `absence_type` | `ANNUAL_LEAVE`, `SICK`, `TRAINING`, `OTHER` |
| `period_status` | `DRAFT`, `PUBLISHED`, `ARCHIVED` |
| `flight_status` | `SCHEDULED`, `CANCELLED` |
| `assignment_source` | `MANUAL`, `SOLVER`, `SWAP` |
| `leave_status` | `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED` |
| `swap_status` | `PENDING_PEER`, `PENDING_SCHEDULER`, `APPROVED`, `REJECTED`, `CANCELLED`, `EXPIRED` |
| `solver_status` | `QUEUED`, `RUNNING`, `SUCCEEDED`, `INFEASIBLE`, `TIMEOUT`, `FAILED`, `CANCELLED` |
| `notification_type` | `CREDENTIAL_EXPIRING`, `ROSTER_PUBLISHED`, `ASSIGNMENT_CHANGED`, `SWAP_REQUESTED`, `SWAP_DECIDED`, `LEAVE_DECIDED` |
| `severity` | `ERROR`, `WARNING` |

### 7.1 Data referensi

**`airports`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `iata_code` | `char(3)` | Wajib, unik |
| `icao_code` | `char(4)` | Unik, boleh kosong |
| `name` | `varchar(120)` | Wajib |
| `city` | `varchar(80)` | Wajib |
| `timezone` | `varchar(64)` | Wajib, nama zona IANA, divalidasi dengan `ZoneId.of` |

**`aircraft_types`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `code` | `varchar(10)` | Wajib, unik, contoh `A320` |
| `name` | `varchar(80)` | Wajib |

**`aircraft_type_complements`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `aircraft_type_id` | `uuid` | FK ke `aircraft_types` |
| `position` | `varchar(20)` | Enum `position` |
| `required_count` | `smallint` | CHECK lebih dari 0; unik bersama `aircraft_type_id` dan `position` |

Data seed A320 fiktif: `CAPTAIN` 1, `FIRST_OFFICER` 1, `PURSER` 1, `FLIGHT_ATTENDANT` 3.

### 7.2 Pengguna dan sesi

**`users`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `username` | `varchar(60)` | Wajib, unik, huruf kecil |
| `password_hash` | `varchar(100)` | Hash bcrypt, tidak pernah keluar lewat API |
| `role` | `varchar(10)` | Enum `user_role` |
| `crew_member_id` | `uuid` | FK ke `crew_members`, unik; wajib terisi bila `role = CREW`, harus kosong bila bukan |
| `enabled` | `boolean` | Default true |
| `failed_login_count` | `int` | Default 0, direset saat login berhasil |
| `locked_until` | `timestamptz` | Terisi setelah 5 kali gagal berturut-turut, kunci 15 menit |

**`refresh_tokens`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `user_id` | `uuid` | FK ke `users` |
| `token_hash` | `char(64)` | SHA-256 heksadesimal dari token, unik. Token mentah tidak disimpan |
| `expires_at` | `timestamptz` | Wajib |
| `revoked_at` | `timestamptz` | Terisi saat logout atau rotasi |
| `replaced_by_id` | `uuid` | FK ke `refresh_tokens`, untuk mendeteksi pemakaian ulang token lama |

### 7.3 Kru dan kelayakan

**`crew_members`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `employee_no` | `varchar(12)` | Wajib, unik, contoh `AD-1001` |
| `full_name` | `varchar(120)` | Wajib, nama fiktif |
| `role_group` | `varchar(10)` | Enum `role_group` |
| `position` | `varchar(20)` | Enum `position`; CHECK konsisten dengan `role_group` |
| `base_airport_id` | `uuid` | FK ke `airports` |
| `status` | `varchar(10)` | Enum `crew_status`, default `ACTIVE` |
| `hired_on` | `date` | Wajib |

**`crew_qualifications`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `aircraft_type_id` | `uuid` | FK ke `aircraft_types` |
| `valid_from` | `date` | Wajib |
| `valid_until` | `date` | Boleh kosong (tanpa batas); CHECK lebih besar dari `valid_from` bila terisi |

Unik pada `(crew_member_id, aircraft_type_id, valid_from)`.

**`crew_credentials`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `type` | `varchar(24)` | Enum `credential_type` |
| `valid_from` | `date` | Wajib |
| `valid_until` | `date` | Wajib; CHECK lebih besar dari `valid_from` |
| `reference_no` | `varchar(40)` | Boleh kosong, nomor fiktif |

Indeks pada `(crew_member_id, type, valid_until)`. Kredensial yang berlaku pada suatu tanggal adalah yang `valid_from <= tanggal <= valid_until`.

**`crew_hour_baselines`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `calendar_year` | `smallint` | Tahun kalender |
| `flight_minutes` | `int` | CHECK tidak negatif. Jam terbang tahun itu sebelum data pertama masuk sistem; dipakai R04 |

Unik pada `(crew_member_id, calendar_year)`.

**`crew_absences`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `type` | `varchar(16)` | Enum `absence_type` |
| `start_date` | `date` | Wajib |
| `end_date` | `date` | Wajib, inklusif; CHECK tidak kurang dari `start_date` |
| `leave_request_id` | `uuid` | FK ke `leave_requests`, kosong bila dibuat admin |
| `note` | `varchar(200)` | Boleh kosong |

Constraint: `EXCLUDE USING gist (crew_member_id WITH =, daterange(start_date, end_date, '[]') WITH &&)`, jadi absensi satu kru tidak boleh tumpang tindih. Absensi menutup rentang `start_date` pukul 00:00 sampai `end_date` plus satu hari pukul 00:00 dalam zona `roster.calendar-zone`.

### 7.4 Periode, penerbangan, dan pairing

**`roster_periods`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `name` | `varchar(60)` | Wajib, unik, contoh `2027-01` |
| `start_date` | `date` | Wajib |
| `end_date` | `date` | Wajib, inklusif; CHECK tidak kurang dari `start_date` |
| `status` | `varchar(10)` | Enum `period_status`, default `DRAFT` |
| `published_at` | `timestamptz` | Terisi saat terbit |
| `published_by` | `uuid` | FK ke `users` |

Constraint: `EXCLUDE USING gist (daterange(start_date, end_date, '[]') WITH &&)`, jadi dua periode tidak boleh tumpang tindih.

**`flights`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `roster_period_id` | `uuid` | FK ke `roster_periods` |
| `flight_no` | `varchar(8)` | Wajib, contoh `AD201` |
| `origin_id` | `uuid` | FK ke `airports` |
| `destination_id` | `uuid` | FK ke `airports`; CHECK berbeda dari `origin_id` |
| `sched_departure` | `timestamptz` | Wajib |
| `sched_arrival` | `timestamptz` | Wajib; CHECK lebih besar dari `sched_departure` |
| `aircraft_type_id` | `uuid` | FK ke `aircraft_types` |
| `status` | `varchar(10)` | Enum `flight_status`, default `SCHEDULED` |

Unik pada `(flight_no, sched_departure)`. Indeks pada `(roster_period_id, sched_departure)`. Jam berangkat dan tiba harus jatuh dalam rentang periode (diperiksa di service, dalam zona `roster.calendar-zone`).

**`pairings`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `roster_period_id` | `uuid` | FK ke `roster_periods` |
| `code` | `varchar(16)` | Wajib, unik per periode, contoh `P2701-014` |
| `base_airport_id` | `uuid` | FK ke `airports` |
| `aircraft_type_id` | `uuid` | FK ke `aircraft_types` |
| `span_start` | `timestamptz` | Keberangkatan leg pertama. Dihitung service, bukan klien |
| `span_end` | `timestamptz` | Kedatangan leg terakhir; CHECK lebih besar dari `span_start`. Rentang efektif `[span_start, span_end)` |
| `status` | `varchar(10)` | `ACTIVE` atau `CANCELLED` |

**`pairing_legs`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `pairing_id` | `uuid` | FK ke `pairings` |
| `flight_id` | `uuid` | FK ke `flights`, unik: satu penerbangan hanya di satu pairing |
| `duty_no` | `smallint` | Mulai dari 1, tidak menurun sepanjang urutan leg |
| `leg_no` | `smallint` | Mulai dari 1, unik per pairing |

Aturan yang diperiksa service saat pairing dibuat atau diubah, dan dijawab dengan galat `PAIRING_INVALID`:

1. Bandara tujuan leg ke-n sama dengan bandara asal leg ke-n+1.
2. Leg pertama berangkat dari base dan leg terakhir tiba di base.
3. Semua leg bertipe pesawat sama dengan pairing.
4. Dalam satu duty, jarak antar leg paling sedikit `roster.pairing.min-turnaround` (default 30 menit).
5. Antar duty, jarak antara kedatangan leg terakhir duty sebelumnya dan keberangkatan leg pertama duty berikutnya paling sedikit 10 jam, agar layover masuk akal.
6. Pairing yang sudah punya penugasan tidak boleh diubah susunan legnya pada periode berstatus `PUBLISHED`.

### 7.5 Penugasan

**`assignments`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `pairing_id` | `uuid` | FK ke `pairings` |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `position` | `varchar(20)` | Enum `position`; harus sesuai kelompok dan posisi kru |
| `slot_no` | `smallint` | Mulai dari 1, tidak melebihi `required_count` posisi itu |
| `source` | `varchar(10)` | Enum `assignment_source` |
| `solver_run_id` | `uuid` | FK ke `solver_runs`, terisi bila `source = SOLVER` |
| `span_start`, `span_end` | `timestamptz` | Salinan `pairings.span_start` dan `span_end` agar exclusion constraint bisa bekerja; diperbarui service dalam transaksi yang sama bila pairing berubah |
| `created_by` | `uuid` | FK ke `users`, kosong untuk worker |

Constraint database:

1. Unik pada `(pairing_id, position, slot_no)`.
2. Unik pada `(pairing_id, crew_member_id)`: satu kru tidak mengisi dua slot pada pairing yang sama.
3. `EXCLUDE USING gist (crew_member_id WITH =, tstzrange(span_start, span_end, '[)') WITH &&)`: satu kru tidak bisa berada di dua pairing yang waktunya tumpang tindih. Ini pagar terakhir terhadap balapan dua permintaan.

### 7.6 Permintaan kru

**`leave_requests`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `crew_member_id` | `uuid` | FK ke `crew_members` |
| `type` | `varchar(16)` | Enum `absence_type`, tanpa `SICK` |
| `start_date`, `end_date` | `date` | Inklusif; `end_date` tidak kurang dari `start_date` |
| `reason` | `varchar(300)` | Boleh kosong |
| `status` | `varchar(10)` | Enum `leave_status`, default `PENDING` |
| `decided_by` | `uuid` | FK ke `users` |
| `decided_at` | `timestamptz` | Terisi saat diputuskan |
| `decision_note` | `varchar(300)` | Alasan penolakan atau catatan |

**`swap_requests`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `requester_assignment_id` | `uuid` | FK ke `assignments`: penugasan yang ingin dilepas pemohon |
| `target_crew_member_id` | `uuid` | FK ke `crew_members`: kru yang diminta mengambil alih |
| `counter_assignment_id` | `uuid` | FK ke `assignments`, boleh kosong: penugasan target yang akan diambil pemohon sebagai gantinya |
| `status` | `varchar(20)` | Enum `swap_status`, default `PENDING_PEER` |
| `reason` | `varchar(300)` | Boleh kosong |
| `validation_snapshot` | `jsonb` | Hasil validasi saat permintaan dibuat dan saat diputuskan |
| `expires_at` | `timestamptz` | Wajib; default 48 jam sebelum keberangkatan leg pertama pairing, atau 7 hari setelah dibuat, mana yang lebih awal |
| `decided_by`, `decided_at`, `decision_note` |  | Seperti `leave_requests` |

### 7.7 Audit, notifikasi, solver, idempotensi

**`audit_events`** (tanpa `version`, hanya ditambah)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `occurred_at` | `timestamptz` | Default `now()` |
| `actor_user_id` | `uuid` | FK ke `users`, kosong untuk proses sistem |
| `actor_username` | `varchar(60)` | Disalin agar tetap terbaca bila pengguna dinonaktifkan |
| `action` | `varchar(40)` | Contoh `ASSIGNMENT_CREATED`, daftar di bagian 15 |
| `entity_type` | `varchar(40)` | Contoh `ASSIGNMENT` |
| `entity_id` | `uuid` | Wajib |
| `roster_period_id` | `uuid` | Boleh kosong |
| `before`, `after` | `jsonb` | Keadaan entitas sebelum dan sesudah, boleh kosong |
| `request_id` | `varchar(40)` | Dari `X-Request-Id` |

Trigger database menolak `UPDATE` dan `DELETE` pada tabel ini. Indeks pada `(entity_type, entity_id)` dan `(roster_period_id, occurred_at desc)`.

**`notifications`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `user_id` | `uuid` | FK ke `users` |
| `type` | `varchar(24)` | Enum `notification_type` |
| `title` | `varchar(120)` | Wajib |
| `body` | `varchar(500)` | Wajib |
| `payload` | `jsonb` | Identitas entitas terkait |
| `read_at` | `timestamptz` | Terisi saat dibaca |
| `dedup_key` | `varchar(120)` | Unik bila terisi; mencegah pengingat ganda |

**`solver_runs`** (V)

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `roster_period_id` | `uuid` | FK ke `roster_periods` |
| `requested_by` | `uuid` | FK ke `users` |
| `status` | `varchar(12)` | Enum `solver_status`, default `QUEUED` |
| `params` | `jsonb` | Batas waktu, bobot tujuan, apakah penugasan yang ada dikunci |
| `worker_id` | `varchar(60)` | Terisi saat diambil worker |
| `started_at`, `finished_at`, `heartbeat_at` | `timestamptz` | Heartbeat diperbarui tiap 10 detik selama berjalan |
| `stats` | `jsonb` | Nilai tujuan, batas bawah, waktu, jumlah variabel |
| `error_message` | `varchar(500)` | Terisi bila `FAILED` |

Indeks pada `(status, created_at)` untuk pengambilan antrean.

**`solver_suggestions`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `solver_run_id` | `uuid` | FK ke `solver_runs` |
| `pairing_id`, `crew_member_id` | `uuid` | FK |
| `position` | `varchar(20)` | Enum `position` |
| `slot_no` | `smallint` | Seperti pada `assignments` |

Unik pada `(solver_run_id, pairing_id, position, slot_no)`.

**`idempotency_keys`**

| Kolom | Tipe | Aturan |
| --- | --- | --- |
| `key` | `varchar(80)` | Dari header `Idempotency-Key` |
| `user_id` | `uuid` | FK ke `users`; unik bersama `key` |
| `request_hash` | `char(64)` | SHA-256 dari metode, jalur, dan isi request |
| `response_status` | `smallint` | Status HTTP yang dikembalikan pertama kali |
| `response_body` | `jsonb` | Isi respons pertama |
| `expires_at` | `timestamptz` | 24 jam sesudah dibuat; dibersihkan job harian |

## 8. Migrasi Flyway dan indeks

Migrasi ada di `roster-persistence/src/main/resources/db/migration`, dinamai `V<n>__<deskripsi>.sql`. Hibernate dikonfigurasi `ddl-auto=validate`, jadi skema hanya berubah lewat migrasi. Migrasi yang sudah digabung ke `main` tidak pernah diedit; koreksi dibuat sebagai migrasi baru. Rentang waktu disimpan sebagai dua kolom `timestamptz` (`span_start`, `span_end`), dan constraint exclusion memakai ekspresi `tstzrange(...)`, supaya Hibernate tidak perlu memetakan tipe range.

| Berkas | Isi |
| --- | --- |
| `V1__extensions.sql` | `CREATE EXTENSION IF NOT EXISTS btree_gist` |
| `V2__reference.sql` | `airports`, `aircraft_types`, `aircraft_type_complements` |
| `V3__crew.sql` | `crew_members`, `crew_qualifications`, `crew_credentials`, crew\_hour\_baselines, `crew_absences` (dipindah dari V8, lihat ADR 0002 butir 1) |
| `V4__users.sql` | `users`, `refresh_tokens` |
| `V5__roster.sql` | `roster_periods`, `flights`, `pairings`, `pairing_legs` |
| `V6__solver_runs.sql` | `solver_runs`, `solver_suggestions` |
| `V7__assignments.sql` | `assignments` beserta constraint exclusion |
| `V8__requests.sql` | `leave_requests`, `swap_requests`, FK `crew_absences.leave_request_id` |
| `V9__audit.sql` | `audit_events` beserta trigger append-only |
| `V10__notifications_idempotency.sql` | `notifications`, `idempotency_keys` |

Potongan SQL berikut adalah bagian yang paling mudah salah dan wajib persis seperti ini. Constraint ex\_assignment\_no\_overlap dibuat DEFERRABLE INITIALLY IMMEDIATE agar penukaran dua penugasan yang berimpit (bagian 13.9) bisa dilakukan dalam satu transaksi dengan SET CONSTRAINTS ... DEFERRED; di luar itu ia bekerja seketika.

```sql
-- V7: penugasan. Satu kru tidak boleh berada di dua pairing yang waktunya tumpang tindih.
CREATE TABLE assignments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  pairing_id uuid NOT NULL REFERENCES pairings(id),
  crew_member_id uuid NOT NULL REFERENCES crew_members(id),
  position varchar(20) NOT NULL
    CHECK (position IN ('CAPTAIN','FIRST_OFFICER','PURSER','FLIGHT_ATTENDANT')),
  slot_no smallint NOT NULL DEFAULT 1 CHECK (slot_no >= 1),
  source varchar(10) NOT NULL CHECK (source IN ('MANUAL','SOLVER','SWAP')),
  solver_run_id uuid REFERENCES solver_runs(id),
  span_start timestamptz NOT NULL,
  span_end timestamptz NOT NULL,
  created_by uuid REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_assignment_span CHECK (span_end > span_start),
  CONSTRAINT uq_assignment_slot UNIQUE (pairing_id, position, slot_no),
  CONSTRAINT uq_assignment_crew_pairing UNIQUE (pairing_id, crew_member_id),
  CONSTRAINT ex_assignment_no_overlap EXCLUDE USING gist (
    crew_member_id WITH =,
    tstzrange(span_start, span_end, '[)') WITH &&)
    DEFERRABLE INITIALLY IMMEDIATE
);

-- V3 (semula V8, ADR 0002 butir 1): absensi satu kru tidak boleh tumpang tindih
ALTER TABLE crew_absences ADD CONSTRAINT ex_absence_no_overlap
  EXCLUDE USING gist (crew_member_id WITH =, daterange(start_date, end_date, '[]') WITH &&);

-- V5: periode roster tidak boleh tumpang tindih
ALTER TABLE roster_periods ADD CONSTRAINT ex_period_no_overlap
  EXCLUDE USING gist (daterange(start_date, end_date, '[]') WITH &&);

-- V9: audit hanya bisa ditambah
CREATE FUNCTION audit_events_immutable() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'audit_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_events_immutable
  BEFORE UPDATE OR DELETE ON audit_events
  FOR EACH ROW EXECUTE FUNCTION audit_events_immutable();

-- Pengambilan antrean solver oleh worker (dipakai di bagian 17)
SELECT id FROM solver_runs
 WHERE status = 'QUEUED'
 ORDER BY created_at
 LIMIT 1
 FOR UPDATE SKIP LOCKED;
```

**Indeks tambahan** di luar yang sudah tersirat oleh constraint unik dan exclusion:

| Tabel | Indeks | Dipakai untuk |
| --- | --- | --- |
| `crew_members` | `(status, role_group, position)` | Kandidat kru untuk suatu slot |
| `crew_qualifications` | `(aircraft_type_id, crew_member_id)` | Kru yang berkualifikasi pada suatu tipe |
| `pairings` | `(roster_period_id, span_start)` | Daftar pairing per periode berurutan waktu |
| `assignments` | `(crew_member_id, span_start)` | Jadwal pribadi dan jendela jam kumulatif |
| `swap_requests` | `(status, expires_at)` dan `(target_crew_member_id, status)` | Job kedaluwarsa dan kotak masuk target |
| `leave_requests` | `(crew_member_id, status)` | Daftar pengajuan kru |
| `notifications` | `(user_id, read_at, created_at desc)` | Daftar notifikasi belum dibaca |

**Tes migrasi (`FlywayMigrationIT`)** berjalan di Testcontainers PostgreSQL dan memeriksa: semua tabel bagian 7 ada; menyisipkan dua penugasan satu kru dengan rentang tumpang tindih ditolak oleh constraint; dua absensi tumpang tindih ditolak; `UPDATE` pada `audit_events` melempar galat; dan Hibernate dengan `ddl-auto=validate` berhasil memulai konteks.

## 9. Rule engine: kontrak dan tipe

Rule engine adalah fungsi murni: diberi potret roster, konfigurasi, dan zona waktu, ia mengembalikan daftar pelanggaran lengkap dengan kalimat penjelasan. Ia tidak membaca database, tidak memanggil jam sistem, dan tidak memakai Spring. Dengan input yang sama ia selalu menghasilkan keluaran yang sama dalam urutan yang sama. Itulah yang membuatnya mudah dites dan bisa dipakai API maupun solver.

Tipe berikut berada di paket `com.aerodemo.roster.rules` dan merupakan kontrak antar modul. Nama bisa disesuaikan agent, bentuk dan isinya tidak.

```java
public enum RoleGroup { COCKPIT, CABIN }
public enum Position { CAPTAIN, FIRST_OFFICER, PURSER, FLIGHT_ATTENDANT }
public enum Severity { ERROR, WARNING }
public enum CredentialType { LICENSE, MEDICAL, RECURRENT_TRAINING, SEP_TRAINING }
public enum AbsenceType { ANNUAL_LEAVE, SICK, TRAINING, OTHER }

public record Leg(UUID flightId, String flightNo, String origin, String destination,
                  int dutyNo, int legNo, Instant departure, Instant arrival) {}

public record Pairing(UUID id, String code, UUID aircraftTypeId, String aircraftTypeCode,
                      UUID baseAirportId, List<Leg> legs) {
  public Instant spanStart() { /* keberangkatan leg pertama */ }
  public Instant spanEnd()   { /* kedatangan leg terakhir */ }
}

public record Qualification(UUID aircraftTypeId, LocalDate validFrom, LocalDate validUntil) {} // validUntil boleh null
public record Credential(CredentialType type, LocalDate validFrom, LocalDate validUntil) {}
public record Absence(AbsenceType type, LocalDate startDate, LocalDate endDate) {}              // inklusif

public record Crew(UUID id, String employeeNo, String fullName, RoleGroup roleGroup, Position position,
                   UUID baseAirportId, boolean active, List<Qualification> qualifications,
                   List<Credential> credentials, List<Absence> absences,
                   Map<Integer, Duration> baselineFlightTimeByYear) {}

public record Assignment(UUID id /* null bila usulan */, UUID pairingId, UUID crewId,
                         Position position, int slotNo) {}

public record RosterSnapshot(Map<UUID, Crew> crew, Map<UUID, Pairing> pairings,
                             List<Assignment> assignments,
                             Map<UUID, Map<Position, Integer>> complementByAircraftType) {
  public RosterSnapshot with(Collection<Assignment> added, Collection<UUID> removedAssignmentIds) { /* salinan baru */ }
}

public record Duty(UUID assignmentId, UUID pairingId, int dutyNo, Instant report, Instant release,
                   Duration flightTime, List<Leg> legs) {
  public Duration fdp() { return Duration.between(report, release); }
}

public record Violation(String code, Severity severity, String ruleId,
                        UUID crewId, String employeeNo,
                        List<UUID> assignmentIds, List<UUID> pairingIds,
                        Instant windowStart, Instant windowEnd,
                        BigDecimal actual, BigDecimal limit, String unit,
                        Map<String, String> params, String message) {}

public record ValidationReport(List<Violation> violations) {
  public boolean hasErrors() { /* ada severity ERROR */ }
}

public interface Rule {
  String id();                                  // contoh R05
  List<Violation> evaluate(RuleInput input);
}

public record RuleInput(RosterSnapshot snapshot, RulesConfig config, ZoneId zone, Set<UUID> crewScope) {}

public final class RuleEngine {
  public RuleEngine(List<Rule> rules, MessageCatalog messages) {}
  public ValidationReport validate(RosterSnapshot s, RulesConfig c, ZoneId zone, Set<UUID> crewScope) {}
}
```

**Jaminan engine**

1. Deterministik dan tanpa efek samping: tidak mengubah snapshot, tidak membaca waktu sistem, aman dipakai banyak thread.
2. `crewScope` kosong berarti seluruh kru dalam snapshot; bila terisi, hanya kru itu yang dievaluasi. Validasi satu kru harus selesai di bawah 50 ms pada data seed.
3. Keluaran diurutkan menurut `severity` (`ERROR` dulu), `employeeNo`, `windowStart`, lalu `code`, sehingga tes bisa membandingkan daftar apa adanya.
4. Satu kejadian pelanggaran menghasilkan satu `Violation`. Jendela rolling yang berurutan dan sama-sama melanggar digabung menjadi satu pelanggaran yang mencatat jendela terburuk.
5. `message` selalu terisi, dibuat `MessageCatalog` dari `messages_id.properties` di modul `roster-rules` memakai `ResourceBundle` (bagian 11).
6. `UUID` pada `Assignment` boleh `null` untuk usulan yang belum disimpan; pelanggarannya lalu merujuk lewat `pairingIds` dan `crewId`.

**Perhitungan `Duty`** (`DutyCalculator`, dipakai semua aturan)

- Duty satu kru = legs satu pairing yang dikelompokkan menurut `dutyNo`, untuk tiap penugasan kru itu.
- `report` = keberangkatan leg pertama duty dikurangi `duty.report-offset-<kelompok>`.
- `release` = kedatangan leg terakhir duty ditambah `duty.release-offset`.
- `flightTime` = jumlah `arrival - departure` semua leg dalam duty.
- Daftar duty satu kru diurutkan menurut `report`. Istirahat antara duty ke-i dan ke-i+1 adalah `report(i+1) - release(i)`.

**Cara tiap kasus pakai memanggil engine**

| Kasus | Snapshot | `crewScope` | Dipanggil dari |
| --- | --- | --- | --- |
| Validasi dry-run penugasan | Snapshot saat ini `.with(usulan, [])` | Kru yang diusulkan | `POST /assignments/validate` |
| Pemeriksaan saat menyimpan | Idem, dalam transaksi | Kru yang diusulkan | `POST /assignments` |
| Validasi satu periode | Snapshot periode | Kosong | `GET /roster-periods/{id}/violations`, penerbitan |
| Pemeriksaan tukar jadwal | Snapshot `.with(penugasan baru, [lama])` | Kedua kru | `swap-requests` |
| Pemeriksaan cuti | Snapshot dengan absensi tambahan | Kru pemohon | `leave-requests` |
| Pemeriksaan usulan solver | Snapshot + semua usulan | Kosong | Worker, sebelum menyimpan hasil |

**Pemuat input** (`RuleInputLoader`, di `roster-persistence`) menyusun `RosterSnapshot` dari database. Ia memuat kru aktif beserta kualifikasi, kredensial, dan absensi; semua pairing dan penugasan milik kru terkait dari 1 Januari tahun periode (dalam `roster.calendar-zone`) dikurangi 7 hari sampai akhir periode; serta komplemen tiap tipe pesawat. Jendela ini cukup untuk batas 7 hari, bulan, dan tahun kalender.

## 10. Rule engine: spesifikasi tiap aturan dengan algoritma dan nilai batas

Aturan mengikuti CASR Part 121 (Ditjen Perhubungan Udara, Kemenhub) dan kerangka ICAO Annex 6 Part I, yang mewajibkan negara menetapkan batas tetapi tidak memberi angka. **Angka di bawah berasal dari sumber sekunder dan belum dicocokkan dengan teks resmi**; semuanya hidup di konfigurasi dan ditinjau pilot sebelum minggu 5 (bagian 25). Agent tidak boleh mengubah angka ini atas inisiatif sendiri.

```yaml
roster:
  calendar-zone: Asia/Jakarta
  duty:
    report-offset-cockpit: PT60M
    report-offset-cabin: PT75M
    release-offset: PT30M
  rules:
    flight-time:
      applies-to: [COCKPIT]
      max-24h: PT9H
      max-7d: PT30H
      week-mode: ROLLING_7_DAYS      # atau CALENDAR_WEEK (Senin sampai Minggu)
      max-calendar-month: PT110H
      max-calendar-year: PT1050H
    fdp:
      max: PT14H
    rest:
      min-cockpit: PT9H
      min-cabin: PT8H                # di bawah standar-cabin dianggap istirahat dikurangi
      standard-cabin: PT9H
      compensatory-cabin: PT10H
    weekly-free:
      min-free-period: PT24H
      window-days: 7
    credentials:
      warning-days: 30
      required-cockpit: [LICENSE, MEDICAL, RECURRENT_TRAINING]
      required-cabin: [MEDICAL, SEP_TRAINING]
    warn-threshold-percent: 90
    publish:
      require-full-complement: true
```

Semua durasi memakai format ISO 8601. Batas bersifat inklusif: nilai yang tepat sama dengan batas tidak melanggar. `RulesConfig` di `roster-rules` adalah record yang dibangun dari properti ini oleh `roster-api`.

| ID | Kode pelanggaran | Berlaku untuk | Batas awal | Dasar (belum diverifikasi) |
| --- | --- | --- | --- | --- |
| R01 | `FLIGHT_TIME_24H_EXCEEDED` | Kokpit | 9 jam per 24 jam | CASR 121.481(a) |
| R02 | `FLIGHT_TIME_7D_EXCEEDED` | Kokpit | 30 jam per 7 hari | CASR 121.481(b) |
| R03 | `FLIGHT_TIME_MONTH_EXCEEDED` | Kokpit | 110 jam per bulan kalender | CASR 121.481(b) |
| R04 | `FLIGHT_TIME_YEAR_EXCEEDED` | Kokpit | 1.050 jam per tahun kalender | CASR 121.481(b) |
| R05 | `FDP_EXCEEDED` | Semua | 14 jam per duty | CASR 121.472(a), 121.467(b) |
| R06 | `REST_TOO_SHORT` | Semua | Kokpit 9 jam, kabin 8 jam | CASR 121 Subpart Q |
| R07 | `REDUCED_REST_USED`, `COMPENSATORY_REST_MISSING` | Kabin | Istirahat 8 sampai kurang dari 9 jam, disusul istirahat 10 jam | CASR 121 Subpart Q |
| R08 | `WEEKLY_REST_MISSING` | Semua | 24 jam bebas tugas dalam 7 hari kalender | CASR 121.471(a), 121.467(b)(13) |
| R09 | `QUALIFICATION_MISSING` | Semua | Type rating berlaku | Kebijakan operasional demo |
| R10 | `CREDENTIAL_EXPIRED`, `CREDENTIAL_EXPIRING_SOON` | Semua | Kredensial wajib berlaku sepanjang pairing; peringatan 30 hari | Kebijakan operasional demo |
| R11 | `ABSENCE_CONFLICT` | Semua | Tidak ada tugas pada absensi | Kebijakan operasional demo |
| R12 | `ASSIGNMENT_OVERLAP` | Semua | Tidak ada tumpang tindih waktu | Kebijakan operasional demo |
| R13 | `CREW_INACTIVE`, `POSITION_MISMATCH`, `BASE_MISMATCH` | Semua | Kru aktif, posisi sesuai, base sama | Kebijakan operasional demo |
| R14 | `COMPLEMENT_INCOMPLETE`, `SLOT_OUT_OF_RANGE` | Per pairing | Slot sesuai komplemen | Kebijakan operasional demo |

Peringatan `LIMIT_NEARLY_REACHED` bukan aturan tersendiri: R02, R03, dan R04 mengeluarkannya sebagai `WARNING` ketika total berada di atas `warn-threshold-percent` dari batas tetapi belum melewatinya.

**Fungsi bantu bersama.** `flightTimeIn(legs, from, to)` = jumlah irisan tiap leg `[departure, arrival)` dengan jendela `[from, to)`. Semua aturan jam kumulatif memakai seluruh leg kru dari seluruh pairing yang ditugaskan padanya, termasuk periode lain yang dimuat pemuat input.

### R01 Jam terbang dalam 24 jam

- **Berlaku untuk:** kru dengan `roleGroup` ada di `flight-time.applies-to`.
- **Algoritma:** kumpulkan semua leg kru. Kandidat jendela adalah `[departure, departure + 24 jam)` dan `[arrival - 24 jam, arrival)` untuk tiap leg. Hitung `flightTimeIn` tiap jendela. Bila hasil melebihi `max-24h`, catat pelanggaran. Jendela kandidat yang saling tumpang tindih dan sama-sama melanggar digabung; yang dilaporkan adalah jendela dengan total terbesar.
- **Contoh:** empat leg masing-masing 2 jam 30 menit dalam 22 jam menghasilkan 10 jam, melebihi 9 jam. `actual = 10`, `limit = 9`, `unit = HOURS`.

### R02 Jam terbang dalam 7 hari

- **Mode `ROLLING_7_DAYS` (default):** sama seperti R01 dengan jendela 168 jam dan batas `max-7d`.
- **Mode `CALENDAR_WEEK`:** jumlahkan leg per minggu Senin sampai Minggu dalam `calendar-zone`; leg masuk ke minggu tempat keberangkatannya jatuh.
- **Peringatan:** total di atas 90 persen batas tetapi tidak melebihi batas menghasilkan `LIMIT_NEARLY_REACHED` dengan `severity = WARNING`.
- **Catatan:** apakah peraturan berarti 7 hari berurutan atau minggu kalender belum dipastikan. Karena itu mode ini dibuat bisa diganti lewat konfigurasi (bagian 25).

### R03 Jam terbang per bulan kalender

- **Algoritma:** kelompokkan leg menurut bulan kalender dalam `calendar-zone` (berdasarkan waktu keberangkatan), jumlahkan, bandingkan dengan `max-calendar-month`.
- **Jendela pelanggaran:** dari awal sampai akhir bulan itu. **Peringatan:** seperti R02.

### R04 Jam terbang per tahun kalender

- **Algoritma:** seperti R03 per tahun, ditambah `baselineFlightTimeByYear[tahun]` bila ada. Baseline mewakili jam terbang tahun berjalan sebelum data pertama masuk sistem.
- **Peringatan:** seperti R02.

### R05 Flight duty period

- **Algoritma:** untuk tiap `Duty` kru, bila `fdp()` melebihi `fdp.max`, catat pelanggaran.
- **Contoh:** lapor 04:00, bebas tugas 18:30, FDP 14 jam 30 menit melebihi 14 jam. `actual = 14.5`, `limit = 14`.
- **Di luar scope:** perpanjangan FDP, augmented crew, dan split duty.

### R06 Istirahat minimum

- **Algoritma:** urutkan duty kru menurut `report`. Untuk tiap pasangan berurutan yang pairing-nya tidak tumpang tindih (itu urusan R12), hitung istirahat `r = report(i+1) - release(i)`.
- **Kokpit:** `r < min-cockpit` adalah `ERROR`.
- **Kabin:** `r < min-cabin` adalah `ERROR`. Istirahat antara `min-cabin` dan `standard-cabin` ditangani R07.

### R07 Istirahat dikurangi dan kompensasinya (kabin)

- **`REDUCED_REST_USED` (WARNING):** `min-cabin <= r < standard-cabin`. Pesan menyebut bahwa istirahat berikutnya wajib `compensatory-cabin`.
- **`COMPENSATORY_REST_MISSING` (ERROR):** setelah istirahat dikurangi antara duty k dan k+1, istirahat antara duty k+1 dan k+2 harus paling sedikit `compensatory-cabin`. Bila lebih pendek, catat pelanggaran. Bila duty k+2 tidak ada dalam data, tidak ada pelanggaran.

### R08 Dua puluh empat jam bebas tugas dalam tujuh hari

- **Algoritma:** tentukan tanggal duty pertama `F` dan tanggal release duty terakhir `L` kru dalam `calendar-zone`. Untuk tiap tanggal `D` dari `F` sampai `L - 6 hari`, bentuk jendela `[D pukul 00:00, D + 7 hari pukul 00:00)`. Potong tiap duty `[report, release)` ke jendela, gabungkan yang bersambung, lalu cari selang kosong terpanjang termasuk di tepi jendela. Bila selang terpanjang kurang dari `min-free-period`, jendela itu melanggar.
- **Penggabungan:** jendela melanggar yang berurutan digabung menjadi satu pelanggaran dari awal jendela pertama sampai akhir jendela terakhir.
- **Batas data:** jendela yang sebagian di luar rentang `F` sampai `L` tidak dievaluasi, sehingga ketiadaan data tidak menimbulkan pelanggaran palsu.

### R09 Kualifikasi

- **Algoritma:** untuk tiap penugasan, ambil tipe pesawat pairing. Tiap leg harus jatuh pada tanggal (dalam `calendar-zone`) yang berada dalam `[validFrom, validUntil]` salah satu kualifikasi kru untuk tipe itu; `validUntil` kosong berarti tanpa batas. Bila ada leg yang tidak tercakup, catat `QUALIFICATION_MISSING` pada penugasan itu dengan tanggal leg pertama yang tidak tercakup.

### R10 Kredensial

- **Jenis wajib:** dari `credentials.required-cockpit` atau `required-cabin` menurut kelompok kru.
- **`CREDENTIAL_EXPIRED` (ERROR):** untuk tiap penugasan dan tiap jenis wajib, harus ada kredensial yang `validFrom <= tanggal leg pertama` dan `validUntil >= tanggal leg terakhir` (tanggal dalam `calendar-zone`). Bila tidak ada, catat pelanggaran yang menyebut jenis kredensial dan tanggal kedaluwarsa terakhir yang diketahui.
- **`CREDENTIAL_EXPIRING_SOON` (WARNING):** kredensial memenuhi syarat di atas tetapi `validUntil` berada dalam `warning-days` hari setelah tanggal leg terakhir.

### R11 Absensi

- **Algoritma:** absensi menutup `[startDate pukul 00:00, endDate + 1 hari pukul 00:00)` dalam `calendar-zone`. Bila rentang itu beririsan dengan `[spanStart, spanEnd)` pairing yang ditugaskan, catat `ABSENCE_CONFLICT` yang menyebut jenis dan tanggal absensi.

### R12 Tumpang tindih penugasan

- **Algoritma:** urutkan penugasan kru menurut `spanStart`. Bila `spanStart` penugasan berikutnya lebih awal dari `spanEnd` yang terjauh sejauh ini, catat `ASSIGNMENT_OVERLAP` yang merujuk kedua penugasan. Database menolak keadaan ini juga (bagian 7.5); aturan ini memberi penjelasan yang bisa dibaca sebelum database menolaknya.

### R13 Kelayakan dasar

- **`CREW_INACTIVE` (ERROR):** kru berstatus `INACTIVE`.
- **`POSITION_MISMATCH` (ERROR):** `assignment.position` berbeda dari `crew.position`.
- **`BASE_MISMATCH` (WARNING):** `pairing.baseAirportId` berbeda dari `crew.baseAirportId`.

### R14 Komplemen

- **`COMPLEMENT_INCOMPLETE` (WARNING):** untuk tiap pairing dan tiap posisi pada komplemen tipe pesawatnya, jumlah penugasan lebih sedikit dari `requiredCount`. Pelanggaran ini tidak punya `crewId`. Aturan ini hanya dievaluasi bila `crewScope` kosong.
- **`SLOT_OUT_OF_RANGE` (ERROR):** `slotNo` melebihi `requiredCount` untuk posisinya.

**Aturan penerbitan.** Periode hanya bisa diterbitkan bila validasi seluruh periode tidak mengandung `ERROR`, dan bila `publish.require-full-complement` bernilai true, tidak mengandung `COMPLEMENT_INCOMPLETE`. Peringatan lain tidak menghalangi penerbitan.

## 11. Kode pelanggaran dan templat pesan

Kode pelanggaran adalah bagian dari kontrak API dan tidak diganti namanya setelah kontrak dibekukan. Templat berada di `roster-rules/src/main/resources/messages_id.properties`, satu baris per kode dengan kunci `violation.<KODE>`. `MessageCatalog` mengganti placeholder bernama `{nama}` dari `Violation.params`; ia tidak memakai `MessageFormat` bernomor.

| Kode | Severity | Templat pesan |
| --- | --- | --- |
| `FLIGHT_TIME_24H_EXCEEDED` | `ERROR` | {crew} terbang {actual} dalam 24 jam ({from} sampai {to}), melebihi batas {limit} (R01). |
| `FLIGHT_TIME_7D_EXCEEDED` | `ERROR` | {crew} terbang {actual} dalam {windowText} ({from} sampai {to}), melebihi batas {limit} (R02). |
| `FLIGHT_TIME_MONTH_EXCEEDED` | `ERROR` | {crew} terbang {actual} pada {month}, melebihi batas {limit} per bulan kalender (R03). |
| `FLIGHT_TIME_YEAR_EXCEEDED` | `ERROR` | {crew} terbang {actual} pada tahun {year} termasuk {baseline} sebelum data sistem, melebihi batas {limit} per tahun kalender (R04). |
| `FDP_EXCEEDED` | `ERROR` | Duty {crew} pada {date} berlangsung {actual} (lapor {report}, bebas tugas {release}), melebihi batas FDP {limit} (R05). |
| `REST_TOO_SHORT` | `ERROR` | Istirahat {crew} antara {release} dan {nextReport} hanya {actual}, kurang dari minimum {limit} (R06). |
| `REDUCED_REST_USED` | `WARNING` | {crew} memakai istirahat dikurangi {actual} (standar {standard}). Istirahat berikutnya wajib paling sedikit {compensatory} (R07). |
| `COMPENSATORY_REST_MISSING` | `ERROR` | Setelah istirahat dikurangi, istirahat berikutnya {crew} hanya {actual}; wajib paling sedikit {limit} (R07). |
| `WEEKLY_REST_MISSING` | `ERROR` | {crew} tidak punya {limit} bebas tugas dalam 7 hari kalender {from} sampai {to}; selang bebas terpanjang {actual} (R08). |
| `QUALIFICATION_MISSING` | `ERROR` | {crew} tidak punya type rating {aircraft} yang berlaku pada {date} untuk pairing {pairing} (R09). |
| `CREDENTIAL_EXPIRED` | `ERROR` | {credential} milik {crew} tidak berlaku sepanjang pairing {pairing}: berlaku sampai {validUntil}, pairing selesai {pairingEnd} (R10). |
| `CREDENTIAL_EXPIRING_SOON` | `WARNING` | {credential} milik {crew} kedaluwarsa pada {validUntil}, {days} hari setelah pairing {pairing} selesai (R10). |
| `ABSENCE_CONFLICT` | `ERROR` | {crew} berstatus {absenceType} pada {from} sampai {to}, bentrok dengan pairing {pairing} (R11). |
| `ASSIGNMENT_OVERLAP` | `ERROR` | {crew} ditugaskan ke pairing {pairing} dan {otherPairing} pada waktu yang tumpang tindih (R12). |
| `CREW_INACTIVE` | `ERROR` | {crew} berstatus tidak aktif dan tidak dapat ditugaskan (R13). |
| `POSITION_MISMATCH` | `ERROR` | {crew} berposisi {crewPosition} dan tidak dapat mengisi slot {position} (R13). |
| `BASE_MISMATCH` | `WARNING` | Base {crew} adalah {crewBase}, sedangkan pairing {pairing} berbasis di {pairingBase} (R13). |
| `COMPLEMENT_INCOMPLETE` | `WARNING` | Pairing {pairing} baru terisi {assigned} dari {required} untuk posisi {position} (R14). |
| `SLOT_OUT_OF_RANGE` | `ERROR` | Slot {slotNo} untuk {position} pada pairing {pairing} melebihi kebutuhan {required} (R14). |
| `LIMIT_NEARLY_REACHED` | `WARNING` | {crew} telah mencapai {actual} dari batas {limit} ({percent} persen) untuk {scope} ({ruleId}). |

**Aturan pemformatan nilai di pesan**

1. `{crew}` ditulis `Nama Lengkap (employeeNo)`.
2. Durasi ditulis `H jam M menit`, tanpa bagian nol: `10 jam 30 menit`, `9 jam`. `actual` dan `limit` di JSON tetap angka jam desimal.
3. Waktu ditulis dalam `calendar-zone` dengan format `d MMM yyyy HH:mm` dan akhiran `WIB`, contoh `5 Jan 2027 04:00 WIB`. Tanggal saja ditulis `d MMM yyyy`.
4. `{pairing}` ditulis kode pairing; `{aircraft}` ditulis kode tipe pesawat; `{credential}` ditulis nama jenis kredensial dalam bahasa Indonesia (`Medical`, `Lisensi`, `Pelatihan berkala`, `Pelatihan SEP`).
5. `{windowText}` bernilai `7 hari berurutan` atau `satu minggu kalender` menurut `week-mode`.

**Contoh keluaran satu pelanggaran** (potongan dari respons API):

```json
{
  "code": "FDP_EXCEEDED",
  "severity": "ERROR",
  "ruleId": "R05",
  "crew": { "id": "3f0c...", "employeeNo": "AD-1003", "fullName": "Budi Santoso" },
  "assignmentIds": ["a7d1..."],
  "pairingIds": ["91be..."],
  "windowStart": "2027-01-05T21:00:00Z",
  "windowEnd": "2027-01-06T11:30:00Z",
  "actual": 14.5,
  "limit": 14,
  "unit": "HOURS",
  "message": "Duty Budi Santoso (AD-1003) pada 6 Jan 2027 berlangsung 14 jam 30 menit (lapor 6 Jan 2027 04:00 WIB, bebas tugas 6 Jan 2027 18:30 WIB), melebihi batas FDP 14 jam (R05)."
}
```

**Tes katalog (`MessageCatalogTest`).** Untuk setiap kode di tabel di atas: ada kunci di berkas properti; setiap placeholder pada templat tersedia di `params` contoh yang dibangun tes; dan tidak ada kunci properti yang tidak punya kode.

## 12. API: konvensi umum

Konvensi ini berlaku untuk semua endpoint di bagian 13. Kontrak dibekukan di akhir minggu 5; sesudahnya hanya penambahan yang kompatibel.

| Topik | Aturan |
| --- | --- |
| Basis jalur | `/api/v1`. Perubahan yang merusak kontrak hanya lewat `/api/v2` |
| Format | JSON UTF-8. `Content-Type: application/json` untuk body |
| Autentikasi | `Authorization: Bearer <accessToken>` pada semua endpoint kecuali `/auth/login`, `/auth/refresh`, `/actuator/health`, dan dokumentasi OpenAPI |
| Waktu dan tanggal | Instan = ISO 8601 UTC dengan `Z`; tanggal = `YYYY-MM-DD`. Durasi di respons umum berupa menit bulat (`flightMinutes`); pada pelanggaran, `actual` dan `limit` berupa jam desimal dengan `unit = HOURS` |
| Identitas | UUID |
| Paging | `?page=0&size=20&sort=field,asc`. `size` maksimal 200. Respons: `{ content: [...], page: { number, size, totalElements, totalPages } }` |
| Filter tanggal | `from` dan `to`, keduanya inklusif untuk tanggal, dan `[from, to)` untuk instan |
| Versi sumber daya | Setiap sumber daya yang bisa diubah memuat `version` dan header `ETag: "<version>"`. `PUT`, `PATCH`, dan `DELETE` wajib mengirim `If-Match: "<version>"`. Tanpa header dibalas 428 `PRECONDITION_REQUIRED`; versi tidak cocok dibalas 409 `VERSION_CONFLICT` |
| Idempotensi | `POST` yang membuat penugasan, solver run, tukar jadwal, dan menerbitkan periode menerima header `Idempotency-Key` (maks. 80 karakter). Permintaan ulang dengan kunci dan isi sama mengembalikan respons pertama; kunci sama dengan isi berbeda dibalas 422 `IDEMPOTENCY_KEY_REUSED` |
| Penelusuran | Header `X-Request-Id` diterima atau dibuat, dikembalikan di respons, dan muncul di log dan `audit_events.request_id` |
| CORS | Asal yang diizinkan dari `roster.cors.allowed-origins`; header `ETag` dan `X-Request-Id` diekspos |
| Dokumentasi | springdoc-openapi: `/v3/api-docs` dan `/swagger-ui.html`, dikelompokkan per tag sesuai bagian 13. Setiap endpoint punya ringkasan, contoh request dan respons, dan daftar kode galat |

**Format galat.** Semua galat memakai bentuk yang sama; `details` dan `violations` hanya muncul bila relevan.

```json
{
  "status": 422,
  "code": "ASSIGNMENT_REJECTED",
  "message": "Penugasan ditolak karena ada 1 pelanggaran ERROR.",
  "requestId": "b1c6f0d2-1a5e-4f0a-9b0e-3c1d2a7f9e11",
  "timestamp": "2027-01-05T03:15:00Z",
  "details": [ { "field": "crewMemberId", "issue": "tidak ditemukan" } ],
  "violations": [ { "code": "REST_TOO_SHORT", "severity": "ERROR", "message": "..." } ]
}
```

| Kode galat | HTTP | Kapan |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | Bean Validation gagal; `details` berisi kolom dan masalahnya |
| `MALFORMED_REQUEST` | 400 | JSON rusak atau tipe salah |
| `UNAUTHENTICATED` | 401 | Token hilang, rusak, atau kedaluwarsa |
| `INVALID_CREDENTIALS` | 401 | Login gagal. Pesan sama untuk nama pengguna salah dan kata sandi salah |
| `FORBIDDEN` | 403 | Peran tidak diizinkan memakai endpoint itu |
| `NOT_FOUND` | 404 | Sumber daya tidak ada atau tidak boleh diketahui keberadaannya oleh peran itu |
| `VERSION_CONFLICT` | 409 | `If-Match` tidak cocok; respons memuat `currentVersion` |
| `DUPLICATE_RESOURCE` | 409 | Pelanggaran keunikan (nomor pegawai, kode pairing, dan sebagainya) |
| `PERIOD_NOT_EDITABLE` | 409 | Periode `ARCHIVED`; periode `PUBLISHED` tanpa `changeReason` pada perubahan penugasan; atau perubahan penerbangan dan pairing pada periode yang bukan `DRAFT` |
| `STATE_TRANSITION_INVALID` | 409 | Transisi status tidak diizinkan (bagian 16) |
| `SOLVER_RUN_ACTIVE` | 409 | Sudah ada solver run `QUEUED` atau `RUNNING` pada periode itu |
| `ACCOUNT_LOCKED` | 423 | Akun terkunci sementara karena gagal login berulang |
| `ASSIGNMENT_REJECTED` | 422 | Penugasan menghasilkan pelanggaran `ERROR`; `violations` terisi |
| `PAIRING_INVALID` | 422 | Susunan leg pairing melanggar aturan bagian 7.4 |
| `PERIOD_HAS_ERRORS` | 422 | Penerbitan ditolak karena pelanggaran `ERROR` atau komplemen tidak penuh |
| `SWAP_ILLEGAL` | 422 | Tukar jadwal akan menimbulkan pelanggaran `ERROR` |
| `LEAVE_CONFLICTS_WITH_ASSIGNMENTS` | 422 | Cuti disetujui tetapi masih ada penugasan pada rentang itu |
| `IDEMPOTENCY_KEY_REUSED` | 422 | Kunci sama dengan isi berbeda |
| `PRECONDITION_REQUIRED` | 428 | `If-Match` tidak dikirim |
| `RATE_LIMITED` | 429 | Terlalu banyak permintaan |
| `INTERNAL_ERROR` | 500 | Galat tak terduga; hanya `requestId` yang dikembalikan |

## 13. API: endpoint per modul

Singkatan peran: **A** = `ADMIN`, **S** = `SCHEDULER`, **C** = `CREW`, **C (diri sendiri)** = kru hanya untuk datanya sendiri, **Semua** = semua pengguna yang sudah login. Semua jalur diawali `/api/v1`. Kolom hasil menyebut status sukses; galat umum bagian 12 tidak diulang. Setiap kelompok menjadi satu tag OpenAPI.

### 13.1 Autentikasi dan pengguna (tag `auth`, `users`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| POST | `/auth/login` | Publik | Body `{ username, password }`. 200 `{ accessToken, refreshToken, expiresInSeconds, user }`. Galat: `INVALID_CREDENTIALS`, `ACCOUNT_LOCKED` |
| POST | `/auth/refresh` | Publik | Body `{ refreshToken }`. Memutar token: yang lama dicabut, pasangan baru dikembalikan. Pemakaian ulang token yang sudah diputar mencabut seluruh rantai. 200 |
| POST | `/auth/logout` | Semua | Body `{ refreshToken }`. Mencabut token. 204 |
| GET | `/auth/me` | Semua | Profil pengguna yang sedang login: `{ id, username, role, crewMemberId }`. 200 |
| GET | `/users` | A | Daftar pengguna, paging, filter `role`, `enabled`. 200 |
| POST | `/users` | A | Membuat pengguna `{ username, password, role, crewMemberId? }`. Kata sandi minimal 10 karakter. 201 |
| GET | `/users/{id}` | A | Detail pengguna tanpa hash. 200 |
| PATCH | `/users/{id}` | A | Mengubah `role`, `enabled`, `password`, `crewMemberId`. Wajib `If-Match`. 200 |

### 13.2 Data referensi (tag `reference`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/airports` | Semua | Daftar bandara, filter `q`. 200 |
| POST | `/airports` | A | Membuat bandara. 201. Galat: `DUPLICATE_RESOURCE` |
| GET, PUT | `/airports/{id}` | Semua (GET), A (PUT) | Detail dan pembaruan. PUT wajib `If-Match` |
| GET | `/aircraft-types` | Semua | Daftar tipe pesawat beserta komplemennya. 200 |
| POST | `/aircraft-types` | A | Membuat tipe pesawat. 201 |
| GET, PUT | `/aircraft-types/{id}` | Semua (GET), A (PUT) | Detail dan pembaruan |
| PUT | `/aircraft-types/{id}/complements` | A | Mengganti seluruh komplemen `[ { position, requiredCount } ]`. 200 |

### 13.3 Kru (tag `crew`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/crew-members` | A, S | Daftar kru, filter `status`, `roleGroup`, `position`, `q` (nama atau nomor pegawai). 200 |
| POST | `/crew-members` | A | Membuat kru. 201. Galat: `DUPLICATE_RESOURCE`, `VALIDATION_FAILED` bila posisi tidak sesuai kelompok |
| GET | `/crew-members/{id}` | A, S, C (diri sendiri) | Detail kru. 200 |
| PUT | `/crew-members/{id}` | A | Pembaruan; mengubah `status` ke `INACTIVE` tidak menghapus penugasan, tetapi memunculkan `CREW_INACTIVE` pada validasi. Wajib `If-Match` |
| GET | `/crew-members/{id}/qualifications` | A, S, C (diri sendiri) | Daftar type rating. 200 |
| POST | `/crew-members/{id}/qualifications` | A | Menambah type rating `{ aircraftTypeId, validFrom, validUntil? }`. 201 |
| DELETE | `/crew-members/{id}/qualifications/{qualificationId}` | A | Menghapus type rating. 204 |
| GET | `/crew-members/{id}/credentials` | A, S, C (diri sendiri) | Daftar kredensial beserta `daysUntilExpiry`. 200 |
| POST | `/crew-members/{id}/credentials` | A | Menambah kredensial `{ type, validFrom, validUntil, referenceNo? }`. 201 |
| PUT | `/crew-members/{id}/credentials/{credentialId}` | A | Memperbarui kredensial, misalnya perpanjangan. 200 |
| GET | `/crew-members/{id}/absences` | A, S, C (diri sendiri) | Daftar absensi, filter `from`, `to`. 200 |
| POST | `/crew-members/{id}/absences` | A, S | Menambah absensi manual. 201. Galat: `DUPLICATE_RESOURCE` bila tumpang tindih |
| DELETE | `/crew-members/{id}/absences/{absenceId}` | A, S | Menghapus absensi manual; absensi dari cuti yang disetujui tidak bisa dihapus lewat jalur ini. 204 |

### 13.4 Periode, penerbangan, dan pairing (tag `roster-periods`, `flights`, `pairings`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/roster-periods` | A, S, C | Daftar periode. Kru hanya melihat yang `PUBLISHED`. 200 |
| POST | `/roster-periods` | A, S | Membuat periode `{ name, startDate, endDate }`, status `DRAFT`. 201. Galat: `DUPLICATE_RESOURCE` bila tumpang tindih |
| GET | `/roster-periods/{id}` | A, S, C | Detail periode. Kru hanya untuk yang `PUBLISHED`. 200 |
| GET | `/roster-periods/{id}/summary` | A, S | Jumlah pairing, slot total dan terisi, jumlah `ERROR` dan `WARNING`, jam terbang tiap kru. 200 |
| GET | `/roster-periods/{id}/violations` | A, S | Validasi seluruh periode: `{ errors, warnings, violations[] }`, filter `severity`, `crewMemberId`, `code`. 200 |
| POST | `/roster-periods/{id}/publish` | S | Menerbitkan periode bila aturan penerbitan bagian 10 terpenuhi. Wajib `If-Match`, mendukung `Idempotency-Key`. 200. Galat: `PERIOD_HAS_ERRORS` (memuat `violations`), `STATE_TRANSITION_INVALID`. Efek: status `PUBLISHED`, `published_at` terisi, notifikasi `ROSTER_PUBLISHED` ke semua kru yang bertugas, audit `PERIOD_PUBLISHED` |
| POST | `/roster-periods/{id}/reopen` | A | Body `{ reason }` (wajib). `PUBLISHED` menjadi `DRAFT`. Audit `PERIOD_REOPENED`. 200 |
| POST | `/roster-periods/{id}/archive` | A, S | `PUBLISHED` menjadi `ARCHIVED`; hanya bisa dibaca. 200 |
| GET | `/flights` | A, S | Filter `periodId`, `from`, `to`, `status`, `unassigned` (belum masuk pairing). 200 |
| POST | `/flights` | A, S | Membuat penerbangan; hanya pada periode `DRAFT`. 201 |
| GET, PUT | `/flights/{id}` | A, S | Detail dan pembaruan; PUT hanya bila periode `DRAFT`, wajib `If-Match`. Bila penerbangan sudah masuk pairing, rentang pairing dan salinan `span` penugasan dihitung ulang dalam transaksi yang sama, lalu aturan divalidasi ulang |
| DELETE | `/flights/{id}` | A, S | Hanya bila belum masuk pairing. 204 |
| GET | `/pairings` | A, S, C | Filter `periodId`, `from`, `to`, `unfilled` (komplemen belum penuh). Kru hanya melihat pairing periode `PUBLISHED`. 200 |
| POST | `/pairings` | A, S | Membuat pairing `{ periodId, code, baseAirportId, aircraftTypeId, legs: [ { flightId, dutyNo, legNo } ] }`. 201. Galat: `PAIRING_INVALID` (memuat daftar aturan 7.4 yang dilanggar), `PERIOD_NOT_EDITABLE`, `DUPLICATE_RESOURCE` |
| GET | `/pairings/{id}` | A, S, C | Pairing lengkap: legs beserta detail penerbangan, daftar duty dengan `report` dan `release` untuk kokpit dan kabin, komplemen, dan penugasan terisi. 200 |
| PUT | `/pairings/{id}/legs` | A, S | Mengganti seluruh leg; validasi aturan 7.4. Bila pairing sudah punya penugasan, `span` penugasan dihitung ulang dan seluruh kru terkait divalidasi ulang; hasil `ERROR` membatalkan perubahan dengan `PAIRING_INVALID` memuat `violations`. Wajib `If-Match` |
| DELETE | `/pairings/{id}` | A, S | Hanya bila tanpa penugasan dan periode `DRAFT`. 204 |
| GET | `/pairings/{id}/candidates` | S | Query `position` (wajib). Untuk tiap kru aktif berposisi itu: `{ crewMemberId, fullName, employeeNo, eligible, errorCount, warningCount, topViolation }` dari validasi dry-run penugasan ke slot kosong pertama. Urut: layak dulu, lalu sisa batas jam terbanyak. 200 |

### 13.5 Penugasan (tag `assignments`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/assignments` | A, S | Filter `periodId`, `pairingId`, `crewMemberId`, `from`, `to`. 200 |
| POST | `/assignments/validate` | S | Dry-run: body sama dengan pembuatan. Selalu 200 `{ allowed, errors, warnings, violations[] }`; tidak menyimpan apa pun |
| POST | `/assignments` | S | Membuat penugasan. 201 beserta `warnings[]`. Galat: `ASSIGNMENT_REJECTED` (422), `PERIOD_NOT_EDITABLE`, `DUPLICATE_RESOURCE` bila slot sudah terisi. Pada periode PUBLISHED body wajib memuat changeReason. Mendukung `Idempotency-Key` |
| PUT | `/assignments/{id}` | S | Mengganti kru pada penugasan `{ crewMemberId }`. Wajib `If-Match`. Validasi sama dengan pembuatan. Pada periode PUBLISHED body wajib memuat changeReason |
| DELETE | `/assignments/{id}` | S | Menghapus penugasan. Pada periode PUBLISHED kirim query changeReason. Wajib `If-Match`. 204 |

**Alur `POST /assignments`**

1. Autentikasi dan otorisasi peran `SCHEDULER`.
2. Muat pairing dan periode. Periode `DRAFT`: lanjut. Periode `PUBLISHED`: body wajib memuat `changeReason` (5 sampai 200 karakter), dan perubahan memicu notifikasi `ASSIGNMENT_CHANGED` ke kru terkait. Periode `ARCHIVED`: `PERIOD_NOT_EDITABLE`.
3. Periksa `position` sesuai komplemen dan `slotNo` dalam rentang; bila tidak, `VALIDATION_FAILED`.
4. Bangun `RosterSnapshot` dengan `RuleInputLoader`, lalu `.with(usulan, [])`.
5. Jalankan `RuleEngine.validate` dengan `crewScope` = kru yang diusulkan.
6. Bila ada `ERROR`, balas 422 `ASSIGNMENT_REJECTED` dengan semua pelanggaran; tidak ada yang disimpan.
7. Simpan dalam transaksi. Bila database menolak lewat `ex_assignment_no_overlap`, terjemahkan menjadi 422 `ASSIGNMENT_REJECTED` dengan pelanggaran `ASSIGNMENT_OVERLAP`; bila `uq_assignment_slot` atau `uq_assignment_crew_pairing`, menjadi 409 `DUPLICATE_RESOURCE`.
8. Tulis `audit_events` (`ASSIGNMENT_CREATED`) dalam transaksi yang sama.
9. Balas 201 dengan penugasan dan `warnings[]` berisi pelanggaran `WARNING`.

**Contoh body dan respons**

```json
POST /api/v1/assignments
{ "pairingId": "91be...", "crewMemberId": "3f0c...", "position": "CAPTAIN", "slotNo": 1 }

201 Created
ETag: "0"
{
  "id": "a7d1...", "pairingId": "91be...", "crewMemberId": "3f0c...",
  "position": "CAPTAIN", "slotNo": 1, "source": "MANUAL", "version": 0,
  "spanStart": "2027-01-05T21:30:00Z", "spanEnd": "2027-01-06T10:45:00Z",
  "warnings": [ { "code": "LIMIT_NEARLY_REACHED", "severity": "WARNING", "message": "..." } ]
}

POST /api/v1/assignments/validate  ->  200 OK
{ "allowed": false, "errors": 1, "warnings": 0,
  "violations": [ { "code": "REST_TOO_SHORT", "severity": "ERROR", "message": "..." } ] }
```

Semua operasi tulis yang berhasil menambah baris di `audit_events` dengan `before` dan `after` bila relevan. Daftar `action` dan saat penulisannya ada di bagian 15.

### 13.6 Jadwal dan batas jam kru (tag `schedule`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/me/schedule` | C | Query `from`, `to` (default: bulan berjalan). Jadwal kru yang sedang login dari periode `PUBLISHED`: pairing, duty, leg, dan absensi. 200. Galat: `NOT_FOUND` bila akun tidak terhubung ke kru |
| GET | `/me/limits` | C | Query `asOf` (default hari ini dalam `calendar-zone`). Sisa batas jam kru yang sedang login. 200 |
| GET | `/me/schedule.ics` | C | Query `from`, `to`. Berkas iCal, `Content-Type: text/calendar`. Lihat bagian 18 (F10) |
| GET | `/crew-members/{id}/schedule` | A, S | Seperti `/me/schedule` untuk kru tertentu, termasuk periode `DRAFT`. 200 |
| GET | `/crew-members/{id}/limits` | A, S | Seperti `/me/limits`, menghitung semua penugasan termasuk yang `DRAFT`. 200 |

Batas yang dihitung `/limits` adalah R01 sampai R04 untuk kru kokpit: jendela 24 jam dan 7 hari yang berakhir pada akhir hari `asOf`, bulan kalender dan tahun kalender yang memuat `asOf`. Untuk kru kabin, `applicable` bernilai false dan `limits` kosong; yang relevan bagi mereka adalah FDP dan istirahat, yang tampil sebagai pelanggaran.

```json
GET /api/v1/me/limits?asOf=2027-01-20
{
  "crewMemberId": "3f0c...", "asOf": "2027-01-20", "applicable": true,
  "limits": [
    { "code": "FLIGHT_TIME_7D", "label": "Jam terbang 7 hari",
      "usedMinutes": 1620, "limitMinutes": 1800, "remainingMinutes": 180,
      "windowStart": "2027-01-13T17:00:00Z", "windowEnd": "2027-01-20T17:00:00Z" },
    { "code": "FLIGHT_TIME_MONTH", "label": "Jam terbang bulan Januari 2027",
      "usedMinutes": 3480, "limitMinutes": 6600, "remainingMinutes": 3120,
      "windowStart": "2026-12-31T17:00:00Z", "windowEnd": "2027-01-31T17:00:00Z" },
    { "code": "FLIGHT_TIME_YEAR", "label": "Jam terbang tahun 2027",
      "usedMinutes": 3480, "limitMinutes": 63000, "remainingMinutes": 59520,
      "windowStart": "2026-12-31T17:00:00Z", "windowEnd": "2027-12-31T17:00:00Z" }
  ]
}
```

```json
GET /api/v1/me/schedule?from=2027-01-01&to=2027-01-31
{
  "crewMemberId": "3f0c...", "from": "2027-01-01", "to": "2027-01-31",
  "items": [ {
    "pairingId": "91be...", "pairingCode": "P2701-014", "periodId": "c04a...",
    "position": "FIRST_OFFICER",
    "duties": [ {
      "dutyNo": 1, "report": "2027-01-05T21:00:00Z", "release": "2027-01-06T04:15:00Z",
      "fdpMinutes": 435, "flightMinutes": 290,
      "legs": [ { "flightNo": "AD201", "origin": "CGK", "destination": "SUB",
                  "departure": "2027-01-05T22:00:00Z", "arrival": "2027-01-06T00:05:00Z" } ]
    } ]
  } ],
  "absences": [ { "type": "ANNUAL_LEAVE", "startDate": "2027-01-20", "endDate": "2027-01-22" } ]
}
```

### 13.7 Audit (tag `audit`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/audit-events` | A, S | Filter `periodId`, `entityType`, `entityId`, `actor` (username), `action`, `since` (instan), `from`, `to`. Terbaru dulu, paging. Dipakai juga untuk memberi tahu scheduler bahwa rekan mengubah periode yang sama: klien menanyakan `periodId` dengan `since` sama dengan waktu terakhir ia memeriksa. 200 |
| GET | `/audit-events/{id}` | A, S | Satu kejadian lengkap dengan `before` dan `after`. 200 |

### 13.8 Cuti (tag `leave`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| POST | `/leave-requests` | C | Body `{ type, startDate, endDate, reason? }` (`type` bukan `SICK`). 201 beserta `conflicts[]`: penugasan yang sudah ada pada rentang itu. Galat: `VALIDATION_FAILED` bila rentang lampau atau tumpang tindih dengan absensi |
| GET | `/leave-requests` | S, C (diri sendiri) | Filter `status`, `crewMemberId` (hanya S), `from`, `to`. 200 |
| GET | `/leave-requests/{id}` | S, C (diri sendiri) | Detail. 200 |
| POST | `/leave-requests/{id}/approve` | S | Body `{ note? }`. Wajib `If-Match`. Galat: `LEAVE_CONFLICTS_WITH_ASSIGNMENTS` bila masih ada penugasan pada rentang itu; scheduler harus melepas atau menggantinya dulu. Efek: baris `crew_absences` dibuat, notifikasi `LEAVE_DECIDED`, audit |
| POST | `/leave-requests/{id}/reject` | S | Body `{ note }` (wajib). Wajib `If-Match`. Efek: notifikasi `LEAVE_DECIDED`, audit |
| POST | `/leave-requests/{id}/cancel` | C (diri sendiri) | Hanya saat `PENDING`. 200 |

### 13.9 Tukar jadwal (tag `swaps`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| POST | `/swap-requests` | C | Body `{ requesterAssignmentId, targetCrewMemberId, counterAssignmentId?, reason? }`. Pemohon harus pemilik penugasan, target berposisi sama dan berbeda dari pemohon, periode `PUBLISHED`, dan keberangkatan pertama paling cepat `roster.swap.min-notice` (default 48 jam) lagi. Dry-run engine pada keadaan sesudah tukar; bila ada `ERROR`, 422 `SWAP_ILLEGAL`. 201 dengan status `PENDING_PEER`. Mendukung `Idempotency-Key` |
| GET | `/swap-requests` | S, C | Kru melihat yang melibatkan dirinya (sebagai pemohon atau target); scheduler melihat semua. Filter `status`. 200 |
| GET | `/swap-requests/{id}` | S, C (pihak terkait) | Detail beserta `validation_snapshot`. 200 |
| POST | `/swap-requests/{id}/accept` | C (target) | `PENDING_PEER` menjadi `PENDING_SCHEDULER`. Wajib `If-Match` |
| POST | `/swap-requests/{id}/decline` | C (target) | `PENDING_PEER` menjadi `REJECTED`. Wajib `If-Match` |
| POST | `/swap-requests/{id}/cancel` | C (pemohon) | Dari `PENDING_PEER` atau `PENDING_SCHEDULER` menjadi `CANCELLED`. Wajib `If-Match` |
| POST | `/swap-requests/{id}/approve` | S | Validasi ulang pada data terkini; bila ada `ERROR`, 422 `SWAP_ILLEGAL` dan status tetap. Bila lolos, dalam satu transaksi: kru pada penugasan diganti (`source = SWAP`), `SET CONSTRAINTS ex_assignment_no_overlap DEFERRED` dipakai agar penukaran dua pairing yang berimpit tidak ditolak di tengah transaksi, status menjadi `APPROVED`, audit dan notifikasi `SWAP_DECIDED` ke kedua kru. Wajib `If-Match` |
| POST | `/swap-requests/{id}/reject` | S | Body `{ note }` (wajib). Status `REJECTED`. Wajib `If-Match` |

### 13.10 Solver (tag `solver`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| POST | `/roster-periods/{id}/solver-runs` | S | Body `{ timeLimitSeconds (default 60, maksimal 300), lockExisting (default true), weights { fairness (0 sampai 10, default 5) } }`. 202 dengan status `QUEUED`. Galat: `SOLVER_RUN_ACTIVE`, `PERIOD_NOT_EDITABLE` bila periode bukan `DRAFT`. Mendukung `Idempotency-Key` |
| GET | `/roster-periods/{id}/solver-runs` | S | Riwayat run periode itu, terbaru dulu. 200 |
| GET | `/solver-runs/{id}` | S | Status, `stats`, jumlah usulan, `errorMessage`. 200 |
| GET | `/solver-runs/{id}/suggestions` | S | Daftar usulan `{ id, pairingId, pairingCode, crewMemberId, position, slotNo }`, ditambah `violations[]` hasil validasi seluruh usulan. 200 |
| POST | `/solver-runs/{id}/accept` | S | Body `{ mode: ALL }` atau `{ mode: SELECTED, suggestionIds: [...] }`. Hanya dari `SUCCEEDED`. Tiap usulan divalidasi ulang terhadap keadaan terkini; yang lolos disimpan sebagai penugasan (`source = SOLVER`), yang gagal dilaporkan di `rejected[]`. 200 `{ created, rejected[] }` |
| POST | `/solver-runs/{id}/cancel` | S | Dari `QUEUED` atau `RUNNING` menjadi `CANCELLED`. 200 |

### 13.11 Notifikasi (tag `notifications`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/notifications` | Semua | Notifikasi milik pengguna yang login, filter `unread=true`, terbaru dulu, paging. 200 |
| POST | `/notifications/{id}/read` | Semua | Menandai dibaca. 204 |
| POST | `/notifications/read-all` | Semua | Menandai semua dibaca. 204 |

### 13.12 Laporan dan operasional (tag `reports`, `ops`)

| Metode | Jalur | Peran | Fungsi dan hasil |
| --- | --- | --- | --- |
| GET | `/reports/workload` | A, S | Query `periodId` (wajib). Per kru: `flightMinutes`, `dutyDays`, `fdpMinutes`, `layoverNights`, `daysOff`. Per posisi: `min`, `max`, `mean`, `stdDev` dari `flightMinutes`. 200 |
| POST | `/admin/demo-data/reset` | A | Hanya aktif pada profil `demo`: menghapus semua data dan memuat ulang seed bagian 19. 204 |
| GET | `/actuator/health` | Publik | Status aplikasi dan database. Tidak membocorkan detail |
| GET | `/actuator/info` | Publik | Versi aplikasi dan commit |
| GET | `/actuator/prometheus` | A | Metrik Micrometer |

## 14. Autentikasi dan matriks peran

**Token.** Access token berupa JWT yang ditandatangani HS256 dengan rahasia dari variabel lingkungan `ROSTER_JWT_SECRET` (minimal 32 byte; aplikasi menolak mulai bila lebih pendek pada profil `prod`). Klaim: `sub` (id pengguna), `role`, `crewMemberId` (bila ada), `iat`, `exp` (15 menit), `jti`. Refresh token adalah 256 bit acak berformat base64url, berlaku 7 hari, dan hanya hash SHA-256-nya yang disimpan.

**Rotasi refresh token.** Tiap `/auth/refresh` mencabut token lama (`revoked_at`, `replaced_by_id`) dan menerbitkan pasangan baru. Bila token yang sudah diputar dipakai lagi, seluruh rantai token pengguna itu dicabut dan kejadian `REFRESH_TOKEN_REUSED` dicatat.

**Kata sandi.** bcrypt dengan strength 12, minimal 10 karakter. Hash tidak pernah muncul di respons, log, atau audit.

**Penguncian akun.** Lima kali login gagal berturut-turut mengisi `locked_until` 15 menit ke depan; selama itu login dijawab 423 `ACCOUNT_LOCKED`, termasuk bila kata sandinya benar. Login berhasil mereset hitungan. Respons login gagal memakai pesan yang sama untuk nama pengguna yang tidak ada dan kata sandi yang salah.

**Konfigurasi Spring Security.** Sesi stateless; CSRF dimatikan karena memakai bearer token; deny by default, artinya setiap jalur wajib terautentikasi kecuali daftar putih (`/auth/login`, `/auth/refresh`, `/actuator/health`, `/actuator/info`, `/v3/api-docs/**`, `/swagger-ui/**`); otorisasi dengan `@PreAuthorize` pada metode service atau controller, bukan di filter jalur.

**Dua tingkat pemeriksaan.** Tingkat endpoint: peran tidak diizinkan dibalas 403 `FORBIDDEN`. Tingkat objek: kru yang meminta sumber daya milik kru lain (jadwal, cuti, tukar jadwal, kredensial) dibalas 404 `NOT_FOUND`, supaya keberadaannya tidak bocor.

| Kemampuan | ADMIN | SCHEDULER | CREW |
| --- | --- | --- | --- |
| Kelola pengguna | Ya | Tidak | Tidak |
| Kelola bandara, tipe pesawat, komplemen | Ya | Tidak | Tidak |
| Lihat dan ubah data kru, kualifikasi, kredensial | Ya | Lihat saja | Lihat milik sendiri |
| Tambah dan hapus absensi manual | Ya | Ya | Tidak |
| Buat dan ubah periode, penerbangan, pairing | Ya | Ya | Tidak |
| Buat, ubah, hapus penugasan; validasi dry-run | Tidak | Ya | Tidak |
| Terbitkan periode | Tidak | Ya | Tidak |
| Buka kembali periode terbit | Ya | Tidak | Tidak |
| Arsipkan periode | Ya | Ya | Tidak |
| Lihat roster `DRAFT` dan pelanggaran | Ya | Ya | Tidak |
| Lihat roster `PUBLISHED` | Ya | Ya | Milik sendiri |
| Jadwal dan batas jam pribadi, iCal | Tidak | Tidak | Ya |
| Jadwal dan batas jam kru lain | Ya | Ya | Tidak |
| Ajukan dan batalkan cuti | Tidak | Tidak | Ya |
| Setujui dan tolak cuti | Tidak | Ya | Tidak |
| Ajukan tukar jadwal; terima atau tolak sebagai target | Tidak | Tidak | Ya |
| Setujui dan tolak tukar jadwal | Tidak | Ya | Tidak |
| Jalankan, batalkan, dan terima solver | Tidak | Ya | Tidak |
| Baca audit | Ya | Ya | Tidak |
| Laporan beban kerja | Ya | Ya | Tidak |
| Metrik Prometheus dan reset data demo | Ya | Tidak | Tidak |

**Pemisahan tugas yang disengaja.** `ADMIN` tidak menyusun roster dan `SCHEDULER` tidak mengubah data master kru, sehingga audit selalu menunjukkan siapa yang bertanggung jawab atas jenis perubahan apa. Kemampuan membuka kembali periode terbit sengaja hanya milik `ADMIN`.

**Akun demo (hanya profil `demo`).** Satu `admin`, dua `scheduler` (`scheduler1`, `scheduler2`, untuk menguji edit bersamaan), dan satu akun kru untuk tiap anggota kru dengan nama pengguna berupa nomor pegawai huruf kecil, contoh `ad-1001`. Kata sandi demo dibaca dari `ROSTER_DEMO_PASSWORD` dan dicantumkan di README untuk demo publik; profil `prod` tidak membuat akun apa pun.

**Tes keamanan wajib (`SecurityIT`):**

1. Setiap jalur selain daftar putih mengembalikan 401 tanpa token.
2. Token kedaluwarsa, token dengan tanda tangan salah, dan token dengan klaim `role` yang diubah ditolak.
3. Untuk tiap baris matriks di atas, peran yang tidak diizinkan mendapat 403.
4. Kru yang meminta jadwal, cuti, atau tukar jadwal kru lain mendapat 404.
5. Lima login gagal mengunci akun; login benar sesudahnya tetap 423 sampai `locked_until` lewat.
6. Memakai ulang refresh token yang sudah diputar mencabut seluruh rantai.
7. Respons tidak pernah memuat `password_hash` atau `token_hash`.

## 15. Konkurensi, audit, dan idempotensi

### 15.1 Konkurensi

Dua scheduler bisa mengubah periode yang sama pada saat yang sama. Pertahanannya berlapis, dari yang terdekat dengan pengguna sampai database.

1. **Optimistic locking.** Entitas bertanda (V) memakai `@Version`. Klien membaca `ETag` dan mengirimnya kembali sebagai `If-Match`. Versi tidak cocok menghasilkan 409 `VERSION_CONFLICT` dengan `currentVersion`.
2. **Kunci per kru.** Setiap transaksi yang menulis penugasan lebih dulu mengambil `SELECT ... FOR UPDATE` pada baris `crew_members` kru yang terlibat, diurutkan menurut `id` agar tidak terjadi deadlock (penukaran dua kru mengunci keduanya). Tanpa ini, dua penugasan yang masing-masing sah bisa bersama-sama melewati batas jam bulanan karena sama-sama membaca snapshot lama. Kunci ini membuat validasi dan penyimpanan satu kru berjalan serial.
3. **Kunci periode.** Transaksi penugasan mengambil kunci baca (`PESSIMISTIC_READ`) pada baris `roster_periods`; penerbitan mengambil kunci tulis (`PESSIMISTIC_WRITE`). Penerbitan menunggu penulisan yang sedang berjalan, dan penulisan sesudahnya melihat status `PUBLISHED`.
4. **Constraint database.** `ex_assignment_no_overlap`, `uq_assignment_slot`, dan `uq_assignment_crew_pairing` adalah pagar terakhir. Pelanggarannya diterjemahkan ke galat API pada bagian 13.5, bukan dibiarkan menjadi 500.

| Skenario | Hasil yang diharapkan |
| --- | --- |
| Dua scheduler menugaskan kru yang sama ke dua pairing berimpit secara bersamaan | Satu berhasil; yang lain 422 `ASSIGNMENT_REJECTED` dengan `ASSIGNMENT_OVERLAP` |
| Dua scheduler mengisi slot yang sama | Satu berhasil; yang lain 409 `DUPLICATE_RESOURCE` |
| Dua scheduler mengubah penugasan yang sama dengan `If-Match` sama | Satu berhasil; yang lain 409 `VERSION_CONFLICT` |
| Dua penugasan sah masing-masing tetapi bersama-sama melewati batas jam bulanan kru | Yang kedua ditolak `ASSIGNMENT_REJECTED` dengan `FLIGHT_TIME_MONTH_EXCEEDED` |
| Penerbitan berlangsung saat penugasan sedang ditulis | Penerbitan menunggu; validasinya melihat keadaan setelah penulisan selesai |
| Persetujuan tukar jadwal berlangsung saat scheduler mengubah salah satu penugasan | Salah satu menunggu kunci kru; yang kedua memvalidasi ulang pada keadaan terbaru |

**Tes konkurensi (`ConcurrencyIT`).** Tiap baris tabel menjadi satu tes yang menjalankan dua thread dengan `CountDownLatch` agar berangkat bersamaan terhadap PostgreSQL Testcontainers, lalu memeriksa tepat satu keberhasilan dan jenis galat pihak yang kalah.

### 15.2 Audit

`AuditService.record(...)` dipanggil di dalam transaksi bisnis yang sama, sehingga perubahan dan jejaknya berhasil atau gagal bersama. `before` dan `after` adalah JSON dari DTO entitas tanpa rahasia. Pada perubahan periode `PUBLISHED`, `changeReason` dicatat di `after`.

| Kelompok | `action` | `entity_type` |
| --- | --- | --- |
| Penugasan | `ASSIGNMENT_CREATED`, `ASSIGNMENT_UPDATED`, `ASSIGNMENT_DELETED` | `ASSIGNMENT` |
| Pairing dan penerbangan | `PAIRING_CREATED`, `PAIRING_UPDATED`, `PAIRING_DELETED`, `FLIGHT_CREATED`, `FLIGHT_UPDATED`, `FLIGHT_DELETED` | `PAIRING`, `FLIGHT` |
| Periode | `PERIOD_CREATED`, `PERIOD_PUBLISHED`, `PERIOD_REOPENED`, `PERIOD_ARCHIVED` | `ROSTER_PERIOD` |
| Data kru | `CREW_CREATED`, `CREW_UPDATED`, `QUALIFICATION_ADDED`, `QUALIFICATION_REMOVED`, `CREDENTIAL_CREATED`, `CREDENTIAL_UPDATED`, `ABSENCE_CREATED`, `ABSENCE_DELETED` | `CREW_MEMBER` |
| Cuti | `LEAVE_REQUESTED`, `LEAVE_APPROVED`, `LEAVE_REJECTED`, `LEAVE_CANCELLED` | `LEAVE_REQUEST` |
| Tukar jadwal | `SWAP_REQUESTED`, `SWAP_ACCEPTED`, `SWAP_DECLINED`, `SWAP_CANCELLED`, `SWAP_APPROVED`, `SWAP_REJECTED`, `SWAP_EXPIRED` | `SWAP_REQUEST` |
| Solver | `SOLVER_RUN_REQUESTED`, `SOLVER_RUN_COMPLETED`, `SOLVER_RUN_ACCEPTED`, `SOLVER_RUN_CANCELLED` | `SOLVER_RUN` |
| Pengguna dan sesi | `USER_CREATED`, `USER_UPDATED`, `LOGIN_SUCCEEDED`, `LOGIN_FAILED`, `REFRESH_TOKEN_REUSED` | `USER` |

Aturan audit: tabel hanya bisa ditambah (trigger bagian 8); tidak ada endpoint tulis untuk audit; `GET` tidak menghasilkan audit kecuali login; kegagalan menulis audit membatalkan operasi bisnisnya. Tiap tes endpoint tulis memeriksa bahwa tepat satu baris audit dengan `action` yang benar muncul.

### 15.3 Idempotensi

Berlaku untuk `POST` yang membuat penugasan, solver run, tukar jadwal, dan yang menerbitkan periode, bila klien mengirim `Idempotency-Key`. `PUT`, `PATCH`, dan `DELETE` sudah aman diulang karena `If-Match`.

1. Hitung `request_hash` = SHA-256 dari metode, jalur, dan isi request yang dinormalkan.
2. Dalam transaksi bisnis yang sama, sisipkan baris `idempotency_keys` (`INSERT ... ON CONFLICT DO NOTHING`). Bila penyisipan berhasil, jalankan operasi dan simpan `response_status` dan `response_body` pada baris itu sebelum commit.
3. Bila baris sudah ada: `request_hash` berbeda dibalas 422 `IDEMPOTENCY_KEY_REUSED`; `request_hash` sama mengembalikan respons tersimpan dengan header `Idempotent-Replayed: true`.
4. Permintaan kembar yang tiba bersamaan: penyisipan kedua menunggu transaksi pertama selesai (indeks unik), lalu membaca respons tersimpan. Karena respons ditulis dalam transaksi yang sama, tidak ada keadaan setengah jalan.
5. Respons galat 4xx tidak disimpan, sehingga klien bisa mencoba lagi dengan kunci yang sama setelah memperbaiki permintaan. Hanya respons 2xx yang disimpan.
6. Job harian menghapus baris yang `expires_at` lewat.

## 16. Alur status

Empat objek punya mesin status. Hanya transisi pada gambar yang sah; permintaan lain ditolak dengan galat di bagian 12, dan setiap transisi tercatat di audit (bagian 15).

*Diagram: Empat alur status; hanya periode roster yang bisa kembali ke DRAFT (alur status · 4 mesin status)*

Periode roster adalah satu-satunya yang bisa mundur, lewat reopen oleh ADMIN. Tukar jadwal, cuti, dan solver run tidak pernah kembali dari status akhir; solver run baru dibuat bila hasilnya perlu diulang.

## 17. Solver roster (OR-Tools)

Solver (F7) mengusulkan penugasan untuk slot yang masih kosong pada periode `DRAFT`, memenuhi aturan keras bagian 10 dan meratakan beban kerja. Hasilnya hanya usulan: scheduler memeriksa dan menerimanya lewat `POST /solver-runs/{id}/accept`. Solver adalah fitur yang dikorbankan lebih dulu bila waktu mepet (bagian 3).

### 17.1 Proses worker

`roster-solver` adalah aplikasi Spring Boot tanpa web server. Konfigurasi default di bawah `roster.solver`.

| Properti | Default | Arti |
| --- | --- | --- |
| `poll-interval` | `PT5S` | Jeda antar pengecekan antrean |
| `heartbeat-interval` | `PT10S` | Frekuensi `heartbeat_at` diperbarui saat `RUNNING` |
| `stale-after` | `PT60S` | Run `RUNNING` dengan heartbeat lebih lama dari ini dianggap hilang |
| `workers` | `min(4, jumlah CPU)` | `num_search_workers` CP-SAT |
| `max-duty-dates-per-7-days` | `6` | Pendekatan konservatif untuk R08, bagian 17.3 |
| `unfilled-weight` | `100000` | Bobot satu slot tak terisi |

Siklus hidup satu run:

1. Tiap `poll-interval`, worker menjalankan kueri `FOR UPDATE SKIP LOCKED` (bagian 8) dalam transaksi pendek. Bila ada, status menjadi `RUNNING`, `worker_id`, `started_at`, dan `heartbeat_at` diisi, lalu transaksi di-commit sebelum penghitungan dimulai.
2. Utas heartbeat memperbarui `heartbeat_at` tiap `heartbeat-interval`, dan memeriksa apakah status berubah menjadi `CANCELLED`; bila ya, ia memanggil `CpSolver.stopSearch()`.
3. Worker memuat `RosterSnapshot` dengan `RuleInputLoader`, membangun model, dan menyelesaikannya.
4. Hasil diperiksa ulang oleh `RuleEngine` (bagian 17.5), lalu usulan disimpan ke `solver_suggestions`, `stats` diisi, `finished_at` diisi, dan status diperbarui dalam satu transaksi.
5. Pekerjaan pemulihan berjalan di worker tiap menit: run `RUNNING` dengan `heartbeat_at` lebih tua dari `stale-after` diberi status `FAILED` dengan `error_message = WORKER_LOST`. Run tidak dijalankan ulang otomatis; scheduler meminta ulang.

Docker image worker memakai base `eclipse-temurin` berbasis glibc, bukan Alpine, karena pustaka native OR-Tools membutuhkannya. Pustaka dimuat dengan `Loader.loadNativeLibraries()` saat start; bila gagal, worker berhenti dengan galat jelas dan `/actuator/health` melaporkan DOWN.

### 17.2 Himpunan dan variabel

- **Slot yang dicari.** Untuk tiap pairing `p` dan posisi `q`, kebutuhan sisa `need(p,q) = required(p,q) - locked(p,q)`. Dengan `lockExisting = true` semua penugasan yang ada terkunci. Dengan `false`, hanya penugasan `source = SOLVER` yang dilepas; penugasan `MANUAL` dan `SWAP` tetap terkunci.
- **Kandidat.** Pasangan kru `c` dan pairing `p` layak bila lolos penyaringan statis: kru aktif, posisi sama dengan `q`, base sama, kualifikasi berlaku (R09), kredensial berlaku (R10), tidak ada absensi yang bentrok (R11), dan tidak bertabrakan dengan penugasan terkunci kru itu (R12). Penyaringan memakai fungsi `StaticEligibility` di `roster-rules`, bukan salinan logika.
- **Variabel keputusan.** `x[c,p]` boolean untuk tiap pasangan layak. Slot bernomor ditentukan setelah penyelesaian: kru terpilih untuk `(p,q)` diurutkan menurut nomor pegawai dan menempati nomor slot kosong terkecil.
- **Variabel kekurangan.** `u[p,q]` integer dari 0 sampai `need(p,q)`: jumlah slot yang dibiarkan kosong.

### 17.3 Kendala

| Kendala | Rumusan |
| --- | --- |
| Komplemen | Untuk tiap `(p,q)`: jumlah `x[c,p]` untuk kru berposisi `q`, ditambah `u[p,q]`, sama dengan `need(p,q)` |
| Tabrakan waktu | Untuk tiap kru `c` dan tiap pasangan pairing `p1`, `p2` yang spannya tumpang tindih: `x[c,p1] + x[c,p2] <= 1` |
| Istirahat (R06, R07) | Untuk tiap pasangan pairing yang ada duty-nya dengan istirahat di bawah minimum (kokpit 9 jam; kabin memakai `standard-cabin` 9 jam, jadi istirahat dikurangi tidak pernah diusulkan): `x[c,p1] + x[c,p2] <= 1`. Pasangan dihitung sekali di awal dengan `DutyCalculator` |
| Jam terbang 24 jam dan 7 hari (R01, R02), kokpit | Untuk tiap jendela kandidat `w` (diawali tiap keberangkatan, diakhiri tiap kedatangan, semua pairing kandidat dan terkunci): jumlah `x[c,p] * flightIn(p,w)` dalam menit ditambah menit terkunci kru itu pada `w` tidak melebihi batas. Jendela yang tidak mungkin terlampaui dibuang |
| Jam terbang bulan dan tahun (R03, R04) | Jumlah `x[c,p] * menit(p, bulan)` ditambah menit terkunci dan baseline tidak melebihi batas |
| 24 jam bebas tugas (R08) | Variabel `y[c,d]` boolean per kru dan tanggal `d` dalam `calendar-zone`: `y[c,d] >= x[c,p]` untuk tiap `p` yang duty-nya menyentuh `d`. Untuk tiap jendela 7 tanggal berurutan: jumlah `y[c,d]` tidak melebihi `max-duty-dates-per-7-days`. Ini syarat cukup, tidak perlu: satu tanggal tanpa duty berarti 24 jam bebas. Tanggal yang disentuh penugasan terkunci dihitung sebagai `y = 1` |
| FDP (R05) | Sifat pairing, bukan pilihan. Pairing yang FDP-nya melebihi batas untuk suatu kelompok dilaporkan di `stats.unfillablePairings` dan seluruh slotnya dibiarkan kosong |

### 17.4 Fungsi tujuan

Minimalkan:

```text
unfilled-weight * jumlah semua u[p,q]
  + fairness * jumlah untuk tiap kelompok posisi g dari (hi[g] - lo[g])
```

`load[c]` adalah menit terbang kru `c` dalam periode (dari `x` ditambah menit terkunci). `hi[g] >= load[c]` dan `lo[g] <= load[c]` untuk semua kru `c` kelompok posisi `g` yang punya paling sedikit satu kandidat. `fairness` adalah parameter 0 sampai 10 dari request; 0 mematikan pemerataan. Dengan `unfilled-weight = 100000`, mengisi satu slot selalu lebih penting daripada pemerataan.

### 17.5 Penyelesaian dan pemeriksaan ulang

- **Parameter CP-SAT:** `max_time_in_seconds = timeLimitSeconds`, `num_search_workers = workers`, `random_seed = 42`, log pencarian dimatikan. Tes memakai satu worker agar hasil deterministik.
- **Pemetaan status.** `OPTIMAL` atau `FEASIBLE` menjadi `SUCCEEDED` (`stats.optimal` true bila `OPTIMAL`). `INFEASIBLE` menjadi `INFEASIBLE` dengan `error_message` yang menyebut bahwa penugasan terkunci sudah saling bertentangan. `UNKNOWN` (batas waktu habis tanpa solusi) menjadi `TIMEOUT`. Pengecualian menjadi `FAILED`.
- **Pemeriksaan ulang.** Sebelum menyimpan, worker menjalankan `RuleEngine.validate` pada snapshot ditambah semua usulan. Bila ada `ERROR` (artinya model kurang ketat), usulan yang terlibat dibuang dan dicatat di `stats.droppedSuggestions`; proses diulang sampai tidak ada `ERROR`. `WARNING` tetap dikembalikan lewat `/suggestions`.
- **`stats`:** `status` CP-SAT, `optimal`, `objective`, `bestBound`, `wallTimeMs`, `numVariables`, `numConstraints`, `unfilledSlots`, `suggestions`, `droppedSuggestions`, `unfillablePairings`.

### 17.6 Tes solver

1. **Instans kecil beroptimum diketahui:** tiga pilot, tiga pairing, hasil optimum dihitung tangan; satu worker, seed tetap.
2. **Tidak cukup kru:** lebih banyak slot daripada kru; semua kru terpakai, `unfilledSlots` sesuai hitungan, status `SUCCEEDED`.
3. **Kunci bertentangan:** dua penugasan terkunci yang saling tabrakan; status `INFEASIBLE`.
4. **Properti:** untuk instans acak dengan seed tetap, snapshot ditambah usulan tidak menghasilkan `ERROR` dari engine.
5. **Pemerataan:** pada instans simetris, selisih `hi - lo` dengan `fairness = 10` tidak lebih besar daripada dengan `fairness = 0`.
6. **Batas waktu:** `timeLimitSeconds = 1` pada instans besar menghasilkan `SUCCEEDED` (feasible) atau `TIMEOUT`, dan worker selesai dalam 5 detik.
7. **Pembatalan:** run dibatalkan saat `RUNNING`; worker berhenti dalam 15 detik dan status tetap `CANCELLED`.
8. **Pemulihan:** run `RUNNING` dengan heartbeat lama menjadi `FAILED` dengan `WORKER_LOST`.
9. **Antrean:** dua worker bersamaan tidak mengambil run yang sama (`SKIP LOCKED`).

**Target kinerja** pada data seed bagian 19 dengan 2 vCPU: usulan layak dalam 20 detik dan hasil terbaik dalam batas waktu bawaan 60 detik.

## 18. Ekspor iCal dan notifikasi

### 18.1 Ekspor iCal (F10)

`GET /me/schedule.ics?from=&to=` mengembalikan jadwal kru yang sedang login dari periode `PUBLISHED` sebagai berkas kalender RFC 5545, dibuat dengan ical4j. Rentang maksimal 366 hari; lebih dari itu `VALIDATION_FAILED`.

| Elemen | Isi |
| --- | --- |
| Header respons | `Content-Type: text/calendar; charset=utf-8`, `Content-Disposition: attachment; filename="jadwal-<employeeNo>-<from>-<to>.ics"` |
| `VCALENDAR` | `VERSION:2.0`, `PRODID:-//AeroDemo Airways//Crew Roster//ID`, `CALSCALE:GREGORIAN`, `METHOD:PUBLISH`, `X-WR-CALNAME:Jadwal AeroDemo`, `X-WR-TIMEZONE:Asia/Jakarta` |
| Satu `VEVENT` per duty | `DTSTART` dan `DTEND` = `report` dan `release` dalam UTC berakhiran `Z`. `SUMMARY` = kode pairing, posisi, dan rute duty, contoh `P2701-014 FO: CGK-SUB-CGK`. `LOCATION` = bandara asal leg pertama. `DESCRIPTION` = daftar leg dengan nomor penerbangan dan jam lokal (WIB atau WITA menurut bandara), disusun satu leg per baris |
| `UID` | `<assignmentId>-d<dutyNo>@aerodemo.example`, stabil antar ekspor agar aplikasi kalender memperbarui, bukan menggandakan |
| `DTSTAMP` | Waktu pembuatan dari bean `Clock` |
| Absensi | `VEVENT` sepanjang hari: `DTSTART;VALUE=DATE` pada `startDate` dan `DTEND;VALUE=DATE` pada `endDate` ditambah satu hari (batas akhir eksklusif). `SUMMARY` = jenis absensi dalam bahasa Indonesia. `UID` = `<absenceId>@aerodemo.example` |
| Pengaturan teks | Garis dilipat pada 75 oktet, koma, titik koma, garis miring terbalik, dan baris baru di-escape sesuai RFC 5545, akhir baris CRLF. Ical4j menangani ini; agent tidak menulis serializer sendiri |

**Tes (`IcalExportIT`):** berkas dibaca ulang dengan ical4j tanpa galat; jumlah `VEVENT` sama dengan jumlah duty ditambah absensi dalam rentang; `UID` sama pada dua ekspor berturut-turut; penugasan pada periode `DRAFT` tidak muncul; kru tidak bisa mengekspor jadwal kru lain.

### 18.2 Notifikasi (F9 dan pemberitahuan lain)

Notifikasi hanya disimpan di tabel `notifications` dan dibaca lewat API; tidak ada email atau push pada fase 1. Pembuatannya selalu satu transaksi dengan perubahan yang memicunya.

| Jenis | Pemicu | Penerima | `dedup_key` |
| --- | --- | --- | --- |
| `CREDENTIAL_EXPIRING` | Job harian: kredensial kru aktif berakhir dalam 30, 14, atau 7 hari, atau sudah berakhir | Akun kru yang bersangkutan dan semua `ADMIN` | `CRED:<credentialId>:<validUntil>:<ambang>:<userId>` dengan ambang `30`, `14`, `7`, atau `0` |
| `ROSTER_PUBLISHED` | Periode diterbitkan | Akun tiap kru yang punya penugasan di periode itu | `PUB:<periodId>:<publishedAtEpoch>:<userId>` |
| `ASSIGNMENT_CHANGED` | Penugasan dibuat, diganti, atau dihapus pada periode `PUBLISHED` | Kru sebelum dan sesudah perubahan | Tanpa kunci |
| `SWAP_REQUESTED` | Tukar jadwal dibuat (ke kru target); target menerima (ke semua `SCHEDULER`) | Target, lalu scheduler | Tanpa kunci |
| `SWAP_DECIDED` | Tukar jadwal disetujui, ditolak, ditolak target, dibatalkan, atau kedaluwarsa | Pemohon dan target | Tanpa kunci |
| `LEAVE_DECIDED` | Cuti disetujui atau ditolak | Kru pemohon | Tanpa kunci |

Pengajuan cuti baru tidak memberi notifikasi ke scheduler; scheduler melihatnya di daftar `GET /leave-requests?status=PENDING`. Judul dan isi notifikasi ditulis dalam bahasa Indonesia dari `messages_id.properties` di `roster-api`, memuat nama entitas dan tanggal, tanpa data kru lain.

### 18.3 Job terjadwal

Semua job memakai `@Scheduled` dengan zona `Asia/Jakarta` dan mengambil `pg_try_advisory_xact_lock` dengan kunci hash dari nama job di awal transaksi; instans yang tidak mendapat kunci melewati putaran itu. Dengan begitu menjalankan lebih dari satu instans API tidak menggandakan hasil, dan tidak butuh pustaka tambahan.

| Job | Jadwal | Aksi |
| --- | --- | --- |
| `credential-reminders` | Harian 02:00 | Membuat notifikasi `CREDENTIAL_EXPIRING` sesuai tabel di atas |
| `swap-expiry` | Tiap 10 menit | Tukar jadwal `PENDING_PEER` atau `PENDING_SCHEDULER` yang `expires_at` lewat menjadi `EXPIRED`, audit `SWAP_EXPIRED`, notifikasi `SWAP_DECIDED` |
| `idempotency-cleanup` | Harian 03:00 | Menghapus `idempotency_keys` yang kedaluwarsa |
| `refresh-token-cleanup` | Harian 03:10 | Menghapus refresh token yang kedaluwarsa atau dicabut lebih dari 30 hari lalu |
| `stale-solver-recovery` | Tiap menit, di worker | Bagian 17.1 |

**Tes:** `CredentialReminderIT` memakai `Clock` tetap, memastikan tepat satu notifikasi per ambang dan penerima, dan tidak ada duplikat saat job dijalankan dua kali; `SwapExpiryIT` memastikan tukar jadwal kedaluwarsa pada waktu yang benar.

## 19. Data seed deterministik

Seed membuat demo bisa dicoba dalam satu menit dan menjadi bahan tes emas. Semua data fiktif: maskapai AeroDemo Airways, nama kru dibangkitkan dari daftar nama umum, nomor lisensi acak berformat `LIC-nnnnn`. Tidak ada data maskapai atau orang nyata. Kode IATA bandara adalah fakta publik dan boleh dipakai.

**Mekanisme.** `DemoDataSeeder` berada di `roster-persistence`, aktif pada profil `demo`. Ia berjalan saat start bila `roster.demo.seed-on-startup=true` dan database kosong, serta lewat `POST /admin/demo-data/reset`. Generator memakai `new Random(20270101)` dan `Clock` tetap, sehingga dua kali seed menghasilkan data identik. Penugasan awal dibuat lewat service penugasan, jadi lolos `RuleEngine` seperti penugasan nyata.

| Entitas | Isi seed |
| --- | --- |
| Bandara | CGK (base), SUB, DPS, KNO, UPG, BPN, JOG, PLM, PDG, dengan zona IANA masing-masing |
| Tipe pesawat | `A320` dengan komplemen `CAPTAIN` 1, `FIRST_OFFICER` 1, `PURSER` 1, `FLIGHT_ATTENDANT` 3 |
| Kru | 30 orang berbase CGK: `AD-1001` sampai `AD-1006` captain, `AD-1007` sampai `AD-1012` first officer, `AD-1013` sampai `AD-1016` purser, `AD-1017` sampai `AD-1030` pramugari/pramugara |
| Kualifikasi | Semua kru berkualifikasi `A320` sejak 2020-01-01 kecuali skenario T5 |
| Kredensial | Kokpit: `LICENSE`, `MEDICAL`, `RECURRENT_TRAINING` (36 baris). Kabin: `MEDICAL`, `SEP_TRAINING` (36 baris). Masa berlaku berakhir antara 2027-06-01 dan 2028-06-30 kecuali skenario T3 |
| Absensi | 4 cuti tahunan acak (3 sampai 5 hari) ditambah skenario T4 |
| Pengguna | `admin`, `scheduler1`, `scheduler2`, dan satu akun kru per anggota kru (33 akun) |
| Periode | `2027-01`, 1 sampai 31 Januari 2027, status `DRAFT` |
| Pairing reguler | 36 pairing: 20 pulang-hari (CGK ke satu tujuan dan kembali), 12 menginap satu malam, 4 tiga hari. Tujuan dari SUB, JOG, PLM, DPS, KNO, UPG, BPN, PDG. Berangkat antara 05:00 dan 20:00 WIB |
| Pairing skenario | 23 pairing berkode `P2701-T<nomor>-<huruf atau angka>`, bagian 19 berikut |
| Penugasan awal | Pairing reguler dengan indeks mod 5 bernilai 0, 1, atau 2 terisi penuh oleh kru non-skenario secara bergilir menurut beban terendah; sisanya kosong untuk demo penugasan manual dan solver |

Jumlah penerbangan dan penugasan pasti ditentukan generator dan diekspos sebagai konstanta di `DemoDataConstants`; tes membaca konstanta itu, bukan angka yang diketik ulang. Kru skenario hanya mendapat penugasan skenario, bukan penugasan reguler, agar skenarionya tidak terganggu.

### Skenario emas (T1 sampai T8)

Semua waktu dalam WIB. Tiap skenario menjadi satu kasus tes parametris yang memanggil `POST /assignments/validate` dan membandingkan himpunan kode pelanggaran persis.

| ID | Kru | Penyiapan | Aksi uji | Hasil yang diharapkan |
| --- | --- | --- | --- | --- |
| T1 | `AD-1003` captain | Lima pairing pulang-hari 4 sampai 8 Januari, tiap satu 5 jam 30 menit terbang, lapor 06:00, sudah ditugaskan: total 27 jam 30 menit dalam 7 hari | Tugaskan pairing `T1-6` pada 9 Januari (4 jam terbang) | `FLIGHT_TIME_7D_EXCEEDED` (ERROR), `actual` 31,5 dan `limit` 30. Sebelum aksi, validasi periode sudah memuat `LIMIT_NEARLY_REACHED` (WARNING) untuk kru ini |
| T2 | `AD-1017` pramugari | `T2-A` pada 6 Januari: bebas tugas 22:00. `T2-B` pada 7 Januari: lapor 06:15, bebas tugas 17:00. `T2-C` pada 8 Januari: lapor 02:00. `T2-A` dan `T2-C` sudah ditugaskan | Tugaskan `T2-B` | `REDUCED_REST_USED` (WARNING, istirahat 8 jam 15 menit) dan `COMPENSATORY_REST_MISSING` (ERROR, istirahat berikutnya 9 jam), jadi ditolak |
| T3 | `AD-1007` first officer | Medical berlaku sampai 20 Januari 2027. `T3-A` selesai 12 Januari, `T3-B` selesai 22 Januari | Tugaskan masing-masing | `T3-A`: `CREDENTIAL_EXPIRING_SOON` (WARNING, 8 hari). `T3-B`: `CREDENTIAL_EXPIRED` (ERROR) |
| T4 | `AD-1009` first officer | Cuti tahunan 12 sampai 14 Januari. `T4` pada 13 Januari | Tugaskan `T4` | `ABSENCE_CONFLICT` (ERROR) |
| T5 | `AD-1010` first officer | Kualifikasi `A320` berlaku mulai 10 Januari. `T5` pada 6 Januari | Tugaskan `T5` | `QUALIFICATION_MISSING` (ERROR) |
| T6 | `AD-1001` captain | `T6-A` pada 15 Januari berangkat 08:00 tiba 12:00, sudah ditugaskan. `T6-B` berangkat 10:00 tiba 14:00 | Tugaskan `T6-B` | `ASSIGNMENT_OVERLAP` (ERROR), tanpa `REST_TOO_SHORT` |
| T7 | Siapa pun | `T7` pada 18 Januari: empat leg CGK-DPS-CGK-DPS-CGK masing-masing 2 jam, berangkat 05:00 dan tiba 18:15. FDP kokpit 14 jam 45 menit, kabin 15 jam | Tugaskan kru kokpit atau kabin | `FDP_EXCEEDED` (ERROR) |
| T8 | `AD-1015` purser | Enam pairing pulang-hari 1 sampai 6 Januari (lapor 07:00, bebas tugas sekitar 15:00), sudah ditugaskan. `T8-7` pada 7 Januari dengan pola sama | Tugaskan `T8-7` | `WEEKLY_REST_MISSING` (ERROR) untuk jendela 1 sampai 8 Januari. Tanpa `T8-7`, tidak ada pelanggaran |

**Keadaan awal yang dijamin seed.** Validasi seluruh periode `2027-01` pada data seed tidak mengandung `ERROR`. `WARNING` yang ada hanyalah `LIMIT_NEARLY_REACHED` untuk `AD-1003` (T1) dan `COMPLEMENT_INCOMPLETE` untuk slot kosong. Solver pada data seed menghasilkan usulan tanpa `ERROR`, dan `T7` muncul di `stats.unfillablePairings`.

**Tes seed (`DemoDataSeederIT`):** jumlah tiap entitas sama dengan `DemoDataConstants`; seed dua kali menghasilkan ringkasan hash yang sama untuk semua tabel; keadaan awal yang dijamin di atas; tiap baris skenario T1 sampai T8; semua akun demo dapat login.

## 20. Strategi test dan skenario emas

Tes adalah bukti utama bahwa rule engine benar, jadi ia diperlakukan sebagai bagian dari produk. Rule engine ditulis tes-dulu: untuk tiap aturan, kasus batas ditulis sebelum implementasi.

| Tingkat | Alat | Cakupan | Syarat |
| --- | --- | --- | --- |
| Unit | JUnit 5, AssertJ | `roster-rules` tanpa Spring; `DutyCalculator`, tiap aturan, `MessageCatalog` | Cakupan JaCoCo minimal 90 persen baris dan 80 persen cabang, build gagal bila kurang. Seluruh unit selesai di bawah 30 detik |
| Properti | jqwik | Invarian rule engine dan solver, bagian di bawah | Seed tercatat di log agar kegagalan bisa diulang |
| Database | Testcontainers PostgreSQL | Migrasi, constraint, kueri repository, `RuleInputLoader` | `FlywayMigrationIT` bagian 8 |
| Integrasi API | `@SpringBootTest`, MockMvc, Testcontainers | Satu kelas `*IT` per kelompok endpoint bagian 13 | Tiap endpoint: jalur sukses, 401, 403, 404 objek orang lain, `VALIDATION_FAILED`, dan tiap kode galat khususnya |
| Konkurensi | Dua thread, `CountDownLatch` | `ConcurrencyIT` bagian 15 | Tepat satu pemenang tiap skenario |
| Keamanan | Spring Security Test | `SecurityIT` bagian 14 | Semua butir daftar |
| Solver | JUnit, jqwik | Bagian 17.6 | Satu worker, seed tetap |
| Arsitektur | ArchUnit | Aturan di bawah | Berjalan di `./mvnw verify` |
| Kontrak | Ekspor OpenAPI | `OpenApiContractIT` membangkitkan spesifikasi dan membandingkannya dengan `docs/api/openapi.json`; berbeda berarti gagal sampai berkas diperbarui sengaja. Setelah kontrak dibeku, CI menjalankan `oasdiff` untuk mendeteksi perubahan merusak | Tanpa perubahan merusak setelah minggu 5 |
| End-to-end | `DemoScenarioIT` | Skenario demo bagian 3 dari login sampai ekspor iCal | Lulus pada seed |

**Fixture.** `roster-rules` menerbitkan `testFixtures` berisi builder `CrewBuilder`, `PairingBuilder`, `SnapshotBuilder`, dan `TestClock` bertanggal tetap, dipakai ulang oleh modul lain. Builder menerima waktu dalam WIB agar kasus batas mudah dibaca, dan mengubahnya ke UTC.

**Kasus batas wajib per aturan.** Tiap baris menjadi minimal satu tes terpisah.

| Aturan | Kasus wajib |
| --- | --- |
| R01 | Total tepat 9 jam lolos; 9 jam 1 menit melanggar; dua jendela bertumpuk yang sama-sama melanggar digabung jadi satu; kru kabin tidak dievaluasi |
| R02 | Mode rolling: 30 jam lolos, 30 jam 1 menit melanggar; mode minggu kalender: leg Minggu 23:30 WIB dihitung di minggu itu, leg Senin 00:30 WIB di minggu berikutnya; 27 jam 1 menit memicu peringatan, tepat 27 jam tidak |
| R03 | Leg berangkat 31 Januari 23:30 WIB dihitung Januari walau tiba Februari; total lintas dua periode dijumlahkan |
| R04 | Baseline ditambahkan; baseline tahun lain diabaikan; tepat 1.050 jam lolos |
| R05 | FDP 14 jam lolos, 14 jam 1 menit melanggar; offset lapor kokpit 60 menit dan kabin 75 menit membedakan hasil untuk pairing yang sama |
| R06 | Kokpit: istirahat 9 jam lolos, 8 jam 59 menit melanggar. Kabin: 8 jam 0 menit memicu `REDUCED_REST_USED`, 7 jam 59 menit melanggar. Pasangan pairing yang tumpang tindih tidak dievaluasi |
| R07 | Istirahat berikutnya 10 jam lolos, 9 jam 59 menit melanggar; tanpa duty berikutnya tidak melanggar; istirahat tepat 9 jam bukan dikurangi |
| R08 | Selang bebas tepat 24 jam lolos, 23 jam 59 menit melanggar; jendela yang melewati data tidak dievaluasi; jendela berurutan digabung |
| R09 | `validUntil` kosong berarti berlaku; tanggal batas inklusif; leg pada tanggal pertama sebelum `validFrom` melanggar |
| R10 | Berlaku tepat sampai tanggal leg terakhir lolos; berakhir sehari sebelumnya melanggar; peringatan pada 30 hari, bukan 31 |
| R11 | Absensi berakhir 14 Januari dan leg berangkat 15 Januari 00:30 WIB lolos; berangkat 14 Januari 23:30 WIB melanggar |
| R12 | Span yang bersentuhan (akhir sama dengan awal berikutnya) tidak tumpang tindih |
| R13 | Kru tidak aktif; posisi salah; base berbeda hanya `WARNING` |
| R14 | Komplemen kurang satu menghasilkan satu peringatan; hanya dievaluasi saat `crewScope` kosong; `slotNo` terlalu besar melanggar |

**Properti jqwik**

1. **Deterministik:** `validate` pada snapshot yang daftar penugasannya diacak urutannya menghasilkan keluaran yang sama persis.
2. **Independen antar kru:** menghapus semua penugasan kru X tidak mengubah pelanggaran kru lain.
3. **Penghapusan tidak menambah pelanggaran kru yang sama,** kecuali `COMPLEMENT_INCOMPLETE` yang tidak terikat kru.
4. **Batas:** untuk durasi acak, menambah satu menit tepat di atas batas mengubah hasil dari lolos menjadi melanggar dan tidak sebaliknya.
5. **Duty:** `release > report`, dan `flightTime <= fdp` untuk semua pairing acak yang sah.
6. **Solver:** snapshot ditambah usulan tidak pernah mengandung `ERROR` (bagian 17.6).

**Aturan ArchUnit**

1. `roster-rules` tidak bergantung pada `org.springframework`, `jakarta.persistence`, atau modul lain.
2. Arah dependensi modul sesuai bagian 4.
3. Tidak ada pemanggilan `Instant.now()`, `LocalDate.now()`, atau `Clock.system*` di luar kelas konfigurasi `Clock`.
4. Controller tidak mengembalikan tipe di paket entity.
5. Tidak ada `@Autowired` pada field dan tidak ada siklus antar paket fitur.
6. Kelas di `roster-rules` tidak memakai `Random` tanpa seed yang disuntik.

**Gerbang CI:** format Spotless, semua tes, ambang cakupan, kontrak OpenAPI, dan pembangunan image Docker. Mutation testing (PIT) pada `roster-rules` dijalankan manual di milestone M6 dan hasilnya dicantumkan di README sebagai informasi, bukan gerbang.

## 21. Observabilitas, keamanan, dan konfigurasi

### 21.1 Observabilitas

- **Log.** Profil `local` menulis teks biasa; profil `demo` dan `prod` menulis JSON terstruktur lewat dukungan logging terstruktur bawaan Spring Boot. Tiap baris memuat `requestId`, `userId`, dan `role` dari MDC. Tidak ada kata sandi, token, atau nama lengkap kru di log; kru dirujuk lewat nomor pegawai.
- **Health.** `/actuator/health` dengan grup `liveness` dan `readiness`; readiness mencakup koneksi database. Pada `roster-solver`, readiness juga memeriksa bahwa pustaka native OR-Tools termuat.
- **Metrik Micrometer** (diekspos di `/actuator/prometheus`, hanya `ADMIN`):

| Metrik | Jenis | Tag |
| --- | --- | --- |
| `roster.validation.duration` | Timer | `scope` = `crew`, `period`, `swap` |
| `roster.violations` | Counter | `code`, `severity`, pada tiap respons validasi |
| `roster.assignments.created` | Counter | `source` |
| `roster.api.conflicts` | Counter | `type` = `version`, `overlap`, `duplicate` |
| `roster.solver.run.duration` | Timer | `status` |
| `roster.solver.runs` | Counter | `status` |
| `roster.jobs.executed` | Counter | `job`, `outcome` |

### 21.2 Keamanan

| Topik | Ketentuan |
| --- | --- |
| Rahasia | Hanya dari variabel lingkungan; tidak ada rahasia di repo. CI memindai commit dengan gitleaks |
| Validasi input | Bean Validation dengan batas panjang pada semua string; ukuran body maksimal 1 MB; semua parameter kueri bertipe kuat |
| SQL | Hanya JPA, Spring Data, dan kueri berparameter; tidak ada penyambungan string ke SQL |
| Pembatasan laju | Token bucket dalam memori per alamat IP: `/auth/login` 10 per menit, endpoint lain 300 per menit; terlampaui dibalas 429 `RATE_LIMITED` dengan header `Retry-After`. Pemakaian di belakang proxy membaca `X-Forwarded-For` hanya bila `roster.security.trust-forwarded-headers=true` |
| Header | `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store` pada `/auth/**`. HSTS ditangani proxy atau platform |
| Dependensi | Dependabot mingguan untuk Maven, GitHub Actions, dan Docker; pemindaian image dengan Trivy di CI, gagal pada kerentanan `CRITICAL` yang punya perbaikan |
| Data | Seluruh data fiktif. Demo publik direset tiap malam lewat job platform yang memanggil `/admin/demo-data/reset`, atau lewat restart terjadwal |
| Swagger UI | Aktif pada profil `local` dan `demo`; pada `prod` bergantung `roster.docs.enabled` (default false) |

### 21.3 Profil dan konfigurasi

| Profil | Dipakai untuk | Ciri |
| --- | --- | --- |
| `local` | Pengembangan | Database dari Docker Compose, seed aktif, Swagger aktif, log teks |
| `test` | Tes | Testcontainers, tanpa seed kecuali diminta tes, `Clock` tetap |
| `demo` | Demo publik | Seed aktif, endpoint reset aktif, Swagger aktif, log JSON, semua pengerasan `prod` |
| `prod` | Operasi nyata (di luar scope demo) | Tanpa seed dan akun bawaan, Swagger mati, log JSON |

Semua properti `roster.*` mengikuti relaxed binding Spring Boot, jadi tiap nilai di bagian 10 dan 17 bisa diganti lewat variabel lingkungan.

| Variabel lingkungan | Wajib | Keterangan |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | Ya | `local`, `demo`, atau `prod` |
| `ROSTER_DB_URL`, `ROSTER_DB_USER`, `ROSTER_DB_PASSWORD` | Ya | Koneksi PostgreSQL; kolam koneksi maksimal 10 |
| `ROSTER_JWT_SECRET` | Ya | Minimal 32 byte; aplikasi menolak mulai pada `demo` dan `prod` bila lebih pendek |
| `ROSTER_CORS_ALLOWED_ORIGINS` | Tidak | Daftar asal dipisah koma; default kosong (tanpa CORS) |
| `ROSTER_DEMO_PASSWORD` | Pada `local` dan `demo` | Kata sandi semua akun demo |
| `ROSTER_SOLVER_WORKERS` | Tidak | Menimpa `roster.solver.workers` |
| `ROSTER_CALENDAR_ZONE` | Tidak | Default `Asia/Jakarta` |

### 21.4 Target non-fungsional

| Aspek | Target pada data seed, 2 vCPU, 1 GB untuk API |
| --- | --- |
| Validasi dry-run satu penugasan | p95 di bawah 150 ms |
| `GET /me/schedule` dan `/me/limits` | p95 di bawah 200 ms |
| Validasi seluruh periode (`/violations`) | Di bawah 1,5 detik |
| Waktu mulai aplikasi | Di bawah 20 detik termasuk migrasi |
| Solver | Bagian 17.6 |
| Ketersediaan | Tidak ada target SLA; demo boleh restart |

Target diukur satu kali di milestone M6 dan hasilnya dicatat di README; tidak ada tes beban otomatis di CI.

## 22. Build, Docker, dan CI/CD

### 22.1 Build Maven

- Parent POM mengimpor BOM Spring Boot dan Testcontainers di `dependencyManagement`, mengatur `maven.compiler.release=21`, dan memakai Maven Enforcer untuk mewajibkan Java 21 atau lebih baru dan melarang dependensi dengan versi bentrok.
- **Surefire** menjalankan `*Test`; **Failsafe** menjalankan `*IT` pada fase `verify`.
- **Spotless** dengan google-java-format. `./mvnw spotless:apply` memformat; `spotless:check` berjalan di `verify`.
- **JaCoCo**: aturan `check` pada `roster-rules` (90 persen baris, 80 persen cabang) dan 70 persen baris pada modul lain.
- **Ekspor OpenAPI:** `OpenApiContractIT` menulis `docs/api/openapi.json`; CI mengunggahnya sebagai artefak.
- `./mvnw verify` dari root membangun dan menguji semua modul; Docker harus berjalan untuk Testcontainers.

### 22.2 Docker

| Berkas | Isi |
| --- | --- |
| `docker/Dockerfile.api` | Multi-stage. Tahap build memakai `eclipse-temurin:21-jdk` dan menjalankan `./mvnw -B -DskipTests -pl roster-api -am package`. Tahap jalan memakai `eclipse-temurin:21-jre`, pengguna non-root, `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75`, curl untuk `HEALTHCHECK` ke `/actuator/health/readiness` |
| `docker/Dockerfile.solver` | Sama, untuk `roster-solver`. Base berbasis glibc (bukan Alpine) karena pustaka native OR-Tools |
| `docker/compose.yaml` | Tiga layanan: `postgres` (PostgreSQL 16, volume, `pg_isready` sebagai healthcheck), `api` (port 8080, menunggu `postgres` sehat), `solver` (menunggu `postgres` sehat). Variabel lingkungan dari berkas `.env` yang tidak masuk repo; `.env.example` ada di repo |
| `docker/compose.demo.yaml` | Penimpa untuk demo: profil `demo`, kebijakan restart `unless-stopped` |

Tiga perintah untuk menjalankan lokal, yang harus berhasil di README:

```text
cp .env.example .env
docker compose -f docker/compose.yaml up -d --build
open http://localhost:8080/swagger-ui.html
```

### 22.3 GitHub Actions

| Alur kerja | Pemicu | Isi |
| --- | --- | --- |
| `ci.yml` | Pull request dan push ke `main` | Setup Java 21 Temurin dengan cache Maven; `./mvnw -B verify`; unggah laporan JaCoCo dan `openapi.json`; pindai rahasia dengan gitleaks |
| `contract.yml` | Pull request, aktif sesudah minggu 5 | Jalankan `oasdiff breaking` antara `openapi.json` di `main` dan di cabang; gagal pada perubahan merusak |
| `images.yml` | Push ke `main` dan tag `v*` | Bangun image api dan solver, pindai dengan Trivy, dorong ke GitHub Container Registry |
| `release.yml` | Tag `v*` | Buat GitHub Release dengan `openapi.json` dan koleksi Postman terlampir |

`main` dilindungi: harus lewat `ci.yml` dan satu PR per milestone. Versi mengikuti SemVer: `v0.1.0` setelah M1 dan seterusnya, `v1.0.0` di akhir M6.

### 22.4 Penerapan demo

Pilih satu tempat yang menjalankan kontainer Docker dan menyediakan PostgreSQL 16 dengan ekstensi `btree_gist` (umumnya tersedia di PostgreSQL terkelola; periksa sebelum memilih). Batas gratis tiap penyedia berubah-ubah, jadi dicek saat memilih, bukan diasumsikan di dokumen ini. Kebutuhan minimal: API dan worker bersama paling sedikit 1 GB RAM, dengan worker dibatasi `-Xmx512m`.

Daftar periksa penerapan: variabel lingkungan bagian 21.3 terisi; profil `demo`; aplikasi memulai migrasi dan seed sendiri; HTTPS dari platform; `/actuator/health` hijau; Swagger UI terbuka dan login `scheduler1` berhasil; reset malam terjadwal.

### 22.5 README

README wajib memuat, berurutan: apa dan mengapa (tiga kalimat); skenario demo dengan tangkapan layar Swagger; diagram arsitektur; menjalankan lokal dalam tiga perintah; aturan yang diterapkan beserta sumbernya dan **catatan bahwa angka belum diverifikasi pilot** sampai itu terjadi; ringkasan API dan tautan ke Swagger demo; cara menjalankan tes; keputusan arsitektur dan tautan ADR; hasil ukur target non-fungsional; batasan (data fiktif, bukan alat operasional, aturan disederhanakan); dan pembagian fase dengan kontrak API yang menjadi dasar frontend.

## 23. Milestone dan prompt siap pakai untuk Claude Code

Tujuh milestone, urut, dipetakan ke enam minggu fase 1 (mulai 21 Desember 2026, selesai 31 Januari 2027). Tiap milestone berakhir dengan merge ke `main`, tag, dan pemeriksaan manusia sebelum yang berikutnya dimulai. Kriteria selesai tiap milestone ada di bagian 24.

| Milestone | Minggu | Isi | Fitur | Bagian PRD |
| --- | --- | --- | --- | --- |
| M0 Fondasi | 1 | Repo, build, Docker, CI, tes arsitektur | - | 2, 4, 5, 20, 21, 22 |
| M1 Skema, auth, data master | 1 | Migrasi V1 sampai V4, login, pengguna, referensi, kru | F1, F4 | 7, 8, 12, 13.1 sampai 13.3, 14 |
| M2 Pairing dan penugasan manual | 2 | Migrasi V5 sampai V10, periode, penerbangan, pairing, penugasan, audit, kunci | F2, F3 (tanpa aturan), F6 | 7.4, 7.5, 13.4, 13.5, 15 |
| M3 Rule engine dan validasi | 3 | `roster-rules`, validasi di API, skenario emas, seed | F3 | 6, 9, 10, 11, 19, 20 |
| M4 Jadwal, audit, penerbitan | 4 | Jadwal dan batas jam kru, penerbitan periode, perubahan sesudah terbit | F5, F6 | 13.6, 13.7, 16 |
| M5 Solver, tukar jadwal, cuti | 5 | Worker solver, cuti, tukar jadwal, notifikasi, **kontrak API dibekukan** | F7, F8 | 13.8 sampai 13.11, 17 |
| M6 Rilis | 6 | Pengingat, iCal, laporan, ukur kinerja, deploy, README, Postman | F9, F10, F11 | 18, 21, 22 |

**Pembuka umum.** Tempel ini di awal setiap prompt milestone.

```text
Kamu membangun Crew Roster Manager mengikuti docs/PRD.md. Baca CLAUDE.md dulu.
Mulai dengan plan mode: baca bagian PRD yang disebut di bawah, tulis rencana
langkah demi langkah beserta tes yang akan kamu tulis, lalu tunggu persetujuan.
Kerjakan satu milestone di satu branch bernama milestone/<kode>. Tulis tes
bersamaan dengan kode. Bila spesifikasi diam atau dua bagian bertentangan,
berhenti dan tanya. Di akhir, jalankan ./mvnw verify dan buat laporan sesuai
format di CLAUDE.md.
```

### M0 Fondasi

```text
Milestone M0 - Fondasi. Baca PRD bagian 2, 4, 5, 20, 21, 22.

Buat:
1. Repo dengan parent POM dan empat modul kosong: roster-rules, roster-persistence,
   roster-api, roster-solver. Maven Wrapper. Pilih versi Java dan Spring Boot sesuai
   bagian 4 dan catat di docs/adr/0001-versions.md beserta hasil pemeriksaan kecocokan
   springdoc, Testcontainers, jqwik, dan Flyway.
2. Plugin: Enforcer, Spotless, JaCoCo (aturan cakupan bagian 22.1), Surefire, Failsafe.
3. Tes ArchUnit: arah dependensi modul, roster-rules bebas Spring dan JPA, larangan
   Instant.now dan Clock.system di luar kelas konfigurasi Clock.
4. roster-api: aplikasi Spring Boot dengan /actuator/health dan profil local, test,
   demo, prod. Satu tes integrasi yang menyalakan konteks dengan Testcontainers PostgreSQL.
5. docker/Dockerfile.api, docker/Dockerfile.solver, docker/compose.yaml, .env.example.
   roster-solver baru berupa aplikasi kosong yang bisa start.
6. .github/workflows/ci.yml, dependabot.yml, README kerangka.
7. Salin templat CLAUDE.md dari PRD bagian 2.

Jangan membuat tabel, endpoint bisnis, atau logika roster.
Selesai bila baris M0 di PRD bagian 24 terpenuhi.
```

### M1 Skema, auth, data master

```text
Milestone M1 - Skema, auth, data master. Baca PRD bagian 7, 8, 12, 13.1-13.3, 14.

Buat:
1. Migrasi V1 sampai V4 persis sesuai bagian 7 dan 8 (termasuk crew_hour_baselines).
   Entity JPA dengan @Version, repository, dan FlywayMigrationIT untuk bagian yang ada.
2. Infrastruktur API bagian 12: format galat dan semua kode galat yang sudah relevan,
   paging, ETag dan If-Match, X-Request-Id, CORS, springdoc dengan tag per kelompok.
3. Autentikasi bagian 14: login, refresh dengan rotasi, logout, me, penguncian akun,
   pembatasan laju, JWT.
4. Endpoint 13.1 (users), 13.2 (referensi), 13.3 (kru, kualifikasi, kredensial, absensi).
5. DemoDataSeeder tahap pertama: bandara, tipe pesawat, kru, kualifikasi, kredensial,
   absensi, akun (bagian 19, tanpa pairing).
6. SecurityIT untuk butir yang sudah berlaku dan satu kelas *IT per kelompok endpoint.

Jangan membuat periode, penerbangan, pairing, atau penugasan.
Selesai bila baris M1 di PRD bagian 24 terpenuhi.
```

### M2 Pairing dan penugasan manual

```text
Milestone M2 - Pairing dan penugasan manual. Baca PRD bagian 7.4-7.7, 8, 13.4, 13.5, 15.

Buat:
1. Migrasi V5 sampai V10 sesuai bagian 8, termasuk exclusion constraint dan trigger audit.
   Tabel solver, tukar jadwal, dan notifikasi dibuat sekarang tetapi belum dipakai.
2. Endpoint periode (tanpa publish, reopen, archive, summary, violations), penerbangan,
   pairing dengan validasi aturan 7.4 dan PAIRING_INVALID, serta candidates dengan
   hasil dry-run sementara (semua eligible=true).
3. Penugasan: alur POST /assignments bagian 13.5 dengan pemeriksaan posisi dan slot saja.
   Antarmuka RuleValidationPort dengan implementasi sementara yang mengembalikan daftar
   kosong; M3 menggantinya dengan RuleEngine.
4. AuditService dan semua action yang berlaku di M2; endpoint audit-events.
5. Konkurensi bagian 15.1: kunci per kru, kunci periode, terjemahan galat constraint,
   Idempotency-Key bagian 15.3.
6. Seed tahap kedua: 36 pairing reguler dan 23 pairing skenario (tanpa penugasan awal).
7. ConcurrencyIT untuk skenario yang tidak bergantung pada aturan jam.

Jangan menulis aturan jam terbang, FDP, atau istirahat.
Selesai bila baris M2 di PRD bagian 24 terpenuhi.
```

### M3 Rule engine dan validasi

```text
Milestone M3 - Rule engine dan validasi. Baca PRD bagian 6, 9, 10, 11, 19, 20.

Buat (tes dulu untuk tiap aturan):
1. roster-rules: tipe bagian 9, DutyCalculator, R01 sampai R14, RulesConfig,
   MessageCatalog dan messages_id.properties untuk semua kode di bagian 11.
2. Nilai batas hanya dari konfigurasi bagian 10. Jangan mengubah angka.
3. Kasus batas wajib bagian 20, properti jqwik, MessageCatalogTest, ambang cakupan.
4. RuleInputLoader di roster-persistence dan RulesConfig dari properti roster.*.
5. Ganti RuleValidationPort dengan RuleEngine pada: POST /assignments, /assignments/validate,
   PUT dan DELETE penugasan, /pairings/{id}/candidates, dan perubahan leg pairing.
6. GET /roster-periods/{id}/violations.
7. Seed tahap ketiga: penugasan awal reguler dan penugasan skenario T1 sampai T8,
   DemoDataConstants, DemoDataSeederIT, dan satu tes parametris untuk tiap baris T1 sampai T8.

Bila angka di bagian 10 tampak janggal, catat di laporan; jangan mengoreksinya sendiri.
Selesai bila baris M3 di PRD bagian 24 terpenuhi.
```

### M4 Jadwal, audit, penerbitan

```text
Milestone M4 - Jadwal, audit, penerbitan. Baca PRD bagian 13.4, 13.6, 13.7, 15, 16.

Buat:
1. /me/schedule, /me/limits, /crew-members/{id}/schedule dan /limits (bagian 13.6).
2. /roster-periods/{id}/summary, publish, reopen, archive dengan aturan penerbitan
   bagian 10, transisi status bagian 16, dan Idempotency-Key pada publish.
3. Perubahan penugasan pada periode PUBLISHED dengan changeReason, audit, dan
   notifikasi ASSIGNMENT_CHANGED; notifikasi ROSTER_PUBLISHED.
4. PUT /flights/{id} dengan perhitungan ulang span pairing dan penugasan dalam transaksi.
5. Endpoint notifikasi bagian 13.11.
6. Tes: tiap transisi status sah dan tidak sah, penerbitan ditolak karena ERROR,
   kru hanya melihat periode PUBLISHED dan data miliknya, ConcurrencyIT untuk penerbitan.

Jangan membuat solver, cuti, atau tukar jadwal.
Selesai bila baris M4 di PRD bagian 24 terpenuhi.
```

### M5 Solver, tukar jadwal, cuti, kontrak beku

```text
Milestone M5 - Solver, tukar jadwal, cuti. Baca PRD bagian 13.8-13.10, 17, 18.2, 18.3, 22.3.

Buat:
1. roster-solver sesuai bagian 17: antrean SKIP LOCKED, heartbeat, pembatalan,
   pemulihan, model CP-SAT, pemeriksaan ulang dengan RuleEngine, semua tes 17.6.
2. Endpoint solver bagian 13.10 dan penerimaan usulan.
3. Cuti bagian 13.8 dan tukar jadwal bagian 13.9, termasuk SET CONSTRAINTS DEFERRED
   pada persetujuan, job swap-expiry, dan notifikasi terkait.
4. Bekukan kontrak: ekspor docs/api/openapi.json, aktifkan contract.yml, lengkapi
   deskripsi dan contoh pada semua operasi OpenAPI, buat koleksi Postman awal dan
   berkas .http di folder http/.
5. Tulis docs/api/CONTRACT.md: daftar endpoint, kode galat, dan aturan perubahan
   setelah beku. Ini dokumen yang dipakai fase 2.

Selesai bila baris M5 di PRD bagian 24 terpenuhi.
```

### M6 Rilis

```text
Milestone M6 - Rilis. Baca PRD bagian 18, 21, 22, 24, 25.

Buat:
1. credential-reminders dan CredentialReminderIT; iCal bagian 18.1 dengan IcalExportIT;
   GET /reports/workload.
2. Metrik dan pengerasan bagian 21: metrik Micrometer, pembatasan laju lengkap, header,
   Trivy dan gitleaks di CI.
3. Ukur target bagian 21.4 pada data seed dan catat hasilnya di README.
4. DemoScenarioIT end-to-end sesuai skenario demo bagian 3.
5. images.yml dan release.yml; deploy demo publik sesuai 22.4 beserta reset malam.
6. README lengkap sesuai 22.5, koleksi Postman akhir, skrip video demo di docs/demo.md.
7. Jalankan PIT pada roster-rules dan catat skornya di README.
8. Daftar periksa rilis bagian 24; tag v1.0.0.

Jangan menambah fitur baru. Perbaiki hanya yang ditemukan oleh daftar periksa.
```

## 24. Definition of done dan checklist rilis

Sebuah milestone dianggap selesai hanya bila semua kriterianya terpenuhi dan dapat dibuktikan dengan perintah atau tes, bukan dengan pernyataan agent. Pemeriksaan dilakukan manusia sebelum merge.

| Milestone | Kriteria selesai |
| --- | --- |
| M0 | `./mvnw verify` hijau di lokal dan di CI. Tiga aturan ArchUnit lulus. `docker compose up` membuat `postgres` sehat dan `/actuator/health` pada API bernilai UP. `docs/adr/0001-versions.md` memuat versi terpilih dan hasil pemeriksaan kecocokan. Proteksi cabang `main` aktif |
| M1 | Migrasi V1 sampai V4 ada dan `FlywayMigrationIT` hijau. Alur login, `me`, refresh, dan logout berfungsi di Swagger UI. Setiap endpoint bagian 13.1 sampai 13.3 punya tes untuk sukses, 401, 403, 404 objek orang lain, dan `VALIDATION_FAILED`. `SecurityIT` lulus untuk butir yang berlaku. Seed tahap 1 menghasilkan 30 kru dan 33 akun yang bisa login. Tag `v0.1.0` |
| M2 | Migrasi V5 sampai V10 ada. Tes membuktikan exclusion constraint menolak penugasan dan absensi tumpang tindih serta trigger audit menolak `UPDATE`. Tiap aturan 7.4 punya tes `PAIRING_INVALID`. `ConcurrencyIT` lulus untuk tiga skenario non-jam. Tiap endpoint tulis menghasilkan tepat satu baris audit. Tes idempotensi: ulang, kunci dipakai ulang, dan permintaan kembar bersamaan. Seed menghasilkan 59 pairing. Tag `v0.2.0` |
| M3 | `roster-rules` memenuhi cakupan 90 persen baris dan 80 persen cabang. Semua kasus batas bagian 20 ada. Properti jqwik 1 sampai 5 lulus. `MessageCatalogTest` lulus. T1 sampai T8 lulus dengan himpunan kode pelanggaran persis. Keadaan awal seed sesuai jaminan bagian 19. p95 validasi dry-run di bawah 150 ms pada seed. `ConcurrencyIT` untuk jam bulanan lulus. Tag `v0.3.0` |
| M4 | Seluruh transisi status bagian 16 punya tes sah dan tidak sah. Penerbitan ditolak bila ada `ERROR`. Kru hanya melihat periode `PUBLISHED` dan data miliknya. Angka `/limits` sama dengan jumlah yang dihitung engine pada tes pembanding. Perubahan sesudah terbit wajib `changeReason` dan memicu notifikasi. Tag `v0.4.0` |
| M5 | Semua tes 17.6 lulus. Alur cuti dan tukar jadwal lengkap termasuk kedaluwarsa dan penukaran dua pairing berimpit. `docs/api/openapi.json` dan `docs/api/CONTRACT.md` ada, `contract.yml` aktif, koleksi Postman awal ada. Tag `v0.5.0` dan kontrak dinyatakan beku |
| M6 | Seluruh daftar periksa rilis di bawah. Tag `v1.0.0` |

### Daftar periksa rilis v1.0.0

**Fungsi**

- [ ] Skenario demo bagian 3 berjalan dari awal sampai akhir pada instans publik, dibuktikan oleh `DemoScenarioIT` dan satu kali jalan manual.
- [ ] Semua akun demo bisa login; langkah mereproduksi T1 sampai T8 di Swagger UI tertulis di `docs/demo.md`.
- [ ] Setiap endpoint di bagian 13 muncul di Swagger UI dengan ringkasan, contoh, dan kode galat.

**Kualitas**

- [ ] CI hijau di `main`; cakupan memenuhi ambang; skor PIT tercatat di README.
- [ ] Tidak ada `TODO` atau `FIXME` tanpa nomor issue.
- [ ] Trivy dan gitleaks bersih; Dependabot aktif.
- [ ] Target bagian 21.4 diukur dan hasilnya tercatat.

**Dokumentasi**

- [ ] README sesuai bagian 22.5, termasuk diagram arsitektur dan tangkapan layar Swagger.
- [ ] `docs/api/CONTRACT.md`, ADR, koleksi Postman, `docs/demo.md`, dan PRD final ada di repo.
- [ ] Berkas `LICENSE` dan pernyataan: data fiktif, bukan alat operasional maskapai, aturan disederhanakan.

**Domain**

- [ ] Angka bagian 10 sudah ditinjau pilot, atau README menyatakan terang-terangan bahwa belum.
- [ ] Sumber regulasi dikutip dengan tanggal akses; kutipan pasal diverifikasi terhadap teks resmi (bagian 25).
- [ ] Nama pilot tidak disebut di repo atau README tanpa izin tertulis mereka.

**Penerapan**

- [ ] URL publik hidup, `/actuator/health` hijau, HTTPS aktif.
- [ ] Reset data malam terjadwal.
- [ ] CORS diatur untuk asal frontend fase 2.

### Serah terima ke fase 2

Frontend hanya memakai kontrak yang dibekukan. Layar yang direncanakan dan endpoint yang dipakainya:

| Layar fase 2 | Prioritas | Endpoint |
| --- | --- | --- |
| Login | P0 | `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/me` |
| Kalender roster scheduler dengan penanda pelanggaran | P0 | `/roster-periods/{id}`, `/pairings`, `/assignments`, `/roster-periods/{id}/violations`, `/assignments/validate`, `/pairings/{id}/candidates`, `/audit-events` |
| Jadwal pribadi kru dengan sisa batas jam | P0 | `/me/schedule`, `/me/limits`, `/notifications` |
| Permintaan tukar jadwal dan cuti | P1 | `/swap-requests`, `/leave-requests` |
| Tombol auto-suggest | P1 | `/roster-periods/{id}/solver-runs`, `/solver-runs/{id}`, `/solver-runs/{id}/suggestions`, `/solver-runs/{id}/accept` |
| Ekspor kalender dan laporan beban kerja | P2 | `/me/schedule.ics`, `/reports/workload` |

## 25. Asumsi, risiko, dan hal yang harus diverifikasi

### 25.1 Hal yang wajib diverifikasi manusia

| # | Hal | Mengapa | Kapan dan oleh siapa |
| --- | --- | --- | --- |
| V1 | Angka batas pada bagian 10 (jam terbang per 24 jam, 7 hari, bulan, tahun; FDP; istirahat minimum; offset lapor) | Diambil dari sumber sekunder yang merujuk CASR 121 dan ICAO. Teks resmi tidak bisa dibaca saat dokumen ini disusun (berkas PDF resmi diblokir), jadi angka **belum dicocokkan dengan pasal aslinya** | Sebelum M3 dimulai: cocokkan dengan teks resmi. Sebelum minggu 5: minta tinjauan pilot (dengan izin mereka) |
| V2 | Definisi jendela 7 hari: 7 hari berjalan atau minggu kalender | Sumber berbeda; sistem mendukung keduanya lewat konfigurasi R02 | Saat V1 |
| V3 | Angka kru kabin (istirahat 8 jam, istirahat berkurang, kompensasi 10 jam) | Aturan kabin kurang terdokumentasi di sumber yang dibaca | Saat V1, jika perlu lewat pramugari atau purser yang dikenal |
| V4 | Perubahan regulasi setelah dokumen ini ditulis | CASR dan peraturan turunannya bisa diamandemen | Cek sekali sebelum rilis; catat tanggal akses di README |
| V5 | Kecocokan versi Spring Boot, springdoc, Testcontainers, jqwik, Flyway, dan ortools-java | Versi terbaru tidak selalu kompatibel satu sama lain | Agent di M0, hasil dicatat di ADR 0001 |
| V6 | Dukungan `btree_gist` di PostgreSQL pada tempat penerapan demo | Exclusion constraint bergantung padanya | Sebelum memilih tempat penerapan (22.4) |

Bila angka berubah setelah verifikasi, yang diubah hanya `application.yml` dan data uji batas di bagian 20; kode tidak boleh berubah. Itulah alasan semua batas dibaca dari konfigurasi.

### 25.2 Penyederhanaan yang disengaja

- Jam terbang dihitung dari **blok terjadwal** (keberangkatan sampai kedatangan terjadwal), bukan jam aktual. Ini cukup untuk perencanaan, tidak untuk pencatatan kepatuhan.
- Tidak ada kru tambahan (augmented crew), tugas terbelah (split duty), perpanjangan FDP, aklimatisasi, atau perhitungan malam hari (WOCL).
- FDP dihitung dari waktu lapor sampai waktu lepas yang tetap per jenis kru, tanpa tabel FDP bertingkat menurut jam mulai dan jumlah sektor.
- Satu maskapai fiktif dan satu zona kalender (`Asia/Jakarta`). Tidak ada multi-tenant.
- R08 (24 jam bebas dalam 7 hari kalender) di solver diperkirakan dengan batas maksimal enam tanggal tugas per jendela 7 hari; hasilnya tetap diperiksa ulang oleh engine, jadi pendekatan ini hanya bisa membuat usulan lebih ketat, tidak lebih longgar.
- Hanya satu pairing per hari tugas pada data seed, tetapi model data tidak melarang beberapa pairing sehari selama tidak tumpang tindih.
- Notifikasi hanya di dalam aplikasi; tidak ada email, push, atau WhatsApp.
- Tidak ada integrasi dengan sistem maskapai nyata, data penerbangan nyata, atau data kru nyata.
- Oracle tidak dipakai; seluruh SQL ditulis untuk PostgreSQL.

### 25.3 Risiko proyek

| Risiko | Dampak | Tindakan |
| --- | --- | --- |
| Rule engine memakan waktu lebih dari satu minggu | Seluruh jadwal mundur | Batas waktu M3 satu minggu; R12 sampai R14 yang paling sederhana dikerjakan lebih dulu; kasus batas diurutkan menurut kepentingan; bila perlu geser F7 menurut urutan pemotongan |
| Solver CP-SAT sulit disetel atau pustaka native bermasalah | F7 gagal | Dua jalur mundur: pakai heuristik greedy dengan pemeriksaan ulang engine, atau keluarkan F7 dari rilis dan tulis di README sebagai pekerjaan lanjutan |
| Model solver menghasilkan usulan yang ditolak engine terlalu sering | Hasil tampak buruk | Pelanggaran yang dijatuhkan dilaporkan di hasil; target minimal bagian 17.6 diperiksa tes |
| Scope merayap | Rilis 31 Januari terlewat | Urutan pemotongan bagian 3 dan aturan “jangan menambah fitur” di prompt M6 |
| Agent menyimpang dari spesifikasi atau mengarang aturan | Perilaku salah yang terlihat benar | Rencana disetujui dulu; tes ditulis bersama kode; laporan milestone memeriksa kriteria bagian 24; ArchUnit dan CI sebagai pagar |
| Tes konkurensi tidak stabil | CI merah acak | Tes memakai barrier dan jumlah thread tetap, tidak `sleep`; hasil diulang lima kali sebelum merge |
| Waktu pengerjaan kurang dari 30 jam per minggu | Terlambat | Backend 31 Januari tetap bisa dilampirkan pada lamaran meski frontend belum ada; frontend diprioritaskan P0 saja (bagian 24) |
| Penyebutan pilot atau maskapai tanpa izin | Masalah etika dan hukum | Semua data fiktif; nama pilot dan maskapai tidak muncul di repo tanpa izin tertulis |

### 25.4 Pertanyaan terbuka (jawab sambil jalan, jangan menghalangi M0)

- Tempat penerapan demo publik yang dipilih (22.4).
- Perlu video demo atau cukup Swagger dan README?
- Apakah repo publik sejak awal atau baru dibuka setelah M6?
- Apakah kata sandi akun demo boleh diumumkan di README (disarankan ya, karena semua data fiktif)?

### 25.5 Sumber regulasi yang dirujuk

Rujukan awal yang dipakai penulis dokumen ini: CASR Part 121 (Direktorat Jenderal Perhubungan Udara, Kementerian Perhubungan) tentang batas waktu terbang, tugas, dan istirahat, serta ICAO Annex 6 dan Doc 9966 (Manual Fatigue Risk Management Systems). Tautan dan tanggal akses dicatat saat V1 dikerjakan. Sampai itu selesai, semua angka diperlakukan sebagai asumsi kerja.
