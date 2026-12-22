# Crew Roster Manager

Crew Roster Manager adalah backend REST API untuk menyusun, memvalidasi, dan menerbitkan roster bulanan pilot dan awak kabin maskapai fiktif **AeroDemo Airways**. Nilai utamanya ada di rule engine: setiap pelanggaran batas jam terbang, jam tugas, dan istirahat dijelaskan dalam satu kalimat yang menyebut aturan, angka batas, dan kru yang terlibat. Proyek ini adalah demo portofolio dengan data fiktif, bukan alat operasional maskapai.

> **Status:** fase 1, milestone M5 (solver, cuti, tukar jadwal, kontrak beku). Worker CP-SAT mengusulkan kru untuk kursi kosong, dan scheduler menerima usulan yang masih lolos rule engine. Kru bisa mengajukan cuti dan tukar jadwal, sedangkan scheduler memutuskannya. Kontrak API v1 dibekukan: [docs/api/CONTRACT.md](docs/api/CONTRACT.md) dan pemeriksaan `oasdiff` di CI. Spesifikasi lengkap ada di [docs/PRD.md](docs/PRD.md).

## Skenario demo

_Diisi di M6: alur scheduler (buat periode, tugaskan kru, lihat dan perbaiki pelanggaran, minta usulan solver, terbitkan) dan alur kru (lihat jadwal dan sisa batas jam), dengan tangkapan layar Swagger UI._

## Arsitektur

_Diagram lengkap menyusul di M6._ Ringkasnya, satu repo Maven multi-module:

| Modul | Isi | Bergantung pada |
| --- | --- | --- |
| `roster-rules` | Rule engine Java murni: tanpa Spring, JPA, atau jam sistem | - |
| `roster-persistence` | Entity JPA, repository, migrasi Flyway, pemuat input aturan | `roster-rules` |
| `roster-api` | Aplikasi Spring Boot REST (port 8080) | `roster-persistence` |
| `roster-solver` | Worker usulan roster (OR-Tools); HTTP hanya untuk actuator | `roster-persistence` |

Arah dependensi dan larangan membaca jam sistem dijaga tes ArchUnit.

## Menjalankan lokal

Butuh Docker. Dari root repo:

```text
cp .env.example .env
docker compose -f docker/compose.yaml up -d --build
open http://localhost:8080/swagger-ui.html
```

Profil `local` mengisi data demo saat database masih kosong (PRD 19). Kesehatan aplikasi dapat dicek di `http://localhost:8080/actuator/health`. Di Windows, pakai `start` atau buka URL-nya di browser sebagai ganti `open`.

PostgreSQL compose dipublikasikan ke host di port **5433** agar tidak bentrok dengan PostgreSQL yang terpasang native. Untuk menjalankan API langsung dari IDE atau Maven:

```text
docker compose -f docker/compose.yaml up -d postgres
./mvnw -pl roster-api spring-boot:run -Dspring-boot.run.profiles=local
```

## Aturan yang diterapkan

Aturan R01 sampai R14 mengikuti CASR Part 121 dan kerangka ICAO Annex 6 Part I. Rule engine ada di modul `roster-rules` (Java murni); setiap pelanggaran dijelaskan dalam bahasa Indonesia dari `messages_id.properties` modul itu.

> **Peringatan:** angka batas aturan diambil dari sumber sekunder dan **belum dicocokkan dengan teks regulasi resmi, serta belum ditinjau pilot**. Semua angka hidup di konfigurasi `roster.rules.*` (PRD bagian 10), sehingga bisa dikoreksi tanpa mengubah kode.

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

Semua jalur diawali `/api/v1`. Kontrak lengkap ada di [docs/api/openapi.json](docs/api/openapi.json) dan di Swagger UI (`/swagger-ui.html`, aktif pada profil `local` dan `demo`). Ringkasan untuk fase 2, termasuk aturan perubahan sesudah beku, ada di [docs/api/CONTRACT.md](docs/api/CONTRACT.md). Peran tiap operasi juga tercantum di ekstensi OpenAPI `x-roles`. Koleksi Postman ada di [postman/](postman/), dan berkas JetBrains HTTP Client ada di [http/](http/).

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
| `schedule` | `GET /me/schedule`, `GET /me/limits`, `GET /crew-members/{id}/schedule`, `GET /crew-members/{id}/limits` | `/me`: CREW, periode terbit saja. Per kru: ADMIN dan SCHEDULER (semua periode); CREW hanya dirinya sendiri |
| `leave` | `GET, POST /leave-requests`, `GET /leave-requests/{id}`, `POST /leave-requests/{id}/approve`, `/reject`, `/cancel` | CREW mengajukan dan membatalkan miliknya; SCHEDULER menyetujui dan menolak |
| `swaps` | `GET, POST /swap-requests`, `GET /swap-requests/{id}`, `POST /swap-requests/{id}/accept`, `/decline`, `/cancel`, `/approve`, `/reject` | CREW mengajukan (pemohon), menerima atau menolak (target), membatalkan (pemohon); SCHEDULER menyetujui dan menolak |
| `solver` | `GET, POST /roster-periods/{periodId}/solver-runs`, `GET /solver-runs/{id}`, `GET /solver-runs/{id}/suggestions`, `POST /solver-runs/{id}/accept`, `/cancel` | SCHEDULER |
| `notifications` | `GET /notifications`, `POST /notifications/{id}/read`, `POST /notifications/read-all` | Semua pengguna, hanya notifikasi miliknya |
| `audit` | `GET /audit-events`, `GET /audit-events/{id}` | ADMIN dan SCHEDULER |

Konvensi (PRD 12):
- Galat selalu berbentuk `{ status, code, message, requestId, timestamp, details?, violations?, currentVersion? }`, dengan pesan berbahasa Indonesia. `violations` memuat pelanggaran aturan beserta penjelasannya (`ASSIGNMENT_REJECTED`, `PAIRING_INVALID`).
- Satu pelanggaran berbentuk `{ code, severity, ruleId, crew: { id, employeeNo, fullName }, assignmentIds, pairingIds, windowStart, windowEnd, actual, limit, unit, message }`. `actual` dan `limit` berupa jam desimal bila `unit` = `HOURS`; bagian yang kosong tidak dikirim.
- `POST /assignments` dan `PUT /assignments/{id}` yang lolos membalas `warnings[]` berisi pelanggaran `WARNING`. `GET /pairings/{id}/candidates` mengisi `eligible`, `errorCount`, `warningCount`, dan `topViolation` dari dry-run rule engine. Urutannya: yang layak dulu, lalu kokpit menurut sisa batas jam terkecil (7 hari, bulan, tahun) dari yang terbanyak, lalu `employeeNo`.
- Daftar memakai `?page=0&size=20&sort=kolom,asc`, dengan `size` maksimal 200.
- Setiap sumber daya yang bisa diubah mengirim `ETag: "<version>"`. PUT, PATCH, dan DELETE wajib menyertakan `If-Match: "<version>"`; tanpa header dibalas 428, versi basi dibalas 409.
- Header `X-Request-Id` diteruskan atau dibuat, lalu dikembalikan di respons.
- Body lebih dari 1 MB dibalas 413 `PAYLOAD_TOO_LARGE`.
- Status periode mengikuti PRD 16: `DRAFT` ke `PUBLISHED` (publish), `PUBLISHED` ke `DRAFT` (reopen, wajib `reason`), dan `PUBLISHED` ke `ARCHIVED` (archive). Ketiganya wajib `If-Match`; transisi lain dibalas 409 `STATE_TRANSITION_INVALID`. Penerbitan ditolak 422 `PERIOD_HAS_ERRORS` bila ada `ERROR` atau, dengan `publish.require-full-complement: true`, kursi yang belum terisi. Daftar penghalangnya ada di `violations`.
- Perubahan penugasan pada periode `PUBLISHED` wajib `changeReason`: tanpa alasan dibalas 409 `PERIOD_NOT_EDITABLE`, dan alasan kurang dari 5 karakter dibalas 400. Perubahan yang lolos mengirim notifikasi `ASSIGNMENT_CHANGED` ke kru sebelum dan sesudah perubahan.
- `POST /assignments`, `POST /roster-periods/{id}/publish`, `POST /roster-periods/{id}/solver-runs`, dan `POST /swap-requests` menerima header `Idempotency-Key` (maksimal 80 karakter). Permintaan ulang dengan kunci dan isi yang sama mengembalikan respons tersimpan beserta header `Idempotent-Replayed: true`; kunci yang sama dengan isi berbeda dibalas 422 `IDEMPOTENCY_KEY_REUSED`. Kunci berlaku 24 jam.
- Aksi status cuti dan tukar jadwal (`approve`, `reject`, `cancel`, `accept`, `decline`) wajib `If-Match`. Kru yang bukan pihak permintaan mendapat 404.
- Tukar jadwal kedaluwarsa pada yang lebih awal dari (keberangkatan pertama - 48 jam) dan (diajukan + 7 hari). Job `swap-expiry` (tiap 10 menit) menandainya `EXPIRED`; job lain membersihkan `Idempotency-Key` dan refresh token lama. Tiap job memakai advisory lock PostgreSQL, jadi aman dengan beberapa instans API.
- Setiap operasi tulis yang berhasil menambah tepat satu baris di jejak audit (`GET /audit-events`), termasuk login berhasil dan gagal.

**Mencoba di Swagger UI**

1. Buka `http://localhost:8080/swagger-ui.html`.
2. Jalankan `POST /api/v1/auth/login` dengan `{ "username": "scheduler1", "password": "<ROSTER_DEMO_PASSWORD>" }`.
3. Salin `accessToken` dari respons, klik **Authorize**, lalu tempel token itu.
4. Coba `GET /api/v1/crew-members`, lalu `GET /api/v1/auth/me`.
5. Saat access token kedaluwarsa setelah 15 menit, pakai `POST /api/v1/auth/refresh` dengan `refreshToken` dari langkah 2.

**Contoh alur M5: solver, tukar jadwal, dan cuti** (compose dengan kontainer `solver`, data seed)

1. Sebagai `scheduler1`: `POST /api/v1/roster-periods/<id>/solver-runs` dengan `{ "timeLimitSeconds": 30 }` membalas 202 `QUEUED` beserta `Location`.
2. `GET /api/v1/solver-runs/<runId>` sampai statusnya `SUCCEEDED`. `stats` memuat jumlah usulan, kursi yang tetap kosong, dan `unfillablePairings`. `P2701-T7-1` selalu masuk daftar ini, karena FDP-nya melampaui batas untuk kru siapa pun.
3. `GET /api/v1/solver-runs/<runId>/suggestions`: usulan per kursi, beserta pelanggaran yang akan muncul bila semuanya diterima.
4. `POST /api/v1/solver-runs/<runId>/accept` dengan `{ "mode": "ALL" }`: `created[]` berisi penugasan baru (`source = SOLVER`), dan `rejected[]` berisi usulan yang sudah tidak lolos beserta alasannya.
5. `GET /api/v1/pairings?periodId=<id>&unfilled=true` menampilkan pairing yang masih punya kursi kosong. Selain T7, data seed menyisakan beberapa pairing lain, karena kru tertentu (terutama purser) sudah mencapai batasnya. Jumlah pastinya bisa berbeda antar run, sebab solver di compose memakai beberapa thread dengan batas waktu. Scheduler mengisinya secara manual, atau menghapus penugasan yang tersisa (`DELETE /api/v1/assignments/<id>`) lalu pairing-nya (`DELETE /api/v1/pairings/<id>`), keduanya dengan `If-Match`. Setelah tidak ada lagi `COMPLEMENT_INCOMPLETE`, publish periode membalas 200.
6. Tukar jadwal: login `ad-1003`, lalu `POST /api/v1/swap-requests` untuk salah satu penugasannya, dengan `targetCrewMemberId` seorang kapten lain. Target menjalankan `POST .../accept`, lalu `scheduler1` menjalankan `POST .../approve`. Penugasan berpindah (`source = SWAP`), dan kedua kru menerima `SWAP_DECIDED`. Tukar yang akan menimbulkan `ERROR` ditolak 422 `SWAP_ILLEGAL` beserta `violations`.
7. Cuti: kru mengajukan `POST /api/v1/leave-requests` dengan `{ "type": "ANNUAL_LEAVE", "startDate": "...", "endDate": "..." }`. `conflicts[]` menunjukkan penugasan yang bertabrakan. Scheduler menyetujui setelah penugasan itu dilepas; bila belum, 422 `LEAVE_CONFLICTS_WITH_ASSIGNMENTS`.

**Contoh alur M4: menerbitkan periode dan melihat jadwal kru**

1. `GET /api/v1/roster-periods/<id>/summary` sebagai `scheduler1`: jumlah pairing, kursi yang dibutuhkan dan terisi, jumlah `ERROR` dan `WARNING`, serta jam terbang tiap kru.
2. `POST /api/v1/roster-periods/<id>/publish` dengan `If-Match` dari `ETag` periode: seed 2027-01 sengaja ditolak 422 `PERIOD_HAS_ERRORS`, karena 37 pairing masih punya kursi kosong (`COMPLEMENT_INCOMPLETE`). Alur M5 di atas mengisinya dengan solver.
3. Untuk mencoba penerbitan sekarang, buat periode baru (misalnya `2027-02`), lalu tambahkan penerbangan dan satu pairing yang semua kursinya terisi. Penerbitannya akan 200, dan tiap kru yang bertugas menerima notifikasi `ROSTER_PUBLISHED`.
4. Login sebagai kru itu (misalnya `ad-1001`):
    - `GET /api/v1/me/schedule?from=2027-02-01&to=2027-02-28`: pairing, duty (lapor, bebas tugas, FDP, jam terbang), leg, dan absensi.
    - `GET /api/v1/me/limits?asOf=2027-02-10`: sisa jam terbang 24 jam, 7 hari, bulan, dan tahun.
    - `GET /api/v1/notifications?unread=true`: notifikasi yang belum dibaca.
5. `GET /api/v1/crew-members/<AD-1003>/limits?asOf=2027-01-08` sebagai scheduler: batas jam yang menghitung periode `DRAFT` juga.
6. Ubah penugasan pada periode `PUBLISHED` dengan `changeReason`, misalnya `"Kru semula sakit"`. Kru lama dan kru baru masing-masing menerima `ASSIGNMENT_CHANGED`.

**Contoh alur M3: melihat penjelasan pelanggaran**

1. `GET /api/v1/roster-periods/<id>/violations`: keadaan awal seed tanpa `ERROR`. `WARNING`-nya hanya `LIMIT_NEARLY_REACHED` untuk AD-1003 dan `COMPLEMENT_INCOMPLETE` untuk slot kosong. Filter: `?severity=`, `?crewMemberId=`, `?code=`.
2. `POST /api/v1/assignments/validate` dengan pairing `P2701-T1-6`, kru AD-1003, posisi `CAPTAIN`, slot 1: `allowed=false`, `FLIGHT_TIME_7D_EXCEEDED`, `actual` 31,5, dan `limit` 30, beserta kalimat penjelasannya.
3. Skenario lain dari PRD 19: `T2-B` untuk AD-1017 (istirahat kabin dikurangi tanpa kompensasi), `T3-A` atau `T3-B` untuk AD-1007 (medical), `T4-1` untuk AD-1009 (cuti), `T5-1` untuk AD-1010 (type rating), `T7-1` untuk siapa pun (FDP), dan `T8-7` untuk AD-1015 (istirahat mingguan).

**Contoh alur M2: menugaskan kru ke pairing**

1. `GET /api/v1/roster-periods`: salin `id` periode `2027-01`.
2. `GET /api/v1/pairings?periodId=<id>&unfilled=true`: pilih satu pairing, misalnya `P2701-T6-A`.
3. `GET /api/v1/pairings/{id}`: lihat leg, duty kokpit dan kabin (jam lapor dan bebas tugas), komplemen, dan penugasan yang sudah ada.
4. `GET /api/v1/pairings/{id}/candidates?position=CAPTAIN`: daftar kapten yang bisa mengisi slot kosong pertama.
5. `POST /api/v1/assignments/validate` dengan `{ "pairingId": "...", "crewMemberId": "...", "position": "CAPTAIN", "slotNo": 1 }`: dry-run, tidak menyimpan apa pun.
6. `POST /api/v1/assignments` dengan body yang sama: 201, `ETag: "0"`.
7. Tugaskan kapten yang sama (AD-1001) ke `P2701-T6-B`, yang waktunya berimpit dengan `P2701-T6-A`: 422 `ASSIGNMENT_REJECTED` dengan pelanggaran `ASSIGNMENT_OVERLAP` yang menyebut kedua pairing.
8. `GET /api/v1/audit-events?periodId=<id>`: jejak penugasan tadi, terbaru dulu.

**Akun demo** (dibuat seed pada profil `local` dan `demo`; semuanya memakai kata sandi dari `ROSTER_DEMO_PASSWORD`, nilai bawaan di `.env.example` adalah `replace-me`):

| Nama pengguna | Peran | Catatan |
| --- | --- | --- |
| `admin` | ADMIN | Data master dan pengguna |
| `scheduler1`, `scheduler2` | SCHEDULER | Dua akun untuk mencoba edit bersamaan (409) |
| `ad-1001` sampai `ad-1030` | CREW | Satu akun per kru. AD-1001 sampai AD-1006 kapten, AD-1007 sampai AD-1012 first officer, AD-1013 sampai AD-1016 purser, sisanya pramugari/pramugara |

Data roster di seed: periode `2027-01` (1 sampai 31 Januari 2027, status `DRAFT`) dengan 128 penerbangan, 59 pairing berbase CGK, dan 146 penugasan awal yang masing-masing lolos rule engine.
- 36 pairing reguler `P2701-001` sampai `P2701-036`: 20 pulang-hari, 12 menginap, dan 4 tiga hari. Semuanya berangkat antara 05:00 dan 20:00 WIB.
- 23 pairing skenario `P2701-T1-1` sampai `P2701-T8-7` untuk skenario emas T1 sampai T8 (PRD 19).
- 132 penugasan reguler: semua kursi 22 pairing reguler (indeks mod 5 bernilai 0, 1, atau 2), diisi kru non-skenario dengan jam terbang terkecil yang tidak memicu pelanggaran apa pun.
- 14 penugasan penyiapan skenario: AD-1003 di `T1-1` sampai `T1-5`, AD-1017 di `T2-A` dan `T2-C`, AD-1001 di `T6-A`, dan AD-1015 di `T8-1` sampai `T8-6`. Pairing aksi uji dibiarkan kosong.

Data skenario kru yang sudah tertanam di seed:
- AD-1007: medical berakhir 20 Januari 2027 (T3).
- AD-1009: cuti tahunan 12 sampai 14 Januari 2027 (T4).
- AD-1010: type rating A320 baru berlaku 10 Januari 2027 (T5).

Lima kali login gagal berturut-turut mengunci akun selama 15 menit. Login dibatasi 10 permintaan per menit per alamat IP, dan endpoint lain 300 per menit.

## Menjalankan tes

```text
./mvnw verify          # format, unit, integrasi (Testcontainers), ArchUnit, cakupan
./mvnw spotless:apply  # rapikan format sebelum commit
./mvnw -pl roster-rules test
```

Tes integrasi (`*IT`) memakai PostgreSQL sungguhan lewat Testcontainers, jadi Docker harus berjalan. Di Windows, tes yang memuat pustaka native OR-Tools dilewati bila `msvcp140.dll` di JDK lebih tua dari 14.40 (OR-Tools 9.15 crash dengan runtime itu, ADR 0002 butir 57). CI di Linux selalu menjalankan semuanya. `OpenApiDocsCompletenessIT` memastikan tiap operasi punya ringkasan, deskripsi, contoh, `x-roles`, dan kode galat. `OpenApiContractIT` membandingkan dokumen OpenAPI dengan `docs/api/openapi.json`. Setelah perubahan API yang disengaja, perbarui berkas itu dengan `./mvnw verify -Dopenapi.update=true`, lalu commit hasilnya. Ambang cakupan JaCoCo: `roster-rules` 90 persen baris dan 80 persen cabang; modul lain 70 persen baris.

## Keputusan arsitektur

- [ADR 0001: versi dan hasil pemeriksaan kecocokan](docs/adr/0001-versions.md)
- [ADR 0002: penyesuaian terhadap PRD](docs/adr/0002-prd-adjustments.md)

## Hasil ukur target non-fungsional

_Pengukuran lengkap di M6 (PRD 21.4)._

| Ukuran | Target | Hasil | Cara ukur |
| --- | --- | --- | --- |
| Validasi dry-run (`POST /assignments/validate`) pada seed | p95 di bawah 150 ms | p95 46 ms, p50 31 ms | `ValidationLatencyIT`: 20 pemanasan lalu 100 permintaan aksi T1 lewat MockMvc, PostgreSQL Testcontainers, laptop pengembang |

## Batasan

- Semua data fiktif: maskapai, nama kru, nomor lisensi, dan jadwal.
- Bukan alat operasional maskapai. Aturan disederhanakan: tanpa augmented crew, split duty, perpanjangan FDP, atau aklimatisasi.
- Jam terbang dihitung dari blok terjadwal, bukan jam aktual.

## Pembagian fase

Fase 1 (backend) berakhir dengan kontrak API yang dibekukan. Fase 2 (antarmuka web) hanya memakai kontrak itu. Detail serah terima ada di PRD bagian 24.
