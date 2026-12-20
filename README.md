# Crew Roster Manager

Crew Roster Manager adalah backend REST API untuk menyusun, memvalidasi, dan menerbitkan roster bulanan pilot dan awak kabin maskapai fiktif **AeroDemo Airways**. Nilai utamanya ada di rule engine: setiap pelanggaran batas jam terbang, jam tugas, dan istirahat dijelaskan dalam satu kalimat yang menyebut aturan, angka batas, dan kru yang terlibat. Proyek ini adalah demo portofolio dengan data fiktif, bukan alat operasional maskapai.

> **Status:** fase 1, milestone M2 (periode, penerbangan, pairing, penugasan manual, audit). Aturan jam terbang, FDP, dan istirahat belum ada: penugasan di M2 hanya diperiksa posisi, slot, dan tumpang tindih waktu. Spesifikasi lengkap ada di [docs/PRD.md](docs/PRD.md).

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

_Diisi di M3._ Aturan R01 sampai R14 mengikuti CASR Part 121 dan kerangka ICAO Annex 6 Part I.

> **Peringatan:** angka batas aturan diambil dari sumber sekunder dan **belum dicocokkan dengan teks regulasi resmi, serta belum ditinjau pilot**. Semua angka hidup di konfigurasi `roster.rules.*` (PRD bagian 10), sehingga bisa dikoreksi tanpa mengubah kode.

## API

Semua jalur diawali `/api/v1`. Kontrak lengkap ada di [docs/api/openapi.json](docs/api/openapi.json) dan di Swagger UI (`/swagger-ui.html`, aktif pada profil `local` dan `demo`).

| Tag | Endpoint | Peran |
| --- | --- | --- |
| `auth` | `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /auth/me` | Publik (login, refresh), semua pengguna |
| `users` | `GET, POST /users`, `GET, PATCH /users/{id}` | ADMIN |
| `reference` | `/airports`, `/aircraft-types`, `PUT /aircraft-types/{id}/complements` | Baca: semua. Ubah: ADMIN |
| `crew` | `/crew-members`, beserta `/qualifications`, `/credentials`, `/absences` | ADMIN ubah, SCHEDULER baca, CREW hanya data sendiri. Absensi: ADMIN dan SCHEDULER |
| `roster-periods` | `GET, POST /roster-periods`, `GET /roster-periods/{id}` | ADMIN dan SCHEDULER; CREW hanya periode `PUBLISHED` |
| `flights` | `GET, POST /flights`, `GET, PUT, DELETE /flights/{id}` | ADMIN dan SCHEDULER |
| `pairings` | `GET, POST /pairings`, `GET, DELETE /pairings/{id}`, `PUT /pairings/{id}/legs`, `GET /pairings/{id}/candidates` | ADMIN dan SCHEDULER ubah; CREW hanya membaca pairing miliknya di periode `PUBLISHED`. Kandidat: SCHEDULER |
| `assignments` | `GET, POST /assignments`, `POST /assignments/validate`, `PUT, DELETE /assignments/{id}` | SCHEDULER (baca: juga ADMIN) |
| `audit` | `GET /audit-events`, `GET /audit-events/{id}` | ADMIN dan SCHEDULER |

Konvensi (PRD 12):
- Galat selalu berbentuk `{ status, code, message, requestId, timestamp, details?, violations?, currentVersion? }`, dengan pesan berbahasa Indonesia. `violations` memuat pelanggaran aturan beserta penjelasannya (`ASSIGNMENT_REJECTED`, `PAIRING_INVALID`).
- Daftar memakai `?page=0&size=20&sort=kolom,asc`, dengan `size` maksimal 200.
- Setiap sumber daya yang bisa diubah mengirim `ETag: "<version>"`. PUT, PATCH, dan DELETE wajib menyertakan `If-Match: "<version>"`; tanpa header dibalas 428, versi basi dibalas 409.
- Header `X-Request-Id` diteruskan atau dibuat, lalu dikembalikan di respons.
- Body lebih dari 1 MB dibalas 413 `PAYLOAD_TOO_LARGE`.
- `POST /assignments` menerima header `Idempotency-Key` (maksimal 80 karakter). Permintaan ulang dengan kunci dan isi yang sama mengembalikan respons tersimpan beserta header `Idempotent-Replayed: true`; kunci yang sama dengan isi berbeda dibalas 422 `IDEMPOTENCY_KEY_REUSED`. Kunci berlaku 24 jam.
- Setiap operasi tulis yang berhasil menambah tepat satu baris di jejak audit (`GET /audit-events`), termasuk login berhasil dan gagal.

**Mencoba di Swagger UI**

1. Buka `http://localhost:8080/swagger-ui.html`.
2. Jalankan `POST /api/v1/auth/login` dengan `{ "username": "scheduler1", "password": "<ROSTER_DEMO_PASSWORD>" }`.
3. Salin `accessToken` dari respons, klik **Authorize**, lalu tempel token itu.
4. Coba `GET /api/v1/crew-members`, lalu `GET /api/v1/auth/me`.
5. Saat access token kedaluwarsa setelah 15 menit, pakai `POST /api/v1/auth/refresh` dengan `refreshToken` dari langkah 2.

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

Data roster di seed: periode `2027-01` (1 sampai 31 Januari 2027, status `DRAFT`) dengan 128 penerbangan dan 59 pairing berbase CGK, tanpa penugasan. Penugasan awal ditambahkan di M3.
- 36 pairing reguler `P2701-001` sampai `P2701-036`: 20 pulang-hari, 12 menginap, dan 4 tiga hari. Semuanya berangkat antara 05:00 dan 20:00 WIB.
- 23 pairing skenario `P2701-T1-1` sampai `P2701-T8-7` untuk skenario emas T1 sampai T8 (PRD 19). Hasil pelanggarannya baru muncul setelah rule engine M3.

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

Tes integrasi (`*IT`) memakai PostgreSQL sungguhan lewat Testcontainers, jadi Docker harus berjalan. `OpenApiContractIT` membandingkan dokumen OpenAPI dengan `docs/api/openapi.json`. Setelah perubahan API yang disengaja, perbarui berkas itu dengan `./mvnw verify -Dopenapi.update=true`, lalu commit hasilnya. Ambang cakupan JaCoCo: `roster-rules` 90 persen baris dan 80 persen cabang; modul lain 70 persen baris.

## Keputusan arsitektur

- [ADR 0001: versi dan hasil pemeriksaan kecocokan](docs/adr/0001-versions.md)
- [ADR 0002: penyesuaian terhadap PRD](docs/adr/0002-prd-adjustments.md)

## Hasil ukur target non-fungsional

_Diukur dan dicatat di M6 (PRD 21.4)._

## Batasan

- Semua data fiktif: maskapai, nama kru, nomor lisensi, dan jadwal.
- Bukan alat operasional maskapai. Aturan disederhanakan: tanpa augmented crew, split duty, perpanjangan FDP, atau aklimatisasi.
- Jam terbang dihitung dari blok terjadwal, bukan jam aktual.

## Pembagian fase

Fase 1 (backend) berakhir dengan kontrak API yang dibekukan. Fase 2 (antarmuka web) hanya memakai kontrak itu. Detail serah terima ada di PRD bagian 24.
