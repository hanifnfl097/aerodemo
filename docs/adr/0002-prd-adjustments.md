# ADR 0002: Penyesuaian terhadap PRD fase 1

- Status: diterima (butir 1 sampai 3, 8, dan 9 diputuskan pemilik proyek pada 2026-12-20; butir 4 sampai 7 dibuat saat M0 dan dilaporkan di laporan M0; butir 10 sampai 18 dibuat saat M1 dan dilaporkan di laporan M1; butir 19, 20, 22, 23, dan 26 diputuskan pemilik proyek pada 2026-12-21; butir 21 dan 24 sampai 29 dibuat saat M2 dan dilaporkan di laporan M2; butir 30 dan 39 diputuskan pemilik proyek pada 2026-12-21; butir 31 sampai 38 dibuat saat M3 dan disetujui pemilik proyek pada 2026-12-21; butir 40 sampai 47 dibuat saat M4 mengikuti arahan "praktik terbaik" pemilik proyek dan dilaporkan di laporan M4)
- Tanggal: 2026-12-20

## Konteks

Membaca PRD secara utuh menemukan beberapa bagian yang bertentangan atau tidak bisa dijalankan apa adanya. CLAUDE.md meminta setiap penyimpangan dicatat beserta alasannya.

## Keputusan

1. **`crew_absences` dibuat di `V3__crew.sql`, bukan `V8`.**
   - Alasan: prompt M1 meminta endpoint absensi (13.3) dan seed absensi, sedangkan bagian 8 menaruh tabelnya di V8 yang baru dibuat di M2.
   - Konsekuensi: kolom `leave_request_id` dibuat di V3 tanpa foreign key, karena `leave_requests` belum ada. FK ke `leave_requests` ditambahkan lewat migrasi baru di M2, setelah tabel itu dibuat.
   - Tabel migrasi di PRD bagian 8 diperbarui saat M1 dikerjakan.
2. **Jarak minimum antar duty dalam satu pairing (PRD 7.4 butir 5) menjadi konfigurasi `roster.pairing.min-layover-gap`, default `PT10H`.** Default ini dinaikkan ke `PT10H30M` oleh butir 39.
   - Alasan: PRD menulis 10 jam langsung di teks, padahal aturan keras CLAUDE.md melarang angka tertanam di logika. Properti ini setara dengan `roster.pairing.min-turnaround` yang sudah ada. Dikerjakan di M2.
3. **Root repositori adalah folder `backend`** (`air-crew-roster/backend`), bukan repo terpisah bernama `crew-roster`. Struktur di dalamnya mengikuti PRD bagian 4.
4. **`roster-solver` menjalankan server HTTP hanya untuk actuator**, di port 8081 tanpa controller.
   - Alasan: PRD 4 dan 17.1 menyebut solver "tanpa web", tetapi 17.1 juga meminta `/actuator/health` melaporkan DOWN bila pustaka OR-Tools gagal dimuat, dan 22.2 meminta `HEALTHCHECK` curl yang sama dengan API. Keduanya butuh HTTP.
   - Port tidak dipublikasikan oleh compose.
5. **Perintah DB lokal di CLAUDE.md menjadi `docker compose -f docker/compose.yaml up -d postgres`**, karena compose berada di `docker/` (PRD 22.2), bukan di root.
6. **PostgreSQL compose dipublikasikan ke host di port 5433** (`ROSTER_DB_HOST_PORT` untuk mengganti), dan default URL profil `local` menjadi `localhost:5433`.
   - Alasan: mesin pengembang sudah menjalankan PostgreSQL native di 5432. Di dalam jaringan compose, API tetap memakai `postgres:5432`.
7. **Kelas `*Application` dikecualikan dari JaCoCo.**
   - Alasan: kelas itu hanya berisi `main()` dan tidak dijalankan oleh tes `@SpringBootTest`.
   - Cakupan dihitung dari gabungan tes unit dan integrasi (`jacoco.exec` + `jacoco-it.exec`), karena di modul Spring sebagian besar kode baru tersentuh oleh tes `*IT`.

8. **Tes properti memakai jetCheck 0.3.0, bukan jqwik** (PRD bagian 4 dan 20).
   - Alasan: sejak jqwik 1.10.1, library itu mencetak permintaan agar agent AI tidak memakainya. Pemilik proyek memutuskan menggantinya pada 2026-12-20. Perbandingan kandidat ada di ADR 0001.
   - Konsekuensi: "Properti jqwik 1 sampai 6" di PRD 20 dan DoD M3 dibaca sebagai properti yang sama, ditulis dengan jetCheck. Seed tetap dicatat di log sesuai PRD 20.

### Tambahan M1

9. **Kolom `version` dan `updated_at` juga ada di `airports`, `aircraft_types`, `crew_qualifications`, `crew_credentials`, dan `crew_absences`.** Di PRD 7, tabel-tabel ini tidak bertanda (V).
   - Alasan: PRD 12 mewajibkan `If-Match` pada semua PUT, PATCH, dan DELETE. Tanpa kolom versi, endpoint 13.2 dan 13.3 tidak bisa memenuhinya. Diputuskan pemilik proyek pada 2026-12-20.
   - `PUT /aircraft-types/{id}/complements` memakai versi tipe pesawat, yang naik setiap kali komplemen diganti.
10. **Tiga kode galat tambahan untuk galat tingkat framework:** `METHOD_NOT_ALLOWED` (405), `NOT_ACCEPTABLE` (406), dan `UNSUPPORTED_MEDIA_TYPE` (415).
    - Alasan: PRD 12 tidak punya kode untuk ketiga status HTTP ini. Memetakannya ke `MALFORMED_REQUEST` (400) akan memberi status HTTP yang salah.
11. **Paket fitur `user` dan `reference` ditambahkan di `roster-api`.** Daftar paket PRD 4 tidak menyediakan tempat untuk pengguna dan data referensi.
12. **Audit ditunda ke M2.** Tabel `audit_events` baru dibuat di V9. Di M1, kejadian keamanan dan perubahan data hanya ditulis ke log, misalnya `LOGIN_FAILED`, `REFRESH_TOKEN_REUSED`, dan `USER_CREATED`. Log merujuk kru lewat nomor pegawai, tanpa nama.
13. **`updated_at` diisi database (`@CurrentTimestamp(source = DB)`), bukan dari bean `Clock`.**
    - Alasan: kolom ini hanya penanda teknis. Semua logika yang bergantung waktu tetap memakai `Clock`, dan aturan ArchUnit soal jam sistem tetap berlaku untuk kode Java.
14. **Rahasia JWT minimal 32 byte di semua profil**, tidak hanya di `demo`/`prod` seperti PRD 14 dan 21.3.
    - Alasan: HS256 butuh kunci 256 bit, dan Nimbus menolak kunci yang lebih pendek. Profil `local` dan `test` memakai nilai dummy panjang yang jelas bertanda dev-only.
15. **`@PreAuthorize` dievaluasi juga sebelum argumen di-bind** (`PreAuthorizeInterceptor`), lalu sekali lagi oleh method security.
    - Alasan: Spring MVC memvalidasi body sebelum method security berjalan. Tanpa interceptor, peran yang tidak berhak dengan body tidak valid akan mendapat 400, bukan 403 (PRD 14 butir 3).
16. **Pembatasan laju tidak berlaku untuk `/actuator/**`**, supaya klien yang sibuk tidak membuat healthcheck kontainer gagal.
17. **`Cache-Control: no-store` dipasang pada semua respons**, tidak hanya `/auth/**`. Ini bawaan Spring Security, dan lebih ketat dari PRD 21.2.
18. **Rincian yang tidak disebut PRD 13 dan 19**, diisi sebagai berikut:
    - `POST /aircraft-types` hanya menerima `code` dan `name`. Komplemen diisi lewat endpoint `complements`.
    - `PATCH /users/{id}`: kolom yang tidak dikirim tidak berubah. Bila peran menjadi non-CREW, tautan kru dihapus. Mengganti kata sandi atau menonaktifkan akun mencabut semua refresh token pengguna itu.
    - `POST /auth/logout` dengan token milik orang lain atau token tak dikenal tetap dijawab 204, tanpa mencabut apa pun.
    - `UserResponse` memuat `lockedUntil`, agar admin bisa melihat akun yang terkunci.
    - `daysUntilExpiry` bernilai negatif bila kredensial sudah lewat.
    - Seed: `valid_from` kredensial = `valid_until` dikurangi 1 tahun. Nama kru dirangkai dari daftar nama depan dan belakang umum Indonesia secara acak dengan seed tetap.
    - Daftar memakai paging bila jumlah datanya bisa tumbuh: users, airports, aircraft-types, crew-members. Sub-sumber kru (kualifikasi, kredensial, absensi) dikembalikan sebagai array.
    - Pengurutan hanya pada satu kolom dari daftar putih per endpoint. Urutan selalu ditambah `id` sebagai pemecah seri.

### Tambahan M2

19. **Action audit untuk data referensi**, yang tidak ada di PRD 15.2:
    - `AIRPORT_CREATED` dan `AIRPORT_UPDATED`, dengan entity_type `AIRPORT`;
    - `AIRCRAFT_TYPE_CREATED`, `AIRCRAFT_TYPE_UPDATED`, dan `COMPLEMENTS_REPLACED`, dengan entity_type `AIRCRAFT_TYPE`.
    
    Alasan: PRD 15.2 mewajibkan audit untuk semua operasi tulis yang berhasil, tetapi tabelnya tidak punya action untuk data referensi. Disetujui pemilik proyek pada 2026-12-21.
20. **Aturan audit login dan sesi:**
    - `LOGIN_FAILED` hanya diaudit untuk username yang terdaftar. `entity_id` berisi id akun itu, `actor_user_id` kosong, `actor_username` berisi username yang dicoba, dan `after` berisi alasannya: `BAD_PASSWORD`, `LOCKED`, atau `DISABLED`. Username tak dikenal hanya ditulis ke log, karena `entity_id` wajib diisi. Disetujui pemilik proyek.
    - `LOGIN_SUCCEEDED` memakai akun itu sebagai aktor sekaligus entitas.
    - `REFRESH_TOKEN_REUSED` tidak punya aktor dan berisi jumlah token yang dicabut.
    - Logout tidak diaudit, karena tidak ada action untuknya di PRD 15.2.
21. **Entitas audit untuk data turunan kru.** Audit untuk kualifikasi, kredensial, dan absensi memakai entity_type `CREW_MEMBER` dengan `entity_id` = id kru, sesuai kolom entity_type di PRD 15.2. `before` dan `after` berisi DTO sub-sumbernya.
22. **Kode galat `PAYLOAD_TOO_LARGE` (413)** untuk body lebih dari `roster.http.max-request-body` (1 MB, PRD 21.2). Disetujui pemilik proyek pada 2026-12-21.
23. **Durasi blok seed** (fiktif, di `DemoDataConstants`):

    | Rute | Durasi |
    | --- | --- |
    | CGK–SUB | 1 jam 30 menit |
    | CGK–JOG | 1 jam 15 menit |
    | CGK–PLM | 1 jam 5 menit |
    | CGK–PDG | 1 jam 55 menit |
    | CGK–DPS | 2 jam |
    | CGK–BPN | 2 jam 15 menit |
    | CGK–UPG | 2 jam 30 menit |
    | CGK–KNO | 2 jam 45 menit |

    Turnaround di outstation 45 menit. Disetujui pemilik proyek.
24. **`DutyCalculator` dimajukan dari M3 ke M2**, karena `GET /pairings/{id}` sudah harus menampilkan duty dengan `report` dan `release` untuk kokpit dan kabin (PRD 13.4).
25. **Aturan 7.4 nomor 6 (perubahan pairing hanya pada periode `DRAFT`) dijawab `PERIOD_NOT_EDITABLE` (409), bukan `PAIRING_INVALID`.** Ini sesuai galat yang disebut PRD 13.4 untuk `POST /pairings`.
26. **Penghapusan yang terhalang dijawab `VALIDATION_FAILED` (400):** `DELETE /flights/{id}` pada penerbangan yang sudah masuk pairing, dan `DELETE /pairings/{id}` pada pairing yang masih punya penugasan. PRD 12 tidak punya kode khusus untuk ini. Disetujui pemilik proyek pada 2026-12-21.
27. **`PUT /flights/{id}` dengan penghitungan ulang span dikerjakan di M2.** Prompt M4 butir 4 menyebutnya lagi; rencana M2 yang disetujui sudah memasukkannya.
    - Audit untuk operasi ini hanya satu baris, `FLIGHT_UPDATED`. Perubahan span pairing dan penugasan adalah efek sampingnya dan tidak diaudit terpisah, supaya tetap satu baris audit per endpoint tulis.
    - Pelanggaran aturan pairing atau tumpang tindih kru akibat perubahan itu dijawab `PAIRING_INVALID`.
28. **Penundaan ke milestone berikutnya:**
    - `POSITION_MISMATCH` dan aturan R13 lainnya baru diperiksa RuleEngine di M3. Di M2, penugasan hanya memeriksa posisi dan slot terhadap komplemen (prompt M2 butir 3).
    - Notifikasi `ASSIGNMENT_CHANGED` ditulis di milestone notifikasi.
    - Penugasan awal seed ditulis di M3, karena PRD 19 meminta penugasan itu lolos RuleEngine.
    - Entity JPA untuk tabel solver, cuti, tukar jadwal, dan notifikasi ditulis di milestone yang memakainya.
29. **Rincian M2 yang tidak disebut PRD:**
    - Kru hanya melihat periode `PUBLISHED`, dan di dalamnya hanya pairing yang ditugaskan kepadanya (matriks PRD 14, "milik sendiri"). Pairing lain dijawab 404. Diputuskan pemilik proyek pada 2026-12-21.
    - Filter `from`/`to` pada pairing dan penugasan memilih rentang yang beririsan dengan `[from, to)`. Pada penerbangan, filter itu dikenakan pada jam berangkat.
    - `GET /pairings/{id}/candidates` di M2 mendaftar semua kru aktif berposisi itu yang belum ada di pairing, diurutkan menurut `employeeNo`, semuanya `eligible=true`. Bila posisi itu sudah penuh, daftarnya kosong. Urutan menurut sisa batas jam ditambahkan di M3 (disetujui pemilik proyek pada 2026-12-21).
    - `GET /audit-events` selalu terbaru dulu; parameter `sort` ditolak. `before` dan `after` hanya ada di detail `GET /audit-events/{id}`.
    - Mengganti leg pairing menaikkan versinya tepat satu, meskipun hanya leg yang berubah (Hibernate tidak menganggap koleksi invers sebagai perubahan baris induk).
    - `request_id` audit dipotong menjadi 40 karakter sesuai kolomnya. Header `X-Request-Id` boleh sampai 64 karakter.
    - Dua `PUT` bersamaan dengan `If-Match` yang sama: yang kalah dijawab `VERSION_CONFLICT` tanpa `currentVersion`. Hibernate melaporkan UPDATE berversi yang tidak mengenai baris sebagai "no natively generated values", karena `updated_at` dibaca balik lewat RETURNING. Handler galat menerjemahkannya ke 409. Celah ini sudah ada sejak M1.
    - Kunci `Idempotency-Key` yang lebih dari 80 karakter dijawab `VALIDATION_FAILED`. Hash permintaan = SHA-256 dari metode, jalur, dan body yang sudah di-parse menjadi DTO, sehingga spasi dan urutan kunci JSON tidak berpengaruh.
30. **Urutan `GET /pairings/{id}/candidates`:**
    1. Kru yang layak (`eligible`, tanpa `ERROR`) didahulukan.
    2. Kru kokpit diurutkan menurut sisa batas jam terkecil di antara tiga jendela: 7 hari (atau minggu kalender) yang berakhir di akhir pairing, bulan kalender, dan tahun kalender. Sisa dihitung setelah pairing itu ditambahkan; sisa terbanyak di depan.
    3. Kru kabin, yang tidak punya batas jam, dan kru dengan sisa yang sama diurutkan menurut `employeeNo`.

    PRD 13.4 tidak menyebut urutan. Disetujui pemilik proyek pada 2026-12-21.
31. **Konfigurasi aturan:**
    - **Bean `RuleSettings`** (`RulesConfig`, zona kalender, `RuleEngine`) didefinisikan sebagai tipe di `roster-persistence` dan dibangun oleh `roster-api` dari `roster.rules.*`, `roster.duty.*`, dan `roster.calendar-zone`. Dengan begitu seeder di persistence memakai bean yang sama tanpa bergantung pada API.
    - **`roster.duty.*` tetap diikat lewat `RosterProperties`**, karena detail pairing juga memakainya.
32. **Seed tahap 3:**
    - **Diperiksa `RuleEngine` langsung,** bukan lewat service penugasan API. Snapshot dimuat sekali lewat `RuleInputLoader`, lalu tiap calon diuji di memori dengan `.with(...)` dan `crewScope` kru itu. Calon diterima hanya bila tidak ada pelanggaran apa pun. Bila tidak ada calon yang lolos, atau roster akhir masih memuat `ERROR`, seed gagal dengan pesan yang menyebut kru dan pelanggarannya.
    - **Pilihan calon:** posisi demi posisi dan slot demi slot, pada pairing reguler berindeks mod 5 bernilai 0, 1, atau 2 (22 pairing, 132 kursi). Yang dipilih adalah kru non-skenario dengan jam terbang seed terkecil; bila sama, `employeeNo` terkecil.
    - **Dua angka seed M1 dan M2 diubah,** karena keduanya membuat keadaan awal PRD 19 mustahil:
      - Masa berlaku kredensial seed sekarang 2 tahun sebelum `valid_until`, sebelumnya 1 tahun. Dengan 1 tahun, kredensial yang berakhir setelah Januari 2028 baru berlaku di tengah periode 2027-01 dan gagal R10.
      - Jeda pairing menginap minimal 10 jam 45 menit, sebelumnya 10 jam. Dengan 10 jam, istirahat kabin hanya 8 jam 15 menit dan memicu `REDUCED_REST_USED`.

      PRD tidak menyebut kedua angka itu. Seed bukan migrasi, jadi aturan Flyway tidak terlanggar.
    - **`DemoDataSeeder.seed(RuleSettings)`** menyeed dengan batas tertentu. Dipakai tes yang menjalankan aplikasi dengan batas yang diturunkan; seed dirancang untuk nilai PRD 10.
33. **`RuleInputLoader`:**
    - **Jendela pemuatan** dimulai 1 Januari tahun periode (zona kalender) dikurangi 7 hari dan berakhir sehari setelah tanggal akhir periode.
    - **Dengan `crewScope` kosong** dimuat semua kru aktif, ditambah kru tidak aktif yang punya penugasan di jendela itu, serta semua pairing aktif periode. **Dengan `crewScope` terisi** hanya kru itu yang dimuat (termasuk yang tidak aktif, agar R13 dapat melapor), beserta pairing mereka dan pairing yang sedang diusulkan.
    - **Pairing `CANCELLED` dan penugasannya tidak dimuat.**
    - **Jumlah query tetap** (sebelas atau kurang), tanpa N+1.
    - **`RosterSnapshot` mendapat komponen tambahan `airportCodes`,** karena pesan `BASE_MISMATCH` menyebut kode bandara.
34. **Pesan dan bentuk pelanggaran:**
    - **Katalog pesan** ada di `roster-rules` pada `/com/aerodemo/roster/rules/messages_id.properties`, agar tidak bertabrakan dengan `messages_id.properties` API. Kunci `violation.*` di API dihapus. `ASSIGNMENT_OVERLAP` dari exclusion constraint dirender lewat katalog yang sama.
    - **Pelanggaran di JSON** mengikuti contoh PRD 11: `crew: { id, employeeNo, fullName }`, tanpa `params`. `fullName` dibaca API dalam satu query, karena `Violation` PRD 9 tidak membawanya.
    - **Urutan pelanggaran:** `severity`, `employeeNo` (kosong di belakang), `windowStart` (kosong di belakang), `code`, lalu `message`.
    - **Pesan R08** menulis tanggal akhir jendela secara inklusif ("1 Jan 2027 sampai 7 Jan 2027"); `windowEnd` di JSON tetap eksklusif (8 Januari 00:00 WIB).
    - **`LIMIT_NEARLY_REACHED`** hanya dikeluarkan R02 sampai R04, dan ditekan bila jendela yang sama sudah melewati batas. Ini sesuai PRD 10.
    - **`CREW_INACTIVE`** dilaporkan sekali per kru, bukan per penugasan.
35. **Alur penugasan:**
    - **Duplikat diperiksa sebelum engine.** Slot yang sudah terisi, atau kru yang sudah ada di pairing yang sama, dijawab 409 `DUPLICATE_RESOURCE` sebelum langkah 4 PRD 13.5. Tanpa ini, kru yang sama dua kali di satu pairing akan dilaporkan sebagai `ASSIGNMENT_OVERLAP` pairing dengan dirinya sendiri. Constraint database tetap menjadi penentu saat terjadi balapan.
    - **`DELETE /assignments/{id}` tidak menjalankan engine.** Menghapus penugasan tidak menambah pelanggaran (properti 3 PRD 20, diuji jetCheck), sehingga tidak ada yang perlu ditolak.
    - **`PUT /pairings/{id}/legs` dan `PUT /flights/{id}`** memvalidasi ulang semua kru di pairing itu sesudah span di-flush; `ERROR` dijawab `PAIRING_INVALID` dengan `violations`.
36. **`GET /roster-periods/{id}/violations`:**
    - **Penyaringan ke periode.** Snapshot menjangkau hingga awal tahun untuk batas kumulatif, jadi pelanggaran yang menyebut pairing hanya dikembalikan bila salah satu pairing itu milik periode. Pelanggaran tanpa pairing dikembalikan bila jendelanya beririsan dengan tanggal periode.
    - **Filter** `severity`, `crewMemberId`, dan `code` digabung dengan AND. `errors` dan `warnings` menghitung daftar yang dikembalikan sesudah filter.
37. **Properti 3 PRD 20** ("menghapus penugasan tidak pernah menambah pelanggaran") ditafsirkan sebagai: bila roster tanpa `ERROR`, menghapus satu penugasan tidak memunculkan kode pelanggaran baru untuk kru mana pun. Pada roster yang sudah ber-`ERROR`, penghapusan bisa menggeser jendela terburuk sehingga perbandingan himpunan tidak bermakna.
38. **Tes konkurensi jam bulanan (`MonthlyLimitConcurrencyIT`)** memakai konteks tes dengan `roster.rules.flight-time.max-calendar-month=PT5H`, agar dua pairing pendek sudah cukup untuk melewati batas. Nilai produksi tetap 110 jam.
39. **`roster.pairing.min-layover-gap` dinaikkan dari 10 jam ke 10 jam 30 menit, dan konsistensinya diperiksa saat start.**
    - **Alasan:** dengan 10 jam, istirahat kokpit di antara dua duty pairing menginap hanya 8 jam 30 menit (10 jam dikurangi lapor 60 menit dan bebas tugas 30 menit). Itu di bawah R06 (9 jam). Pairing dengan jeda minimum jadi lolos aturan pairing, tetapi tidak pernah bisa diisi kru kokpit.
    - **Nilai baru:** 10 jam 30 menit = istirahat kokpit 9 jam + lapor 60 menit + bebas tugas 30 menit. Kabin hanya butuh 9 jam 45 menit (8 jam + 75 menit + 30 menit).
    - **Pemeriksaan saat start:** API menolak start dengan pesan yang menyebut kedua angka bila `min-layover-gap` lebih kecil dari `max(rest.min-cockpit + report-offset-cockpit, rest.min-cabin + report-offset-cabin) + release-offset`. Jadi konfigurasi yang tidak konsisten gagal cepat, bukan muncul sebagai penolakan penugasan.
    - Angka ini parameter penyusunan pairing, bukan angka regulasi; semua angka regulasi tetap seperti PRD 10. Diputuskan pemilik proyek pada 2026-12-21 (mengikuti rekomendasi praktik terbaik).
40. **Transisi status periode (PRD 13.4, 16):**
    - **`If-Match` wajib pada ketiga transisi.** PRD hanya menyebutnya untuk `publish`, tetapi `reopen` dan `archive` juga mengubah baris periode yang punya `@Version`. Tanpa `If-Match`: 428; versi basi: 409 `VERSION_CONFLICT`. Versi diperiksa lebih dulu, baru transisinya; transisi di luar PRD 16 dijawab 409 `STATE_TRANSITION_INVALID`.
    - **Kunci tulis periode** (`PESSIMISTIC_WRITE`) diambil oleh ketiga transisi, sehingga transisi menunggu penulisan penugasan yang memegang kunci baca dan memvalidasi keadaan sesudahnya (PRD 15.1).
    - **`reopen` mengosongkan `published_at` dan `published_by`.** Penerbitan terakhir tetap tercatat di audit `PERIOD_PUBLISHED`. Alasan reopen (5 sampai 200 karakter) dicatat di `after` audit `PERIOD_REOPENED`.
    - **`PERIOD_HAS_ERRORS` hanya memuat pelanggaran penghalang:** `ERROR`, ditambah `COMPLEMENT_INCOMPLETE` bila `publish.require-full-complement` aktif. `WARNING` lain tidak disertakan karena tidak menghalangi.
    - **Idempotensi `publish`:** `request_hash` dihitung dari metode, jalur, dan versi `If-Match`, karena permintaan ini tidak punya body.
    - **`published_at`** dipotong ke mikrodetik (presisi `timestamptz`). `publishedAtEpoch` pada `dedup_key` `ROSTER_PUBLISHED` memakai detik epoch.
41. **`GET /roster-periods/{id}/summary`** berbentuk `{ periodId, status, pairings, slots: { required, filled }, errors, warnings, crew: [ { crewMemberId, employeeNo, fullName, assignments, flightMinutes } ] }`. PRD tidak memberi contoh.
    - `pairings` dan `slots` hanya menghitung pairing `ACTIVE`.
    - `errors` dan `warnings` sama dengan `GET /violations` tanpa filter.
    - `flightMinutes` adalah jam blok leg yang berangkat di dalam tanggal periode (zona kalender).
    - `crew` hanya memuat kru yang punya penugasan, urut `employeeNo`.
42. **`changeReason` pada periode `PUBLISHED` mengikuti tabel galat PRD 12:**
    - Tidak dikirim atau hanya spasi: 409 `PERIOD_NOT_EDITABLE`.
    - Dikirim tetapi kurang dari 5 atau lebih dari 200 karakter: 400 `VALIDATION_FAILED`.
    - M2 menjawab keduanya 400; perilaku ini diubah di M4.
43. **Notifikasi `ASSIGNMENT_CHANGED` (PRD 18.2):**
    - **Penerima:** pembuatan memberi tahu kru baru; penggantian memberi tahu kru lama ("dibatalkan") dan kru baru ("ditugaskan"); penghapusan memberi tahu kru lama. Penggantian ke kru yang sama tidak mengirim notifikasi.
    - **Isi:** judul dan isi menyebut kode pairing, posisi, tanggal mulai pairing (zona kalender), dan alasan perubahan. `payload` berisi `change`, `pairingId`, `periodId`, dan `assignmentId`.
    - Kru tanpa akun dilewati.
44. **Endpoint notifikasi (PRD 13.11):**
    - Menandai dibaca tidak menulis audit: tidak ada di daftar aksi PRD 15.2, dan itu status milik pengguna, bukan data bisnis.
    - `POST /notifications/{id}/read` aman diulang, dan waktu baca pertama dipertahankan. Notifikasi milik pengguna lain dijawab 404.
    - Daftar selalu terbaru dulu; parameter `sort` ditolak.
45. **`/me/schedule` dan `/me/limits` memuat periode `PUBLISHED` dan `ARCHIVED`.** PRD 13.6 menyebut `PUBLISHED`. Namun arsip adalah periode yang sudah terbit lalu dibekukan, dan jam terbangnya tetap dihitung untuk batas bulan dan tahun. Tanpa arsip, sisa jam kru akan terlihat lebih besar dari kenyataan. Daftar dan detail periode untuk kru tetap hanya `PUBLISHED` (PRD 13.4).
46. **Akses jadwal per kru:**
    - **Rentang jadwal:**
      - `from` dan `to` paling panjang 92 hari; lebih dari itu `VALIDATION_FAILED`.
      - Tanpa keduanya, rentangnya bulan berjalan di zona kalender.
      - Hanya `from`: sampai akhir bulan `from`.
      - Hanya `to`: dari awal bulan `to`.
    - **Kru di `/crew-members/{id}/schedule` dan `/limits`.** PRD 13.6 menulis peran A dan S, tetapi tes keamanan wajib PRD 14 butir 4 meminta kru yang membuka jadwal kru lain mendapat 404, bukan 403. Mengikuti pola M1 (kualifikasi, kredensial, absensi):
      - kru boleh memanggil kedua endpoint ini;
      - untuk dirinya sendiri hasilnya sama dengan `/me` (hanya periode terbit);
      - untuk kru lain jawabannya 404.
47. **`/limits` mengembalikan empat batas R01 sampai R04**, termasuk `FLIGHT_TIME_24H` yang tidak ada di contoh PRD. Angkanya dihitung `FlightTimeLimits`, kalkulator yang sama dengan yang dipakai aturan:
    - Jendela 24 jam dan 7 hari berakhir di akhir hari `asOf`, dihitung dengan irisan.
    - Bulan dan tahun kalender dihitung menurut jam berangkat, termasuk penerbangan yang dijadwalkan setelah `asOf`, sama seperti R03 dan R04. Tahun ditambah baseline.
    - `remainingMinutes` bisa negatif bila batas terlampaui.
    - Label berbahasa Indonesia dari `messages_id.properties`.

### Tambahan M5

48. **Satu sumber konfigurasi aturan untuk API dan solver.** `roster.rules.*`, `roster.duty.*`, dan `roster.calendar-zone` pindah ke `roster-persistence/src/main/resources/roster-defaults.yml`, yang di-`spring.config.import` oleh kedua aplikasi. Pembuat bean `RuleSettings` dan pemeriksaan konsistensinya pindah ke `RuleSettingsConfig` di persistence. Solver dan API tidak mungkin memakai angka berbeda (CLAUDE.md aturan 4); variabel lingkungan tetap bisa menimpa keduanya.
49. **Indeks unik parsial `ux_solver_runs_active_period` (V11)**: paling banyak satu run `QUEUED` atau `RUNNING` per periode. Pemeriksaan di service menjawab `SOLVER_RUN_ACTIVE`; indeks ini pagar saat dua permintaan balapan, dan pelanggarannya juga diterjemahkan ke `SOLVER_RUN_ACTIVE`.
50. **Indeks unik parsial `ux_swap_requests_open_assignment` (V11)**: satu penugasan hanya bisa ditawarkan di satu tukar jadwal yang masih terbuka. Permintaan kedua dijawab 409 `DUPLICATE_RESOURCE`. PRD tidak mengatur, tetapi dua permintaan terbuka atas penugasan yang sama tidak mungkin keduanya disetujui.
51. **Kolom baru `swap_requests.requester_crew_member_id` dan FK `ON DELETE CASCADE` (V12).** Penyimpangan skema dari PRD 7.6:
    - **Kolom pemohon.** PRD hanya menyimpan `requester_assignment_id`. Sesudah tukar disetujui, penugasan itu milik target, sehingga pemohon tidak lagi bisa diturunkan dari penugasan. Daftar "tukar jadwal saya", notifikasi keputusan, dan pemeriksaan pihak membutuhkan pemohon yang tetap. Baris lama diisi dari penugasannya, lalu kolom dibuat `NOT NULL`, dengan indeks `(requester_crew_member_id, status)`.
    - **CASCADE.** `requester_assignment_id` dan `counter_assignment_id` sebelumnya `RESTRICT`, sehingga penugasan dengan riwayat tukar tidak pernah bisa dihapus. Riwayat tetap ada di audit.
    - **Penghapusan penugasan selama tukar masih terbuka** dijawab 409 `STATE_TRANSITION_INVALID`, supaya permintaan yang sedang berjalan tidak hilang diam-diam. Scheduler menolak permintaannya dulu.
52. **Jendela tujuh hari solver mengikuti `roster.rules.flight-time.week-mode`.** Untuk `ROLLING_7_DAYS` dipakai jendela bergulir seperti R02 (diawali tiap keberangkatan); untuk `CALENDAR_WEEK` dipakai ember minggu kalender Senin sampai Minggu di zona kalender. PRD 17.3 hanya menyebut jendela bergulir.
53. **`stats.unfillablePairings` berbentuk `[ { pairingId, code } ]`** agar scheduler bisa langsung menampilkan kode pairing. PRD 17.5 hanya menyebut namanya.
54. **Pesan `INFEASIBLE`** berbahasa Indonesia dan menjelaskan langkah berikutnya: penugasan terkunci sudah saling bertentangan, periksa pelanggaran periode, lalu jalankan ulang.
55. **Worker solver memakai JDBC, bukan JPA, untuk antrean dan hasil** (`SolverRunStore`). Klaim `FOR UPDATE SKIP LOCKED`, heartbeat, penyimpanan hasil `WHERE status = 'RUNNING'`, dan pemulihan adalah pernyataan SQL pendek; tanpa konteks persistensi tidak ada entitas basi yang bisa menimpa pembatalan.
56. **Audit oleh worker dan job memakai pelaku `system`** (`actor_user_id` kosong, `actor_username = 'system'`): `SOLVER_RUN_COMPLETED`, `SWAP_EXPIRED`.
57. **Pemeriksaan runtime OR-Tools di Windows.** OR-Tools 9.15 crash secara native bila `msvcp140.dll` di direktori JDK lebih tua dari 14.40 (contoh: JDK 21 dengan runtime 14.36). `OrToolsNative` membaca versi berkas itu sebelum memuat pustaka:
    - Worker gagal start dengan pesan jelas, bukan crash JVM.
    - Tes yang memakai OR-Tools dilewati (assumption) di Windows dengan runtime lama. CI di Linux menjalankan semuanya. Diputuskan pemilik proyek pada 2026-12-22.
    - Karena itu cakupan `roster-solver` di Windows tidak representatif. Profil Maven `windows-coverage-warn-only` (aktif otomatis di Windows, hanya di modul itu) membuat pemeriksaan JaCoCo cukup memberi peringatan. Di Linux dan CI ambang 70 persen tetap ditegakkan.
58. **`POST /solver-runs/{id}/accept`:**
    - **Respons** `{ created: [ { suggestionId, assignmentId } ], rejected: [ { suggestionId, code, violations[] } ], removedAssignmentIds: [] }`.
    - **Kode penolakan:** `SLOT_TAKEN`, `CREW_TAKEN`, `PAIRING_CANCELLED` (pairing dibatalkan sesudah run), `RULE_ERROR`.
    - **`lockExisting=false`:** penugasan `SOLVER` lama di periode itu yang tidak berasal dari run ini dihapus dalam transaksi yang sama, karena run tersebut menyusun ulang slot-slot itu. `MANUAL` dan `SWAP` tidak disentuh.
    - **Satu audit `SOLVER_RUN_ACCEPTED`** berisi id penugasan yang dibuat dan yang dihapus, bukan satu audit per penugasan.
    - Periode wajib `DRAFT` dan run wajib `SUCCEEDED`; selain itu `PERIOD_NOT_EDITABLE` atau `STATE_TRANSITION_INVALID`.
59. **`violations[]` pada `GET /solver-runs/{id}/suggestions`** dihitung dari snapshot terkini ditambah semua usulan, dengan id usulan sebagai `assignmentId`. Dengan begitu, pelanggaran yang muncul karena perubahan sesudah run terlihat sebelum diterima.
60. **Pengajuan cuti:**
    - **Tumpang tindih dengan absensi, atau dengan pengajuan `PENDING` milik kru sendiri,** dijawab `VALIDATION_FAILED`. PRD hanya menyebut absensi; dua pengajuan menunggu untuk hari yang sama hanya membingungkan scheduler.
    - **`conflicts[]`** diisi aturan R11 engine pada snapshot ditambah absensi bayangan. Hanya ada di respons pembuatan dan detail; daftar tidak menghitungnya agar tetap ringan.
    - **Filter `crewMemberId` oleh kru** dijawab 400, bukan diabaikan diam-diam.
61. **Absensi yang berasal dari cuti tidak bisa dihapus** lewat `DELETE /crew-members/{id}/absences/{absenceId}` (409 `STATE_TRANSITION_INVALID`). Absensi itu milik keputusan cuti; jejaknya harus tetap utuh.
62. **Galat tukar jadwal hanya memuat pelanggaran yang melibatkan penugasan yang ditukar.** Dry-run engine dijalankan pada snapshot lengkap kedua kru; pelanggaran lama yang tidak berhubungan dengan pertukaran tidak menghalangi dan tidak dilaporkan.
63. **Pihak tukar jadwal yang memakai aksi pihak lain** (contoh: pemohon memanggil `accept`) mendapat 403 `FORBIDDEN`. Kru yang bukan pihak tetap mendapat 404, sesuai PRD 14.
64. **Tukar jadwal yang lewat `expiresAt` ditolak saat aksi** (409 `STATE_TRANSITION_INVALID`) walau job `swap-expiry` belum berjalan. Tanpa ini, ada jendela hingga 10 menit di mana permintaan kedaluwarsa masih bisa disetujui.
65. **Penugasan yang sudah berpindah tangan saat `approve`** (contoh: scheduler mengganti kru pada penugasan itu) dijawab 422 `SWAP_ILLEGAL` dengan `violations` kosong, dan status tetap. Persetujuan tidak boleh memindahkan penugasan dari kru yang tidak meminta.
66. **Notifikasi tukar jadwal yang disetujui hanya `SWAP_DECIDED`** ke kedua kru, tanpa `ASSIGNMENT_CHANGED` tambahan, agar kru tidak menerima dua notifikasi untuk satu kejadian. `ROSTER_PUBLISHED` dan `ASSIGNMENT_CHANGED` tetap seperti M4.
67. **Kontrak beku:**
    - **Ekstensi `x-roles`** pada tiap operasi OpenAPI, dibaca dari `@PreAuthorize`. Frontend bisa menyembunyikan aksi yang tidak boleh dipakai peran itu tanpa menyalin matriks PRD 14.
    - **`contract.yml`** memakai `oasdiff/oasdiff-action/breaking` (GitHub Action, bukan dependensi build) dengan `fail-on: ERR`, tanpa mengunggah spesifikasi ke luar CI.
    - **Koleksi Postman dan berkas `.http`** dibuat dari `openapi.json`; kata sandi demo tidak ditulis di repo.
    - **Job `credential-reminders`** (PRD 18.3) ditunda ke M6 bersama fitur kredensial; tiga job lain sudah berjalan di M5 dengan advisory lock.
68. **Migrasi `V13__suggestion_pairing_cascade.sql`:** FK `solver_suggestions.pairing_id` menjadi `ON DELETE CASCADE`. Dengan `RESTRICT` dari V6, pairing yang pernah diberi usulan oleh solver tidak bisa dihapus lagi. Padahal PRD 13.5 hanya melarang penghapusan bila masih ada penugasan, sehingga API menjawab 500. Ditemukan saat pemeriksaan compose M5. Usulan untuk pairing yang sudah tidak ada memang tidak bisa diterima, sedangkan run dan auditnya tetap ada.
69. **Kru cadangan di seed (M6, keputusan pemilik proyek):** 19 kru tambahan, AD-1031 sampai AD-1049. Rinciannya 4 purser, 2 captain, 3 first officer, dan 10 pramugari/pramugara, sehingga total kru menjadi 49, bukan "sekitar 30" seperti PRD 3. Tanpa mereka, solver menyisakan sekitar 15 kursi kosong di luar T7, sehingga alur demo "solver, lalu terbit" tidak bisa selesai.
    - **Tanpa penugasan awal dan tanpa cuti acak.** Keadaan awal PRD 19 (skenario T1 sampai T8, penugasan awal, dan absensi) tidak berubah.
    - **Data acak dari `Random(20270131)` tersendiri**, sehingga urutan `Random(20270101)` untuk kru inti tidak bergeser.
    - **Cara menentukan jumlah:** probe solver 8 thread selama 120 detik. Batas minimal yang hanya menyisakan T7 adalah 4 purser, 1 captain, 2 first officer, dan 8 pramugari/pramugara. Satu kru kokpit tambahan per posisi dan dua kru kabin lagi menjadi margin untuk run yang lebih pendek.
    - **Bukti:** `SeedSolverIT` menjalankan run dengan bawaan API (60 detik, 4 thread). Semua kursi terisi kecuali enam kursi T7.
70. **`SolverWorkerIT` tetap 20 detik dengan satu thread** dan hanya memeriksa T7 sebagai satu-satunya pairing yang tidak bisa diisi. Pada setelan sekecil itu, CP-SAT belum mendekati optimum (sekitar 75 kursi kosong), jadi janji "terisi penuh" diuji di `SeedSolverIT` dengan setelan yang realistis.
71. **Pengingat kredensial (PRD 18.2):**
    - **Hanya kredensial terbaru per jenis.** Kredensial lama yang sudah diganti kredensial dengan `validUntil` lebih akhir tidak diingatkan lagi.
    - **Ambang terdekat saja.** Bila beberapa ambang terlewati sekaligus (job sempat mati, atau kredensial dimasukkan terlambat), hanya ambang terkecil yang masih berlaku yang dikirim, bukan tumpukan 30, 14, dan 7 hari sekaligus.
    - **Ambang 0 berarti kedaluwarsa:** dikirim saat `validUntil` sudah lewat, dengan kalimat "sudah tidak berlaku".
    - **Kru nonaktif tidak diingatkan.**
    - **Ambang dibaca dari `roster.jobs.credential-reminder-thresholds`** (bawaan `[30, 14, 7, 0]`); jadwal job dari `roster.jobs.credential-reminders-cron` (bawaan 02:00 WIB).
72. **Definisi kolom `GET /reports/workload`** (PRD 13.12 hanya menyebut nama kolom). Dihitung atas penugasan di pairing periode itu, berapa pun status periodenya:
    - **`flightMinutes`:** jumlah blok leg.
    - **`dutyDays`:** tanggal kalender WIB yang tersentuh `[report, release)` suatu duty.
    - **`fdpMinutes`:** jumlah FDP tiap duty, dengan kalkulator duty dari rule engine.
    - **`layoverNights`:** pergantian tanggal antara release satu duty dan report duty berikutnya di dalam pairing yang sama, yaitu malam di luar base.
    - **`daysOff`:** hari periode tanpa duty dan tanpa absensi.
    
    Statistik per posisi:
    - `stdDev` adalah simpangan baku populasi, dibulatkan dua desimal.
    - Semua kru aktif ikut dihitung, termasuk yang tanpa penugasan (nilainya 0), karena kru tanpa jam terbang adalah bagian dari ketimpangan beban.
73. **iCal `GET /me/schedule.ics` (PRD 18.1):**
    - **Isi:** penugasan pada periode `PUBLISHED` dan juga `ARCHIVED` (PRD hanya menyebut `PUBLISHED`), sama seperti `/me/schedule`, karena roster yang diarsipkan tetap jadwal yang sudah diterbitkan. Absensi ikut sebagai acara sehari penuh, dengan `DTEND` eksklusif (hari terakhir ditambah satu).
    - **Rentang:** bila `from` dan `to` kosong, bawaannya bulan kalender berjalan (PRD hanya memberi batas 366 hari).
    - **Ringkasan:** kode posisi `CPT`, `FO`, `PUR`, `FA`, mengikuti contoh `FO` di PRD.
    - **UID:**
      - duty: `<assignmentId>-d<dutyNo>@aerodemo.example`;
      - absensi: `<absenceId>@aerodemo.example`.
      
      Keduanya stabil antar-ekspor.
    - **`DTSTAMP`:** dari `Clock` yang disuntik.
    - **ical4j 4.x:** `new VEvent()` menambah `DTSTAMP` dari jam sistem, jadi dipakai `new VEvent(false)`.
74. **Metrik (PRD 21.1):**
    - **`roster.validation.duration`:**
      - `scope=crew`: validasi penugasan, termasuk dry-run;
      - `scope=period`: validasi seluruh periode;
      - `scope=swap`: pemeriksaan tukar jadwal, lewat `RuleValidationPort.validateSwap`, metode baru dengan perilaku yang sama.
    - **`roster.assignments.created`:** dicatat sesudah commit, sehingga permintaan yang di-rollback tidak terhitung.
    - **`roster.api.conflicts`:**
      - `version` untuk `VERSION_CONFLICT`;
      - `overlap` untuk pelanggaran exclusion constraint PostgreSQL (`23P01`);
      - `duplicate` untuk `DUPLICATE_RESOURCE` lainnya.
    - **`roster.jobs.executed`:** tag `outcome` bernilai `done`, `skipped` (advisory lock dipegang instans lain), atau `failed`.
    - **`roster.solver.runs`** dan **`roster.solver.run.duration`** ditandai status akhir. Run yang dibatalkan di tengah jalan tercatat `CANCELLED`.
    - **Akses:** `/actuator/prometheus` di API hanya untuk `ADMIN`. Di worker, endpoint ini ada di port 8081, yang tidak dibuka keluar jaringan compose.
    - **Dependensi:** `micrometer-registry-prometheus` versinya dari BOM Boot. Micrometer sudah ada di PRD 4.
75. **`POST /admin/demo-data/reset` (PRD 13.12):**
    - **Aktif hanya bila `roster.demo.reset-enabled=true`**, yaitu di profil `demo` dan `test`. Selain itu endpoint menjawab 404, seolah tidak ada, sesuai "hanya aktif pada profil demo". Tag OpenAPI-nya `ops`.
    - **Proses:** semua tabel aplikasi di-`TRUNCATE`, lalu seed dimuat ulang dalam satu transaksi.
    - **Sesi:** semua sesi berakhir, karena akun dibuat ulang dengan id baru.
    - **Penjadwalan:** dipanggil tiap malam pukul 02:30 WIB oleh `demo-reset.yml`.
76. **`DemoScenarioIT`** menjalankan skenario PRD 3 lewat HTTP pada periode baru 2027-02. Langkah worker dimainkan lewat `SolverRunStore`, karena modul API tidak memuat OR-Tools. Solver sungguhan dibuktikan oleh `SeedSolverIT` dan oleh jalan manual di compose.
77. **Contoh nomor kru baru di OpenAPI, `.http`, Postman, dan tes diganti dari `AD-1031` ke `AD-1100`.** `AD-1031` sekarang dipakai kru cadangan, sehingga contoh pembuatan kru akan bentrok `DUPLICATE_RESOURCE`.
78. **Rantai rilis (PRD 22.3):**
    - **Trivy:** `aquasecurity/trivy-action` dipatok ke SHA commit v0.36.0, bukan tag, karena tag action ini pernah dipindah dalam insiden rantai pasok. Gagal hanya pada `CRITICAL` yang sudah punya perbaikan.
    - **`images.yml`:** memindai image yang sama dengan yang didorong ke GHCR. Image diberi tag `main`, `sha-<pendek>`, dan untuk tag `v*` juga `X.Y.Z`, `X.Y`, dan `latest`.
    - **`release.yml`:** memakai `gh` bawaan runner.
    - **`demo-reset.yml`:** dilewati tanpa gagal selama secrets `DEMO_BASE_URL` dan `DEMO_ADMIN_PASSWORD` belum diisi.
79. **Kata sandi demo publik ditulis di README** (keputusan pemilik proyek). Nilainya khusus demo publik, berbeda dari `.env` lokal, dan tidak memberi akses ke apa pun selain data fiktif yang direset tiap malam.
80. **Image juga untuk `linux/arm64`, dan HTTPS opsional lewat Caddy di `compose.demo.yaml`** (pasca-M6, untuk demo publik di VM ARM gratis seperti Oracle Cloud Always Free):
    - **Build:** tahap build Maven berjalan di platform builder (`--platform=$BUILDPLATFORM`), karena jar tidak bergantung platform; OR-Tools membawa library native `linux-aarch64`. Hanya tahap runtime yang dibuat per platform, lewat QEMU di `images.yml`.
    - **Trivy** memindai varian amd64. Varian arm64 memakai jar dan base image yang sama untuk platformnya.
    - **Uji lokal:** image arm64 di bawah emulasi menjalankan migrasi, seed, dan satu run solver hingga `SUCCEEDED`.
    - **Caddy** (profil `https`) mengurus sertifikat Let's Encrypt, membuang `X-Forwarded-For` kiriman klien, dan menulis alamat klien yang asli. Karena itu API di belakangnya boleh memercayai header itu (`ROSTER_SECURITY_TRUSTFORWARDEDHEADERS=true`), asalkan port 8080 hanya terikat ke loopback. Tanpa itu, semua pengunjung berbagi satu bucket pembatas laju milik proxy.
    - **Uji lokal pengaman ini:**
      - langsung ke API dengan XFF berbeda: tidak ada 429;
      - lewat Caddy dengan XFF palsu: permintaan login ke-11 dibalas 429.
81. **Rilis v1.0.0 dengan demo publik sesuai permintaan** (keputusan pemilik proyek; menyimpang dari butir PRD 24 "URL publik hidup" dan "reset data malam terjadwal"). Pemilik tidak punya kartu kredit untuk hosting gratis permanen.
    - **Cara jalan:** demo berjalan dari mesin pemilik lewat Cloudflare quick tunnel (profil `tunnel`), dengan HTTPS dan alamat `*.trycloudflare.com` yang berganti setiap kali dinyalakan.
    - **Di README:** tertulis "hubungi pemilik untuk tautan".
    - **Pembatas laju:** `ROSTER_SECURITY_TRUSTFORWARDEDHEADERS` tetap `false`, karena Cloudflare menambahkan ke `X-Forwarded-For` kiriman klien alih-alih menggantinya. Semua pengunjung jadi berbagi satu bucket pembatas laju; untuk demo per sesi, itu cukup.
    - **Reset:** dilakukan manual lewat endpoint reset.
    - **Ke depan:** penerapan permanen (profil `https`) tetap terdokumentasi untuk nanti.
82. **Kontrak v1.1.0 untuk tukar jadwal dari antarmuka kru** (keputusan pemilik proyek, fase 2 frontend). Kontrak v1.0.0 tidak cukup: `/me/schedule` tidak memuat id penugasan, kru tidak boleh melihat rekan, dan respons swap hanya berisi id. Tambahannya aditif dan tanpa migrasi:
    - `ScheduleItem.assignmentId`;
    - `GET /me/swap-options`;
    - ringkasan pihak dan penugasan di `SwapRequestResponse`. Ringkasan ini tidak ikut masuk jejak audit `SWAP_REQUESTED`, yang tetap berisi id saja.
83. **`GET /me/swap-options` melonggarkan butir PRD 14 "kru lain = 404" secara sempit.** Kru melihat rekan aktif berposisi sama, hanya nomor, nama, kode pairing, dan rentang waktu penugasan di periode `PUBLISHED` yang sama. Kredensial, batas jam, absensi, dan periode lain tetap tertutup.
    - Penugasan rekan yang berangkat kurang dari `roster.swap.min-notice` lagi tidak ditawarkan, karena `POST /swap-requests` pasti menolaknya.
    - Endpoint ini tidak menjalankan aturan. Kelayakan tetap diputuskan `POST /swap-requests` (`SWAP_ILLEGAL`), sehingga satu permintaan tidak memicu dry-run untuk setiap rekan.
84. **Kandidat untuk slot terisi (v1.2.0).** PRD 13.4 hanya menyebut kandidat untuk slot kosong, sehingga dialog Ganti di frontend tidak punya petunjuk kelayakan. `GET /pairings/{id}/candidates` mendapat parameter opsional `slotNo`.
    - Pada slot terisi, dry-run memakai cara `PUT /assignments/{id}`: penugasan penghuni dikeluarkan dari snapshot dan diganti kandidat (`RuleValidationPort.candidates` menerima `replacedAssignmentId`). Hasilnya sama dengan putusan `PUT` untuk kru itu, dan dijaga `PairingIT`.
    - Tanpa `slotNo` perilakunya tidak berubah, jadi klien lama aman. `slotNo` di luar 1 sampai jumlah komplemen dibalas 400, bukan daftar kosong, supaya salah ketik tidak terlihat seperti "tidak ada kandidat".
85. **Urutan audit bisa dibalik (v1.2.0).** `GET /audit-events` mendeklarasikan `sort` lewat `PageQuery` bersama, tetapi daftar kolom yang boleh kosong, sehingga setiap nilai ditolak. Parameter tidak dihapus karena kontrak hanya boleh bertambah. Kini hanya `occurredAt` (asc atau desc) yang diterima; bawaan tetap terbaru dulu. Arah urutan masuk ke SQL sebagai kata kunci tetap, bukan teks dari permintaan.
86. **Rekan sepenerbangan di jadwal kru (v1.3.0) melonggarkan butir PRD 14 "kru lain = 404" secara sempit** (keputusan pemilik proyek, 26 Desember 2026). Kru perlu tahu dengan siapa ia bertugas, tetapi matriks akses PRD membatasi roster terbit pada "milik sendiri". `ScheduleItem.crewmates` memuat rekan lain di pairing yang sama, sejalan dengan butir 83:
    - **Isinya hanya posisi, nomor pegawai, dan nama.** Tanpa `crewMemberId`, karena kru tidak punya endpoint yang bisa memakainya. Bandara asal, tanggal masuk, jadwal, batas jam, kredensial, dan absensi rekan tetap tertutup; `/crew-members/{rekan}/schedule` tetap 404 bagi kru.
    - **Hanya pairing yang sudah ada di jadwal itu.** Untuk kru, artinya periode `PUBLISHED` atau `ARCHIVED`; rekan di periode `DRAFT` tidak terlihat.
    - **Tidak masuk iCal.** Berkas `.ics` sering disinkronkan ke layanan kalender pihak ketiga, jadi nama rekan tidak ikut keluar dari aplikasi.
    - **Urutan:** posisi (`CAPTAIN`, `FIRST_OFFICER`, `PURSER`, `FLIGHT_ATTENDANT`), lalu nomor pegawai. Dijaga `ScheduleIT` dan `IcalExportIT`.
87. **Ekspor CSV roster (v1.4.0) menambah endpoint yang tidak ada di PRD** (keputusan pemilik proyek, 27 Desember 2026). Scheduler perlu membawa roster ke spreadsheet. `GET /reports/roster.csv?periodId=` hanya untuk ADMIN dan SCHEDULER, berdampingan dengan `/reports/workload`:
    - **Satu baris per penugasan** di pairing aktif periode itu. Slot kosong tidak ikut; pairing batal tidak ikut, sama seperti rule engine. Kru nonaktif tetap muncul bila memang ditugaskan.
    - **Kolom:** kode pairing, lapor, bebas tugas, rute, tipe pesawat, posisi, nomor pegawai, nama, menit terbang. Lapor dan bebas tugas adalah duty pertama dan terakhir dari `DutyCalculator` untuk kelompok peran slot, jadi sama dengan kartu duty dan laporan beban kerja. Judul kolom dan nama posisi dari `messages_id.properties`.
    - **Waktu lokal** (`yyyy-MM-dd HH:mm` dalam `calendar-zone`), bukan UTC, karena berkas ini dibaca orang. Ini pengecualian sengaja dari konvensi waktu PRD 12 yang berlaku untuk JSON.
    - **Format:** RFC 4180 dengan pemisah koma, baris CRLF, dan BOM UTF-8 agar spreadsheet membaca nama dengan benar. Sel yang diawali `=`, `+`, `-`, `@`, tab, atau CR diberi awalan apostrof supaya tidak dijalankan sebagai rumus (CSV injection).
    - **Semua status periode** boleh diekspor, termasuk `DRAFT`, karena scheduler sudah melihat seluruhnya di aplikasi.
    - **Urutan:** waktu lapor, kode pairing, posisi, lalu nomor pegawai. Dijaga `RosterCsvExportIT` dan `CsvWriterTest`.
88. **Label posisi kabin diseragamkan menjadi "Pramugari/a" (v1.4.1)** (keputusan pemilik proyek, 27 Desember 2026). `position.FLIGHT_ATTENDANT` di `messages_id.properties` semula "Awak kabin", sedangkan aplikasi web menulis "Pramugari/a". Label ini dipakai kolom Posisi di CSV roster (butir 87) dan teks notifikasi penugasan dan tukar jadwal, jadi keduanya kini sama dengan aplikasi web. Kode enum `FLIGHT_ATTENDANT` dan kontrak API tidak berubah. Teks notifikasi disimpan saat dibuat, sehingga notifikasi lama tetap bertuliskan "Awak kabin". Dijaga `RosterCsvExportIT` dan `PublishedChangesIT`.
89. **Peran pelaku dicatat di jejak audit (v1.5.0)** (keputusan pemilik proyek, 29 Desember 2026). PRD 7.7 hanya menyalin `actor_username`. Kolom baru `audit_events.actor_role` (migrasi `V14`, nilai `ADMIN`, `SCHEDULER`, `CREW`, atau kosong) menyalin peran pelaku **saat aksi dicatat**, sama seperti username, karena admin bisa mengubah peran pengguna lewat `PATCH /users/{id}` dan jejak harus tetap menunjukkan peran yang dipakai saat itu. Aturannya:
    - **Pengguna yang masuk:** peran akunnya saat itu.
    - **Login gagal:** peran akun yang dicoba, karena akunnya dikenal walau tanpa `actor_user_id`.
    - **Proses sistem** (swap kedaluwarsa, worker solver) **dan pemakaian ulang refresh token:** kosong.
    - **Kejadian sebelum v1.5.0:** kosong. Tabelnya hanya-tambah, jadi baris lama tidak diisi ulang; mengisinya dari peran sekarang juga bisa mencatat peran yang salah.

    Kontrak bertambah `AuditEvent.actorRole` (tidak dikirim bila kosong) dan filter `actorRole` di `GET /audit-events`; nilai di luar enum dibalas 400. Dijaga `AuditIT`, `SwapExpiryIT`, `SolverWorkerIT`, `JdbcStoresIT`, dan `FlywayMigrationIT`.

## Keputusan pendukung (bukan penyimpangan)

- **Aturan ArchUnit hidup di test jar `roster-rules`** (`com.aerodemo.roster.architecture.ArchitectureRules`) dan dipakai ulang oleh `roster-api` dan `roster-solver`. Mekanisme test jar ini nanti juga dipakai untuk builder PRD 20 (`CrewBuilder`, `SnapshotBuilder`, dan seterusnya).
- **Tiap aturan punya tes negatif dengan kelas fixture pelanggar** (`ArchitectureRulesTest`). Selama modul masih kosong, aturan memakai `allowEmptyShould(true)`, jadi tes negatif inilah yang membuktikan aturan benar-benar menangkap pelanggaran.
- **Flyway aktif di API dan solver.** Advisory lock PostgreSQL membuat migrasi bersamaan aman, sehingga urutan start keduanya tidak penting dan solver tidak gagal `ddl-auto=validate` karena skema belum ada.
- **Tes penerbitan di M4** memakai dua cara:
  - **`cancelUnfilledPairings()`:** membatalkan pairing yang belum penuh lewat SQL, sehingga seed 2027-01 bisa terbit tanpa solver.
  - **`PublishConcurrencyIT`:** memegang `SELECT ... FOR SHARE` pada baris periode di transaksi lain, sama seperti penulisan penugasan. Dengan begitu, penantian penerbitan diuji secara deterministik.
