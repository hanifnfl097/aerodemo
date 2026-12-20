# ADR 0002: Penyesuaian terhadap PRD fase 1

- Status: diterima (butir 1 sampai 3, 8, dan 9 diputuskan pemilik proyek pada 2026-12-20; butir 4 sampai 7 dibuat saat M0 dan dilaporkan di laporan M0; butir 10 sampai 18 dibuat saat M1 dan dilaporkan di laporan M1)
- Tanggal: 2026-12-20

## Konteks

Membaca PRD secara utuh menemukan beberapa bagian yang bertentangan atau tidak bisa dijalankan apa adanya. CLAUDE.md meminta setiap penyimpangan dicatat beserta alasannya.

## Keputusan

1. **`crew_absences` dibuat di `V3__crew.sql`, bukan `V8`.**
   - Alasan: prompt M1 meminta endpoint absensi (13.3) dan seed absensi, sedangkan bagian 8 menaruh tabelnya di V8 yang baru dibuat di M2.
   - Konsekuensi: kolom `leave_request_id` dibuat di V3 tanpa foreign key, karena `leave_requests` belum ada. FK ke `leave_requests` ditambahkan lewat migrasi baru di M2, setelah tabel itu dibuat.
   - Tabel migrasi di PRD bagian 8 diperbarui saat M1 dikerjakan.
2. **Jarak minimum antar duty dalam satu pairing (PRD 7.4 butir 5) menjadi konfigurasi `roster.pairing.min-layover-gap`, default `PT10H`.**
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

## Keputusan pendukung (bukan penyimpangan)

- **Aturan ArchUnit hidup di test jar `roster-rules`** (`com.aerodemo.roster.architecture.ArchitectureRules`) dan dipakai ulang oleh `roster-api` dan `roster-solver`. Mekanisme test jar ini nanti juga dipakai untuk builder PRD 20 (`CrewBuilder`, `SnapshotBuilder`, dan seterusnya).
- **Tiap aturan punya tes negatif dengan kelas fixture pelanggar** (`ArchitectureRulesTest`). Selama modul masih kosong, aturan memakai `allowEmptyShould(true)`, jadi tes negatif inilah yang membuktikan aturan benar-benar menangkap pelanggaran.
- **Flyway aktif di API dan solver.** Advisory lock PostgreSQL membuat migrasi bersamaan aman, sehingga urutan start keduanya tidak penting dan solver tidak gagal `ddl-auto=validate` karena skema belum ada.
