# Panduan demo

Semua langkah di sini bisa dijalankan di Swagger UI (`/swagger-ui.html`): di demo publik, atau lokal lewat `docker compose -f docker/compose.yaml up -d --build`. Data seluruhnya fiktif dan, di demo publik, dikembalikan ke seed setiap malam pukul 02:30 WIB.

## Akun demo

Semua akun memakai kata sandi yang sama.

- **Demo publik:** **`AeroDemo-Publik-2027`**.
- **Lokal:** nilai `ROSTER_DEMO_PASSWORD` di `.env` Anda.

| Nama pengguna | Peran | Catatan |
| --- | --- | --- |
| `admin` | ADMIN | Data master, pengguna, reset demo |
| `scheduler1`, `scheduler2` | SCHEDULER | Dua akun untuk mencoba edit bersamaan (409) |
| `ad-1001` sampai `ad-1049` | CREW | Satu akun per kru, lihat tabel di bawah |

| Nomor kru | Posisi | Peran di demo |
| --- | --- | --- |
| AD-1001 sampai AD-1006 | Captain | Kru inti PRD 19 |
| AD-1007 sampai AD-1012 | First officer | Kru inti PRD 19 |
| AD-1013 sampai AD-1016 | Purser | Kru inti PRD 19 |
| AD-1017 sampai AD-1030 | Pramugari/pramugara | Kru inti PRD 19 |
| AD-1031 sampai AD-1034 | Purser | Kru cadangan (ADR 0002 butir 69) |
| AD-1035 sampai AD-1036 | Captain | Kru cadangan |
| AD-1037 sampai AD-1039 | First officer | Kru cadangan |
| AD-1040 sampai AD-1049 | Pramugari/pramugara | Kru cadangan |

Kru cadangan tidak punya penugasan awal. Solver memakai mereka untuk mengisi kursi yang tidak bisa diisi kru inti tanpa melanggar batas.

## Masuk di Swagger UI

1. Jalankan `POST /api/v1/auth/login` dengan `{ "username": "scheduler1", "password": "<kata sandi demo>" }`.
2. Salin `accessToken` dari respons, klik **Authorize**, lalu tempel token itu.
3. Access token berlaku 15 menit. Sesudah itu, pakai `POST /api/v1/auth/refresh` dengan `refreshToken` dari langkah 1, atau login lagi.

Lima kali login gagal berturut-turut mengunci akun selama 15 menit. Login dibatasi 10 permintaan per menit per alamat IP.

## Skenario utama (PRD 3)

Periode `2027-01` di seed berstatus `DRAFT`, dengan 59 pairing dan 146 penugasan awal.

**Sebagai `scheduler1`:**

1. `GET /api/v1/roster-periods`: salin `id` periode `2027-01`.
2. `GET /api/v1/roster-periods/<id>/summary`: jumlah pairing, kursi yang dibutuhkan dan yang terisi, jumlah pelanggaran, dan jam terbang tiap kru.
3. `GET /api/v1/pairings?periodId=<id>&unfilled=true`: pairing yang masih punya kursi kosong.
4. **Menugaskan dan melihat pelanggaran:** `POST /api/v1/assignments/validate` dengan pairing `P2701-T1-6`, kru AD-1003, posisi `CAPTAIN`, slot 1. Hasilnya `allowed=false` dengan `FLIGHT_TIME_7D_EXCEEDED`, `actual` 31,5, `limit` 30, dan satu kalimat penjelasan. `POST /api/v1/assignments` dengan body yang sama ditolak 422 `ASSIGNMENT_REJECTED` dengan penjelasan yang sama.
5. **Memperbaiki:** `GET /api/v1/pairings/<id T1-6>/candidates?position=CAPTAIN` mengurutkan kapten yang layak lebih dulu. Tugaskan salah satunya: 201.
6. **Solver:** `POST /api/v1/roster-periods/<id>/solver-runs` dengan `{}` (bawaan 60 detik) membalas 202 `QUEUED`.
7. `GET /api/v1/solver-runs/<runId>` sampai `SUCCEEDED`. Di `stats`, `unfillablePairings` hanya berisi `P2701-T7-1`, karena FDP-nya melampaui batas untuk kru siapa pun.
8. `GET /api/v1/solver-runs/<runId>/suggestions` menampilkan usulan per kursi. Lalu `POST /api/v1/solver-runs/<runId>/accept` dengan `{ "mode": "ALL" }`.
9. **T7 tidak bisa diisi:** ambil versinya dari `ETag` `GET /api/v1/pairings/<id T7-1>`, lalu hapus dengan `DELETE /api/v1/pairings/<id T7-1>` dan `If-Match`.
10. **Menerbitkan:** `POST /api/v1/roster-periods/<id>/publish` dengan `If-Match` dari `ETag` periode membalas 200 `PUBLISHED`. Setiap kru yang bertugas menerima notifikasi `ROSTER_PUBLISHED`.

Solver di compose memakai beberapa thread dengan batas waktu. Bila run yang lebih pendek masih menyisakan kursi lain, tambahkan `"timeLimitSeconds": 120`, atau isi sisanya lewat kandidat di langkah 5.

**Sebagai kru (`ad-1003`):**

1. `GET /api/v1/me/schedule?from=2027-01-01&to=2027-01-31`: pairing, duty (lapor, bebas tugas, FDP, jam terbang), leg, dan absensi.
2. `GET /api/v1/me/limits`: sisa jam terbang 24 jam, 7 hari, bulan, dan tahun. Tambahkan `?asOf=2027-01-08` untuk melihat sisa batas pada tanggal itu.
3. `GET /api/v1/me/schedule.ics`: jadwal yang sama sebagai berkas kalender, bisa diimpor ke Google Calendar atau Outlook.
4. `GET /api/v1/notifications?unread=true`: notifikasi yang belum dibaca.

## Skenario emas T1 sampai T8 (PRD 19)

Semua langkah memakai dry-run `POST /api/v1/assignments/validate` sebagai `scheduler1`, dengan body `{ "pairingId": "<id>", "crewMemberId": "<id kru>", "position": "<posisi>", "slotNo": 1 }`. Id pairing diambil dari `GET /api/v1/pairings?periodId=<id>`, dan id kru dari `GET /api/v1/crew-members?q=<nomor>`.

| Skenario | Pairing aksi | Kru dan posisi | Hasil yang diharapkan |
| --- | --- | --- | --- |
| T1 jam terbang 7 hari | `P2701-T1-6` | AD-1003, `CAPTAIN` | `FLIGHT_TIME_7D_EXCEEDED`: 31,5 jam dari batas 30 |
| T2 istirahat kabin dikurangi | `P2701-T2-B` | AD-1017, `FLIGHT_ATTENDANT` | `REDUCED_REST_USED` dan `COMPENSATORY_REST_MISSING`: istirahat berkurang tanpa kompensasi 10 jam |
| T3 medical | `P2701-T3-A` | AD-1007, `FIRST_OFFICER` | `CREDENTIAL_EXPIRING_SOON` (WARNING; medical berakhir 20 Januari 2027) |
| T3 medical | `P2701-T3-B` | AD-1007, `FIRST_OFFICER` | `CREDENTIAL_EXPIRED`: pairing sesudah 20 Januari |
| T4 cuti | `P2701-T4-1` | AD-1009, `FIRST_OFFICER` | `ABSENCE_CONFLICT` (cuti tahunan 12 sampai 14 Januari) |
| T5 type rating | `P2701-T5-1` | AD-1010, `FIRST_OFFICER` | `QUALIFICATION_MISSING` (rating A320 baru berlaku 10 Januari) |
| T6 tumpang tindih | `P2701-T6-B` | AD-1001, `CAPTAIN` | `ASSIGNMENT_OVERLAP` dengan `P2701-T6-A`, yang sudah ia pegang |
| T7 FDP | `P2701-T7-1` | Kru mana pun | `FDP_EXCEEDED`, dan solver melaporkannya sebagai tidak bisa diisi |
| T8 istirahat mingguan | `P2701-T8-7` | AD-1015, `PURSER` | `WEEKLY_REST_MISSING` |

`GET /api/v1/roster-periods/<id>/violations` pada keadaan awal seed tidak berisi `ERROR`, karena pairing aksi dibiarkan kosong.

## Fitur lain

- **Tukar jadwal:**
  1. Login `ad-1003`, lalu `POST /api/v1/swap-requests` untuk salah satu penugasannya, dengan `targetCrewMemberId` seorang kapten lain.
  2. Target menjalankan `POST .../accept`, lalu `scheduler1` menjalankan `POST .../approve`. Penugasan berpindah (`source = SWAP`).
  3. Tukar yang akan menimbulkan `ERROR` ditolak 422 `SWAP_ILLEGAL` beserta `violations`.
- **Cuti:** kru mengajukan `POST /api/v1/leave-requests`, dan `conflicts[]` menunjukkan penugasan yang bertabrakan. Scheduler baru bisa menyetujui setelah penugasan itu dilepas.
- **Perubahan sesudah terbit:** ubah penugasan pada periode `PUBLISHED` dengan `changeReason`. Kru lama dan kru baru masing-masing menerima `ASSIGNMENT_CHANGED`.
- **Edit bersamaan:** `scheduler1` dan `scheduler2` mengubah penugasan yang sama dengan `If-Match` yang sama. Yang kedua mendapat 409 `VERSION_CONFLICT` beserta `currentVersion`.
- **Laporan beban kerja:** `GET /api/v1/reports/workload?periodId=<id>` per kru dan per posisi.
- **Pengingat kredensial:** job harian membuat notifikasi `CREDENTIAL_EXPIRING` 30, 14, 7, dan 0 hari sebelum masa berlaku habis, untuk kru itu dan admin.
- **Jejak audit:** `GET /api/v1/audit-events?periodId=<id>`, terbaru dulu.
- **Metrik:** `GET /actuator/prometheus` sebagai `admin` (perlu token di header `Authorization`).

## Skrip video demo (sekitar 4 menit)

1. **Pembuka (20 detik).** Satu kalimat masalahnya: roster kru harus mematuhi batas jam terbang, tugas, dan istirahat, dan pelanggarannya harus bisa dijelaskan. Lalu tampilkan diagram arsitektur di README.
2. **Login (20 detik).** Swagger UI, login `scheduler1`, lalu Authorize.
3. **Pelanggaran yang menjelaskan diri (60 detik).** Lakukan dry-run T1, dan sorot kalimat `message`, `actual`, dan `limit`. Lalu tunjukkan T3-B atau T6 sebagai contoh jenis aturan lain.
4. **Memperbaiki (30 detik).** Tampilkan kandidat untuk slot yang sama, lalu tugaskan yang layak: 201 beserta `ETag`.
5. **Solver (60 detik).** Minta run, tunjukkan `stats` (kursi kosong, T7 tidak bisa diisi), lalu accept ALL.
6. **Terbit (30 detik).** Hapus T7, lalu publish: 200.
7. **Kru (30 detik).** Login `ad-1003`, lalu tunjukkan `GET /me/schedule`, `GET /me/limits`, dan unduhan `.ics`.
8. **Penutup (10 detik).** Tunjukkan tes, ADR, dan kontrak API beku untuk frontend fase 2.
