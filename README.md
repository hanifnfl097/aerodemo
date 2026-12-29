# Crew Roster Manager

Crew Roster Manager adalah backend REST API untuk menyusun, memvalidasi, dan menerbitkan roster bulanan pilot dan awak kabin maskapai fiktif **AeroDemo Airways**. Menyusun roster kru berarti mematuhi banyak batas jam terbang, jam tugas, dan istirahat sekaligus, dan pelanggaran yang tidak bisa dijelaskan sulit diperbaiki. Karena itu nilai utamanya ada di rule engine: setiap pelanggaran dijelaskan dalam satu kalimat yang menyebut aturan, angka batas, dan kru yang terlibat. Solver CP-SAT lalu mengusulkan kru untuk kursi yang masih kosong.

> Data seluruhnya fiktif. Ini demo portofolio, **bukan alat operasional maskapai**, dan angka aturannya **belum diverifikasi pilot maupun dicocokkan dengan teks regulasi resmi** (lihat [Aturan](#aturan-yang-diterapkan)).

- **Demo publik:** dijalankan sesuai permintaan dari mesin pemilik lewat Cloudflare Tunnel, jadi alamatnya berganti setiap kali dinyalakan. Hubungi pemilik repo untuk tautannya.
  - Swagger UI ada di `/swagger-ui.html`; kata sandi semua akun demo: `AeroDemo-Publik-2027`.
  - Untuk menjalankannya sendiri dengan Docker, ikuti [docs/deploy.md](docs/deploy.md); cukup satu perintah compose.
- **Kontrak API v1 (beku, hanya bertambah):** [docs/api/openapi.json](docs/api/openapi.json) dan [docs/api/CONTRACT.md](docs/api/CONTRACT.md). Perubahan per versi ada di [CHANGELOG.md](CHANGELOG.md).
- **Spesifikasi:** [docs/PRD.md](docs/PRD.md). **Panduan demo:** [docs/demo.md](docs/demo.md).

## Skenario demo

![Swagger UI Crew Roster Manager](docs/images/swagger-ui.png)

Alur di Swagger UI (langkah lengkap dan skenario T1 sampai T8 di [docs/demo.md](docs/demo.md)):

1. `scheduler1` login, lalu membuka periode `2027-01` beserta ringkasannya.
2. Ia menugaskan kru ke pairing. Dry-run AD-1003 ke `P2701-T1-6` ditolak dengan penjelasan: _jam terbang 7 hari 31,5 jam melewati batas 30 jam_ (`FLIGHT_TIME_7D_EXCEEDED`).
3. Ia memperbaikinya dengan kandidat yang layak dari `GET /pairings/{id}/candidates`.
4. Ia meminta usulan solver. Solver mengisi semua kursi kecuali enam kursi `P2701-T7-1`, yang FDP-nya melampaui batas untuk siapa pun. Scheduler menerima usulan, menghapus T7, lalu menerbitkan periode.
5. Kru `ad-1003` login dan melihat jadwal (`/me/schedule`, juga sebagai `.ics`), termasuk rekan sepenerbangan di tiap pairing (sejak v1.3.0), serta sisa batas jamnya (`/me/limits`).

`DemoScenarioIT` menjalankan alur yang sama lewat HTTP di setiap build.

## Arsitektur

```mermaid
flowchart LR
  client["Swagger UI / Postman<br/>frontend fase 2"] -->|HTTPS, JWT| api
  subgraph api["roster-api (Spring Boot, 8080)"]
    ctrl["Controller tipis"] --> svc["Service: penugasan, periode,<br/>cuti, tukar, laporan, iCal"]
    svc --> port["RuleValidationPort"]
  end
  subgraph worker["roster-solver (worker, 8081 internal)"]
    poll["SolverWorker: klaim run"] --> cpsat["CP-SAT (OR-Tools)"]
  end
  port --> rules["roster-rules<br/>rule engine Java murni"]
  cpsat --> rules
  svc --> persist["roster-persistence<br/>JPA, Flyway, pemuat input"]
  poll --> persist
  persist --> db[("PostgreSQL 16<br/>btree_gist")]
  api -. "solver_runs (antrean)" .-> db
  worker -. "usulan" .-> db
```

| Modul | Isi | Bergantung pada |
| --- | --- | --- |
| `roster-rules` | Rule engine Java murni: tanpa Spring, JPA, atau jam sistem (`Clock` disuntik) | - |
| `roster-persistence` | Entity JPA, repository, migrasi Flyway, pemuat input aturan, seed demo | `roster-rules` |
| `roster-api` | Aplikasi Spring Boot REST (port 8080) | `roster-persistence` |
| `roster-solver` | Worker usulan roster (OR-Tools CP-SAT); HTTP hanya untuk actuator | `roster-persistence` |

API dan worker hanya berbagi database. API menaruh run di tabel `solver_runs`, worker mengklaimnya dengan `FOR UPDATE SKIP LOCKED`, lalu menulis usulan yang sudah diperiksa ulang oleh rule engine yang sama. Arah dependensi dan larangan membaca jam sistem dijaga tes ArchUnit.

## Menjalankan lokal

Butuh Docker. Dari root repo:

```text
cp .env.example .env
docker compose -f docker/compose.yaml up -d --build
open http://localhost:8080/swagger-ui.html
```

Di Windows, pakai `start` atau buka URL-nya di browser sebagai ganti `open`. Profil `local` mengisi data demo saat database masih kosong. Semua akun memakai kata sandi `ROSTER_DEMO_PASSWORD` dari `.env`. Kesehatan aplikasi dapat dicek di `http://localhost:8080/actuator/health`.

PostgreSQL compose dipublikasikan ke host di port **5433**, agar tidak bentrok dengan PostgreSQL yang terpasang native. Untuk menjalankan API langsung dari IDE atau Maven:

```text
docker compose -f docker/compose.yaml up -d postgres
./mvnw -pl roster-api spring-boot:run -Dspring-boot.run.profiles=local
```

Penerapan demo publik: [docs/deploy.md](docs/deploy.md).

## Aturan yang diterapkan

Aturan R01 sampai R14 mengikuti CASR Part 121 dan kerangka ICAO Annex 6 Part I. Rule engine ada di modul `roster-rules` (Java murni); setiap pelanggaran dijelaskan dalam bahasa Indonesia dari `messages_id.properties` modul itu.

> **Peringatan:** angka batas aturan diambil dari sumber sekunder yang merujuk CASR Part 121 dan ICAO Annex 6. Angka-angka itu **belum dicocokkan dengan teks regulasi resmi dan belum ditinjau pilot** (PRD 25.1 V1 sampai V4 masih terbuka), sehingga tanggal akses sumber resmi belum bisa dicatat. Sampai verifikasi itu selesai, semua angka adalah asumsi kerja. Semuanya hidup di konfigurasi `roster.rules.*` (PRD bagian 10), sehingga bisa dikoreksi tanpa mengubah kode.

| Aturan | Kode | Berlaku untuk | Nilai bawaan | Konfigurasi | Rujukan |
| --- | --- | --- | --- | --- | --- |
| R01 | `FLIGHT_TIME_24H_EXCEEDED` | Kokpit | 9 jam terbang per 24 jam bergulir | `flight-time.max-24h` | CASR 121.481(a) |
| R02 | `FLIGHT_TIME_7D_EXCEEDED` | Kokpit | 30 jam per 7 hari bergulir (atau minggu kalender) | `flight-time.max-7d`, `week-mode` | CASR 121.481(b) |
| R03 | `FLIGHT_TIME_MONTH_EXCEEDED` | Kokpit | 110 jam per bulan kalender | `flight-time.max-calendar-month` | CASR 121.481(b) |
| R04 | `FLIGHT_TIME_YEAR_EXCEEDED` | Kokpit | 1.050 jam per tahun kalender, termasuk jam awal tahun | `flight-time.max-calendar-year` | CASR 121.481(b) |
| R05 | `FDP_EXCEEDED` | Semua | 14 jam per duty, dari lapor sampai bebas tugas | `fdp.max` | CASR 121.472(a), 121.467(b) |
| R06 | `REST_TOO_SHORT` | Semua | Kokpit 9 jam, kabin 8 jam | `rest.min-cockpit`, `rest.min-cabin` | CASR 121 Subpart Q |
| R07 | `REDUCED_REST_USED`, `COMPENSATORY_REST_MISSING` | Kabin | Istirahat 8 sampai kurang dari 9 jam wajib disusul istirahat 10 jam | `rest.standard-cabin`, `rest.compensatory-cabin` | CASR 121 Subpart Q |
| R08 | `WEEKLY_REST_MISSING` | Semua | 24 jam bebas tugas berturut-turut dalam tiap 7 hari kalender | `weekly-free.*` | CASR 121.471(a), 121.467(b)(13) |
| R09 | `QUALIFICATION_MISSING` | Semua | Type rating berlaku pada tanggal tiap leg | - | Kebijakan operasional demo |
| R10 | `CREDENTIAL_EXPIRED`, `CREDENTIAL_EXPIRING_SOON` | Semua | Kredensial wajib berlaku sepanjang pairing; peringatan 30 hari | `credentials.*` | Kebijakan operasional demo |
| R11 | `ABSENCE_CONFLICT` | Semua | Tidak ada tugas pada hari absensi | - | Kebijakan operasional demo |
| R12 | `ASSIGNMENT_OVERLAP` | Semua | Tidak ada dua pairing yang waktunya berimpit | - | Kebijakan operasional demo |
| R13 | `CREW_INACTIVE`, `POSITION_MISMATCH`, `BASE_MISMATCH` | Semua | Kru aktif, posisi sesuai, base sama dengan pairing | - | Kebijakan operasional demo |
| R14 | `COMPLEMENT_INCOMPLETE`, `SLOT_OUT_OF_RANGE` | Per pairing | Slot sesuai komplemen tipe pesawat | `publish.require-full-complement` | Kebijakan operasional demo |

Lapor duty: kokpit 60 menit dan kabin 75 menit sebelum berangkat; bebas tugas 30 menit sesudah tiba (`roster.duty.*`). Jeda minimum antar duty dalam satu pairing (`roster.pairing.min-layover-gap`) 10 jam 30 menit, cukup untuk istirahat kokpit 9 jam; API menolak start bila nilai ini lebih kecil dari istirahat minimum ditambah waktu lapor dan bebas tugas (ADR 0002 butir 39). `LIMIT_NEARLY_REACHED` (WARNING) muncul untuk R02 sampai R04 bila total melewati 90 persen batas (`warn-threshold-percent`). Batas bulan dan tahun kalender dihitung dalam zona `roster.calendar-zone` (Asia/Jakarta).

## API

Semua jalur diawali `/api/v1`. Kontrak lengkap ada di [docs/api/openapi.json](docs/api/openapi.json) dan di Swagger UI (`/swagger-ui.html`, aktif pada profil `local` dan `demo`). Ringkasan untuk fase 2, termasuk aturan perubahan sesudah beku, ada di [docs/api/CONTRACT.md](docs/api/CONTRACT.md). Peran tiap operasi juga tercantum di ekstensi OpenAPI `x-roles`. Koleksi Postman ada di [postman/](postman/), dan berkas JetBrains HTTP Client ada di [http/](http/). Langkah mencoba di Swagger UI ada di [docs/demo.md](docs/demo.md).

| Tag | Endpoint | Peran |
| --- | --- | --- |
| `auth` | `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /auth/me` | Publik (login, refresh), semua pengguna |
| `users` | `GET, POST /users`, `GET, PATCH /users/{id}` | ADMIN |
| `reference` | `/airports`, `/aircraft-types`, `PUT /aircraft-types/{id}/complements` | Baca: semua. Ubah: ADMIN |
| `crew` | `/crew-members`, beserta `/qualifications`, `/credentials`, `/absences` | ADMIN ubah, SCHEDULER baca, CREW hanya data sendiri. Absensi: ADMIN dan SCHEDULER |
| `roster-periods` | `GET, POST /roster-periods`, `GET /roster-periods/{id}`, `GET /roster-periods/{id}/violations`, `GET /roster-periods/{id}/summary`, `POST /roster-periods/{id}/publish`, `/reopen`, `/archive` | ADMIN dan SCHEDULER; CREW hanya periode `PUBLISHED`. violations dan summary: ADMIN dan SCHEDULER. publish: SCHEDULER; reopen: ADMIN; archive: ADMIN dan SCHEDULER |
| `flights` | `GET, POST /flights`, `GET, PUT, DELETE /flights/{id}` | ADMIN dan SCHEDULER |
| `pairings` | `GET, POST /pairings`, `GET, DELETE /pairings/{id}`, `PUT /pairings/{id}/legs`, `GET /pairings/{id}/candidates` | ADMIN dan SCHEDULER ubah; CREW hanya membaca pairing miliknya di periode `PUBLISHED`. Kandidat: SCHEDULER |
| `assignments` | `GET, POST /assignments`, `POST /assignments/validate`, `PUT, DELETE /assignments/{id}` | SCHEDULER (baca: juga ADMIN) |
| `schedule` | `GET /me/schedule`, `GET /me/schedule.ics`, `GET /me/limits`, `GET /crew-members/{id}/schedule`, `GET /crew-members/{id}/limits` | `/me`: CREW, periode terbit saja, dengan posisi, nomor, dan nama rekan di pairing yang sama (ADR 0002 butir 86). Per kru: ADMIN dan SCHEDULER (semua periode); CREW hanya dirinya sendiri |
| `leave` | `GET, POST /leave-requests`, `GET /leave-requests/{id}`, `POST /leave-requests/{id}/approve`, `/reject`, `/cancel` | CREW mengajukan dan membatalkan miliknya; SCHEDULER menyetujui dan menolak |
| `swaps` | `GET, POST /swap-requests`, `GET /swap-requests/{id}`, `POST /swap-requests/{id}/accept`, `/decline`, `/cancel`, `/approve`, `/reject` | CREW mengajukan (pemohon), menerima atau menolak (target), membatalkan (pemohon); SCHEDULER menyetujui dan menolak |
| `solver` | `GET, POST /roster-periods/{periodId}/solver-runs`, `GET /solver-runs/{id}`, `GET /solver-runs/{id}/suggestions`, `POST /solver-runs/{id}/accept`, `/cancel` | SCHEDULER |
| `notifications` | `GET /notifications`, `POST /notifications/{id}/read`, `POST /notifications/read-all` | Semua pengguna, hanya notifikasi miliknya |
| `reports` | `GET /reports/workload?periodId=`, `GET /reports/roster.csv?periodId=` | ADMIN dan SCHEDULER. CSV roster: satu baris per penugasan, waktu dalam zona kalender (ADR 0002 butir 87); posisi kabin ditulis "Pramugari/a" (butir 88) |
| `audit` | `GET /audit-events`, `GET /audit-events/{id}` | ADMIN dan SCHEDULER. Tiap kejadian membawa peran pelaku saat aksi dicatat (`actorRole`, filter `?actorRole=`; sejak v1.5.0, ADR 0002 butir 89) |
| `ops` | `POST /admin/demo-data/reset` (hanya profil `demo`), `GET /actuator/prometheus`; publik: `GET /actuator/health`, `/actuator/info` | ADMIN |

Konvensi (PRD 12):
- Galat selalu berbentuk `{ status, code, message, requestId, timestamp, details?, violations?, currentVersion? }`, dengan pesan berbahasa Indonesia. `violations` memuat pelanggaran aturan beserta penjelasannya (`ASSIGNMENT_REJECTED`, `PAIRING_INVALID`).
- Satu pelanggaran berbentuk `{ code, severity, ruleId, crew: { id, employeeNo, fullName }, assignmentIds, pairingIds, windowStart, windowEnd, actual, limit, unit, message }`. `actual` dan `limit` berupa jam desimal bila `unit` = `HOURS`; bagian yang kosong tidak dikirim.
- `POST /assignments` dan `PUT /assignments/{id}` yang lolos membalas `warnings[]` berisi pelanggaran `WARNING`. `GET /pairings/{id}/candidates` mengisi `eligible`, `errorCount`, `warningCount`, dan `topViolation` dari dry-run rule engine. Urutannya: yang layak dulu, lalu kokpit menurut sisa batas jam terkecil (7 hari, bulan, tahun) dari yang terbanyak, lalu `employeeNo`. Tanpa `slotNo` kandidat dihitung untuk slot kosong pertama; dengan `slotNo` (sejak v1.2.0) untuk slot itu, dan pada slot terisi setiap kandidat dinilai sebagai pengganti penghuninya.
- Daftar memakai `?page=0&size=20&sort=kolom,asc`, dengan `size` maksimal 200. Jejak audit hanya bisa diurutkan menurut `occurredAt` (bawaan terbaru dulu).
- Setiap sumber daya yang bisa diubah mengirim `ETag: "<version>"`. PUT, PATCH, dan DELETE wajib menyertakan `If-Match: "<version>"`; tanpa header dibalas 428, versi basi dibalas 409.
- Header `X-Request-Id` diteruskan atau dibuat, lalu dikembalikan di respons.
- Body lebih dari 1 MB dibalas 413 `PAYLOAD_TOO_LARGE`.
- Status periode mengikuti PRD 16: `DRAFT` ke `PUBLISHED` (publish), `PUBLISHED` ke `DRAFT` (reopen, wajib `reason`), dan `PUBLISHED` ke `ARCHIVED` (archive). Ketiganya wajib `If-Match`; transisi lain dibalas 409 `STATE_TRANSITION_INVALID`. Penerbitan ditolak 422 `PERIOD_HAS_ERRORS` bila ada `ERROR` atau, dengan `publish.require-full-complement: true`, kursi yang belum terisi. Daftar penghalangnya ada di `violations`.
- Perubahan penugasan pada periode `PUBLISHED` wajib `changeReason`: tanpa alasan dibalas 409 `PERIOD_NOT_EDITABLE`, dan alasan kurang dari 5 karakter dibalas 400. Perubahan yang lolos mengirim notifikasi `ASSIGNMENT_CHANGED` ke kru sebelum dan sesudah perubahan.
- `POST /assignments`, `POST /roster-periods/{id}/publish`, `POST /roster-periods/{id}/solver-runs`, dan `POST /swap-requests` menerima header `Idempotency-Key` (maksimal 80 karakter). Permintaan ulang dengan kunci dan isi yang sama mengembalikan respons tersimpan beserta header `Idempotent-Replayed: true`; kunci yang sama dengan isi berbeda dibalas 422 `IDEMPOTENCY_KEY_REUSED`. Kunci berlaku 24 jam.
- Aksi status cuti dan tukar jadwal (`approve`, `reject`, `cancel`, `accept`, `decline`) wajib `If-Match`. Kru yang bukan pihak permintaan mendapat 404.
- Tukar jadwal kedaluwarsa pada yang lebih awal dari (keberangkatan pertama - 48 jam) dan (diajukan + 7 hari). Job `swap-expiry` (tiap 10 menit) menandainya `EXPIRED`; job lain membersihkan `Idempotency-Key` dan refresh token lama. Tiap job memakai advisory lock PostgreSQL, jadi aman dengan beberapa instans API.
- Setiap operasi tulis yang berhasil menambah tepat satu baris di jejak audit (`GET /audit-events`), termasuk login berhasil dan gagal.
- Job harian `credential-reminders` (02:00 WIB) membuat notifikasi `CREDENTIAL_EXPIRING` 30, 14, 7, dan 0 hari sebelum kredensial habis, untuk kru itu dan semua admin, masing-masing sekali per ambang.
- Lima kali login gagal berturut-turut mengunci akun selama 15 menit. Login dibatasi 10 permintaan per menit per alamat IP, dan endpoint lain 300 per menit.
- Untuk frontend fase 2, asal yang diizinkan diatur lewat `ROSTER_CORS_ALLOWED_ORIGINS` (dipisah koma; kosong berarti tanpa CORS).

## Menjalankan tes

```text
./mvnw verify                      # format, unit, integrasi (Testcontainers), ArchUnit, cakupan
./mvnw spotless:apply              # rapikan format sebelum commit
./mvnw -pl roster-rules test       # rule engine saja
./mvnw -pl roster-rules -Ppit test-compile org.pitest:pitest-maven:mutationCoverage   # PIT
```

Tes integrasi (`*IT`) memakai PostgreSQL sungguhan lewat Testcontainers, jadi Docker harus berjalan.

- **Tes kunci:**
  - `GoldenScenarioIT`: skenario emas T1 sampai T8.
  - `DemoScenarioIT`: alur demo PRD 3 lewat HTTP.
  - `SeedSolverIT`: solver mengisi seed kecuali T7.
  - `SecurityIT`: matriks peran PRD 14.
  - `OpenApiContractIT`: dokumen OpenAPI sama dengan `docs/api/openapi.json`. Setelah perubahan API yang disengaja, jalankan `./mvnw verify -Dopenapi.update=true`.
  - Di `roster-rules` ada tes properti jetCheck, dengan seed tercatat di log.
- **Cakupan JaCoCo:** `roster-rules` minimal 90 persen baris dan 80 persen cabang; modul lain 70 persen baris.
- **PIT pada `roster-rules`** (M6): 352 mutan; 301 terbunuh (**86 persen**), 5 tidak tercakup. Kekuatan tes 87 persen, cakupan baris kelas termutasi 99 persen.
- **Windows:** tes yang memuat pustaka native OR-Tools dilewati bila `msvcp140.dll` di JDK lebih tua dari 14.40 (ADR 0002 butir 57). CI di Linux selalu menjalankan semuanya.

## Keputusan arsitektur

- [ADR 0001: versi dan hasil pemeriksaan kecocokan](docs/adr/0001-versions.md)
- [ADR 0002: penyesuaian terhadap PRD](docs/adr/0002-prd-adjustments.md). Semua keputusan yang tidak diatur PRD, seperti kru cadangan di seed, definisi kolom laporan beban kerja, dan aturan pengingat, tercatat di sini per butir.

## Hasil ukur target non-fungsional

Diukur sekali pada 23 Desember 2026 dengan `scripts/measure-targets.ps1`. Lingkungannya stack compose lokal (Docker Desktop di Windows 11). Kontainer API dibatasi 2 CPU dan 1 GB memori (`docker update --cpus 2 --memory 1g`), sesuai PRD 21.4.

Datanya seed periode Januari 2027 sesudah solver mengisi semua kursi kecuali T7 dan periode diterbitkan: 49 kru, 58 pairing, 348 penugasan.

Waktu diukur dari sisi klien, jadi jaringan lokal dan overhead klien ikut terhitung. Setiap pengukuran didahului 10 panggilan pemanasan. Antarpanggilan ada jeda 250 ms di luar stopwatch, agar tidak terkena pembatas laju.

| Pengukuran | Panggilan | p50 | p95 | Maks | Target PRD 21.4 |
| --- | --- | --- | --- | --- | --- |
| `POST /assignments/validate` (dry-run T1) | 100 | 18,9 ms | 26,3 ms | 30,9 ms | p95 < 150 ms |
| `GET /me/schedule` (kru) | 100 | 12,3 ms | 14,6 ms | 16,4 ms | p95 < 200 ms |
| `GET /me/limits` (kru) | 100 | 12,0 ms | 14,1 ms | 17,3 ms | p95 < 200 ms |
| `GET /roster-periods/{id}/violations` (validasi seluruh periode) | 10 | 25,7 ms | 32,0 ms | 32,0 ms | < 1,5 s |
| Waktu mulai API (termasuk migrasi Flyway, dengan batas 2 CPU) | 1 | | | 12,7 s | < 20 s |

Solver dengan setelan bawaan (batas 60 detik, `min(4, CPU)` thread) selesai `SUCCEEDED` dalam 61 detik. Hasilnya 202 usulan, dan yang tersisa hanya 6 kursi T7 yang memang tidak bisa diisi.

Angka ini dari satu mesin pengembang, bukan uji beban. Ukur ulang di tempat penerapan dengan perintah yang sama.

## Batasan

- **Data fiktif:** maskapai, nama kru, nomor lisensi, rute, dan jadwal.
- **Bukan alat operasional maskapai.** Jangan dipakai untuk merencanakan penerbangan sungguhan.
- **Aturan disederhanakan:**
  - tanpa augmented crew, split duty, perpanjangan FDP, aklimatisasi, atau WOCL;
  - FDP tidak memakai tabel bertingkat;
  - jam terbang dihitung dari blok terjadwal, bukan jam aktual.
- **Angka aturan belum diverifikasi pilot** dan belum dicocokkan dengan teks resmi CASR dan ICAO (lihat peringatan di atas).
- **Notifikasi** hanya tersimpan di aplikasi, tanpa email atau push.
- **Satu maskapai dan satu zona kalender** (`Asia/Jakarta`).

## Pembagian fase dan kontrak API

Fase 1 (backend ini) berakhir dengan kontrak API v1 yang dibekukan sejak M5. Fase 2 (antarmuka web) hanya memakai kontrak itu.

- **Kontrak:** [docs/api/CONTRACT.md](docs/api/CONTRACT.md) merangkum aturan perubahan sesudah beku dan pemetaan layar ke endpoint.
- **Peran:** tiap operasi mencantumkan perannya di ekstensi `x-roles`.
- **Penjaga di CI:** `contract.yml` (oasdiff) menolak perubahan yang merusak.
- **Serah terima:** detail serah terima ada di PRD bagian 24.

## Lisensi

[MIT](LICENSE), beserta pernyataan bahwa data fiktif, bukan alat operasional, dan aturan disederhanakan.
