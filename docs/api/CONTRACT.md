# Kontrak API v1 (beku sejak v0.5.0)

Dokumen ini pegangan fase 2 (frontend). Sumber kebenaran tetap `docs/api/openapi.json`, yang
diuji sama dengan kode oleh `OpenApiContractIT`. Dokumen ini merangkum konvensi, endpoint,
kode galat, dan aturan perubahan. Semua data contoh fiktif (AeroDemo Airways).

## 1. Aturan perubahan sesudah beku

1. **Hanya penambahan di `/api/v1`.** Boleh: endpoint baru, kolom respons baru, query
   opsional baru, nilai enum respons baru yang diumumkan di changelog, kode galat baru pada
   endpoint baru.
2. **Perubahan merusak hanya lewat `/api/v2`.** Contoh: menghapus atau mengganti nama jalur,
   kolom, atau nilai enum; menjadikan kolom request wajib; mengubah tipe; mengubah kode status
   sukses; mempersempit peran yang boleh memanggil.
3. **Dijaga CI.** `.github/workflows/contract.yml` menjalankan `oasdiff breaking` antara
   `openapi.json` di cabang tujuan dan di pull request; perubahan tingkat `ERR` menggagalkan PR.
4. **Klien harus toleran.** Abaikan kolom yang tidak dikenal, dan perlakukan nilai enum yang
   tidak dikenal sebagai "lainnya". Dengan begitu penambahan tidak merusak klien.
5. **Pesan untuk pengguna (`message`) bukan kontrak.** Teks Indonesia bisa diperbaiki kapan
   saja; logika klien memakai `code`.

## 2. Konvensi

| Topik | Aturan |
| --- | --- |
| Basis jalur | `/api/v1` |
| Format | JSON UTF-8; body dengan `Content-Type: application/json`, maksimal 1 MB (413 `PAYLOAD_TOO_LARGE`) |
| Autentikasi | `Authorization: Bearer <accessToken>` kecuali yang berperan `Publik`. Access token JWT 15 menit; refresh token 7 hari dan diputar tiap `/auth/refresh` (token lama yang dipakai lagi mencabut seluruh rantainya) |
| Login | 5 kali gagal berturut-turut mengunci akun 15 menit (423 `ACCOUNT_LOCKED`) |
| Batas laju | Per alamat: 10 login per menit, 300 permintaan lain per menit; lewat batas 429 `RATE_LIMITED` dengan `Retry-After` |
| Waktu | Instan ISO 8601 UTC berakhiran `Z`; tanggal `YYYY-MM-DD`. Batas bulan dan tahun kalender memakai Asia/Jakarta |
| Identitas | UUID |
| Paging | `?page=0&size=20&sort=field,asc`, `size` maksimal 200. Respons `{ content: [...], page: { number, size, totalElements, totalPages } }` |
| Filter tanggal | `from` dan `to` inklusif untuk tanggal, `[from, to)` untuk instan |
| Versi | Sumber daya yang bisa diubah memuat `version` dan header `ETag: "<version>"`. Perubahan (`PUT`, `PATCH`, `DELETE`, dan aksi status `POST .../{aksi}` yang ditandai `If-Match` di tabel) wajib `If-Match: "<version>"`: tanpa header 428 `PRECONDITION_REQUIRED`, versi lama 409 `VERSION_CONFLICT` dengan `currentVersion` |
| Idempotensi | Endpoint bertanda `Idempotency-Key` menerima kunci (maks. 80 karakter, berlaku 24 jam per pengguna). Kunci dan isi sama mengembalikan respons pertama; isi berbeda 422 `IDEMPOTENCY_KEY_REUSED` |
| Penelusuran | `X-Request-Id` diterima atau dibuat, dikembalikan di respons, dan tercatat di audit |
| CORS | Asal dari `ROSTER_CORS_ALLOWED_ORIGINS`; header `ETag`, `X-Request-Id`, `Retry-After` diekspos |
| Peran | `x-roles` pada tiap operasi OpenAPI: `ADMIN` (A), `SCHEDULER` (S), `CREW` (C), atau `PUBLIC` |
| Visibilitas | Data yang tidak boleh diketahui peran itu dibalas 404, bukan 403 (contoh: cuti atau tukar jadwal kru lain, periode `DRAFT` bagi kru) |

## 3. Format galat

```json
{
  "status": 422,
  "code": "ASSIGNMENT_REJECTED",
  "message": "Penugasan ditolak karena melanggar aturan.",
  "requestId": "b1c6f0d2-1a5e-4f0a-9b0e-3c1d2a7f9e11",
  "timestamp": "2027-01-05T03:15:00Z",
  "details": [ { "field": "crewMemberId", "issue": "tidak ditemukan" } ],
  "violations": [ { "code": "REST_TOO_SHORT", "severity": "ERROR", "message": "..." } ]
}
```

`details` hanya pada `VALIDATION_FAILED`; `violations` pada galat aturan (`ASSIGNMENT_REJECTED`,
`PERIOD_HAS_ERRORS`, `SWAP_ILLEGAL`, `LEAVE_CONFLICTS_WITH_ASSIGNMENTS`); `currentVersion` pada
`VERSION_CONFLICT`.

| Kode | HTTP | Kapan |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | Bean Validation atau aturan isi gagal; `details` berisi kolom dan masalahnya |
| `MALFORMED_REQUEST` | 400 | JSON rusak, tipe salah, atau parameter jalur bukan UUID |
| `UNAUTHENTICATED` | 401 | Token hilang, rusak, atau kedaluwarsa |
| `INVALID_CREDENTIALS` | 401 | Login gagal (pesan sama untuk nama pengguna dan kata sandi salah) |
| `FORBIDDEN` | 403 | Peran tidak diizinkan, atau pihak tukar jadwal memakai aksi milik pihak lain |
| `NOT_FOUND` | 404 | Tidak ada, atau tidak boleh diketahui peran itu |
| `METHOD_NOT_ALLOWED` | 405 | Metode HTTP tidak didukung jalur itu |
| `NOT_ACCEPTABLE` | 406 | `Accept` tidak bisa dipenuhi |
| `VERSION_CONFLICT` | 409 | `If-Match` tidak cocok |
| `DUPLICATE_RESOURCE` | 409 | Pelanggaran keunikan (nomor pegawai, slot terisi, tukar jadwal aktif untuk penugasan yang sama) |
| `PERIOD_NOT_EDITABLE` | 409 | Status periode tidak mengizinkan perubahan itu |
| `STATE_TRANSITION_INVALID` | 409 | Transisi status tidak diizinkan, termasuk tukar jadwal yang sudah lewat `expiresAt` |
| `SOLVER_RUN_ACTIVE` | 409 | Masih ada solver run `QUEUED` atau `RUNNING` pada periode itu |
| `PAYLOAD_TOO_LARGE` | 413 | Body lebih dari 1 MB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body bukan `application/json` |
| `ASSIGNMENT_REJECTED` | 422 | Penugasan menghasilkan pelanggaran `ERROR` |
| `PAIRING_INVALID` | 422 | Susunan leg pairing tidak sah |
| `PERIOD_HAS_ERRORS` | 422 | Penerbitan ditolak: ada `ERROR` atau komplemen belum penuh |
| `SWAP_ILLEGAL` | 422 | Tukar jadwal akan menimbulkan `ERROR`, atau penugasannya sudah berpindah tangan |
| `LEAVE_CONFLICTS_WITH_ASSIGNMENTS` | 422 | Cuti disetujui padahal masih ada penugasan di rentang itu |
| `IDEMPOTENCY_KEY_REUSED` | 422 | Kunci sama, isi berbeda |
| `ACCOUNT_LOCKED` | 423 | Akun terkunci sementara |
| `PRECONDITION_REQUIRED` | 428 | `If-Match` tidak dikirim |
| `RATE_LIMITED` | 429 | Terlalu banyak permintaan |
| `INTERNAL_ERROR` | 500 | Galat tak terduga; laporkan `requestId` |

## 4. Status dan enum penting

| Objek | Nilai |
| --- | --- |
| Periode roster | `DRAFT` → `PUBLISHED` → `ARCHIVED`; `PUBLISHED` → `DRAFT` (buka kembali, ADMIN) |
| Cuti | `PENDING` → `APPROVED`, `REJECTED`, atau `CANCELLED` |
| Tukar jadwal | `PENDING_PEER` → `PENDING_SCHEDULER` → `APPROVED`; juga `REJECTED`, `CANCELLED`, `EXPIRED` |
| Solver run | `QUEUED` → `RUNNING` → `SUCCEEDED`, `INFEASIBLE`, `TIMEOUT`, `FAILED`; `CANCELLED` dari `QUEUED` atau `RUNNING` |
| Penolakan usulan solver (`rejected[].code`) | `SLOT_TAKEN`, `CREW_TAKEN`, `PAIRING_CANCELLED`, `RULE_ERROR` |
| Notifikasi | `CREDENTIAL_EXPIRING`, `ROSTER_PUBLISHED`, `ASSIGNMENT_CHANGED`, `SWAP_REQUESTED`, `SWAP_DECIDED`, `LEAVE_DECIDED` |

Tukar jadwal kedaluwarsa pada `expiresAt` = yang lebih awal dari (keberangkatan pertama − 48 jam)
dan (diajukan + 7 hari); job `swap-expiry` menandainya `EXPIRED` paling lambat 10 menit sesudahnya.

## 5. Endpoint

Kolom "Galat khusus" hanya memuat kode yang spesifik untuk endpoint itu. Kode umum
(`UNAUTHENTICATED`, `FORBIDDEN`, `NOT_FOUND`, `VALIDATION_FAILED`, `MALFORMED_REQUEST`,
`RATE_LIMITED`, `INTERNAL_ERROR`, serta galat header di kolom "Header") tidak diulang. Daftar
lengkap per operasi, beserta contoh request dan respons, ada di `openapi.json` dan Swagger UI
(`/swagger-ui.html`).

### `auth`: Login, refresh token, logout, profil

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| POST | `/auth/login` | Publik | Login | 200 |  | `ACCOUNT_LOCKED`, `INVALID_CREDENTIALS` |
| POST | `/auth/logout` | A, S, C | Logout | 204 |  |  |
| GET | `/auth/me` | A, S, C | Profil pengguna yang sedang login | 200 |  |  |
| POST | `/auth/refresh` | Publik | Memutar refresh token | 200 |  |  |

### `users`: Pengelolaan akun (ADMIN)

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/users` | A | Daftar pengguna | 200 |  |  |
| POST | `/users` | A | Membuat pengguna | 201 |  | `DUPLICATE_RESOURCE` |
| GET | `/users/{id}` | A | Detail pengguna | 200 |  |  |
| PATCH | `/users/{id}` | A | Mengubah pengguna | 200 | `If-Match` | `DUPLICATE_RESOURCE` |

### `reference`: Bandara, tipe pesawat, komplemen

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/aircraft-types` | A, S, C | Daftar tipe pesawat beserta komplemen | 200 |  |  |
| POST | `/aircraft-types` | A | Membuat tipe pesawat | 201 |  | `DUPLICATE_RESOURCE` |
| GET | `/aircraft-types/{id}` | A, S, C | Detail tipe pesawat | 200 |  |  |
| PUT | `/aircraft-types/{id}` | A | Memperbarui tipe pesawat | 200 | `If-Match` | `DUPLICATE_RESOURCE` |
| PUT | `/aircraft-types/{id}/complements` | A | Mengganti seluruh komplemen | 200 | `If-Match` |  |
| GET | `/airports` | A, S, C | Daftar bandara | 200 |  |  |
| POST | `/airports` | A | Membuat bandara | 201 |  | `DUPLICATE_RESOURCE` |
| GET | `/airports/{id}` | A, S, C | Detail bandara | 200 |  |  |
| PUT | `/airports/{id}` | A | Memperbarui bandara | 200 | `If-Match` | `DUPLICATE_RESOURCE` |

### `crew`: Kru, kualifikasi, kredensial, absensi

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/crew-members` | A, S | Daftar kru | 200 |  |  |
| POST | `/crew-members` | A | Membuat kru | 201 |  | `DUPLICATE_RESOURCE` |
| GET | `/crew-members/{id}` | A, S, C | Detail kru | 200 |  |  |
| PUT | `/crew-members/{id}` | A | Memperbarui kru | 200 | `If-Match` | `DUPLICATE_RESOURCE` |
| GET | `/crew-members/{id}/absences` | A, S, C | Daftar absensi | 200 |  |  |
| POST | `/crew-members/{id}/absences` | A, S | Menambah absensi manual | 201 |  | `DUPLICATE_RESOURCE` |
| DELETE | `/crew-members/{id}/absences/{absenceId}` | A, S | Menghapus absensi manual | 204 | `If-Match` | `STATE_TRANSITION_INVALID` |
| GET | `/crew-members/{id}/credentials` | A, S, C | Daftar kredensial beserta daysUntilExpiry | 200 |  |  |
| POST | `/crew-members/{id}/credentials` | A | Menambah kredensial | 201 |  |  |
| PUT | `/crew-members/{id}/credentials/{credentialId}` | A | Memperbarui kredensial | 200 | `If-Match` |  |
| GET | `/crew-members/{id}/qualifications` | A, S, C | Daftar type rating | 200 |  |  |
| POST | `/crew-members/{id}/qualifications` | A | Menambah type rating | 201 |  | `DUPLICATE_RESOURCE` |
| DELETE | `/crew-members/{id}/qualifications/{qualificationId}` | A | Menghapus type rating | 204 | `If-Match` |  |

### `roster-periods`: Periode roster

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/roster-periods` | A, S, C | Daftar periode roster | 200 |  |  |
| POST | `/roster-periods` | A, S | Membuat periode roster | 201 |  | `DUPLICATE_RESOURCE` |
| GET | `/roster-periods/{id}` | A, S, C | Detail periode roster | 200 |  |  |
| POST | `/roster-periods/{id}/archive` | A, S | Mengarsipkan periode | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| POST | `/roster-periods/{id}/publish` | S | Menerbitkan periode | 200 | `If-Match`, `Idempotency-Key` | `PERIOD_HAS_ERRORS`, `STATE_TRANSITION_INVALID` |
| POST | `/roster-periods/{id}/reopen` | A | Membuka kembali periode terbit | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| GET | `/roster-periods/{id}/summary` | A, S | Ringkasan periode | 200 |  |  |
| GET | `/roster-periods/{id}/violations` | A, S | Validasi seluruh periode | 200 |  |  |

### `flights`: Penerbangan dalam periode

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/flights` | A, S | Daftar penerbangan | 200 |  |  |
| POST | `/flights` | A, S | Membuat penerbangan | 201 |  | `DUPLICATE_RESOURCE`, `PERIOD_NOT_EDITABLE` |
| GET | `/flights/{id}` | A, S | Detail penerbangan | 200 |  |  |
| PUT | `/flights/{id}` | A, S | Mengubah penerbangan | 200 | `If-Match` | `DUPLICATE_RESOURCE`, `PAIRING_INVALID`, `PERIOD_NOT_EDITABLE` |
| DELETE | `/flights/{id}` | A, S | Menghapus penerbangan | 204 | `If-Match` | `PERIOD_NOT_EDITABLE` |

### `pairings`: Pairing, leg, duty, kandidat kru

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/pairings` | A, S, C | Daftar pairing | 200 |  |  |
| POST | `/pairings` | A, S | Membuat pairing | 201 |  | `DUPLICATE_RESOURCE`, `PAIRING_INVALID`, `PERIOD_NOT_EDITABLE` |
| GET | `/pairings/{id}` | A, S, C | Detail pairing | 200 |  |  |
| DELETE | `/pairings/{id}` | A, S | Menghapus pairing | 204 | `If-Match` | `PERIOD_NOT_EDITABLE` |
| GET | `/pairings/{id}/candidates` | S | Kandidat kru untuk slot kosong pertama atau slot tertentu | 200 |  |  |
| PUT | `/pairings/{id}/legs` | A, S | Mengganti seluruh leg pairing | 200 | `If-Match` | `DUPLICATE_RESOURCE`, `PAIRING_INVALID`, `PERIOD_NOT_EDITABLE` |

### `assignments`: Penugasan kru ke slot pairing

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/assignments` | A, S | Daftar penugasan | 200 |  |  |
| POST | `/assignments` | S | Membuat penugasan | 201 | `Idempotency-Key` | `ASSIGNMENT_REJECTED`, `DUPLICATE_RESOURCE`, `PERIOD_NOT_EDITABLE` |
| POST | `/assignments/validate` | S | Validasi dry-run penugasan | 200 |  |  |
| PUT | `/assignments/{id}` | S | Mengganti kru pada penugasan | 200 | `If-Match` | `ASSIGNMENT_REJECTED`, `DUPLICATE_RESOURCE`, `PERIOD_NOT_EDITABLE` |
| DELETE | `/assignments/{id}` | S | Menghapus penugasan | 204 | `If-Match` | `PERIOD_NOT_EDITABLE`, `STATE_TRANSITION_INVALID` |

### `schedule`: Jadwal dan batas jam kru, iCal

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/crew-members/{id}/limits` | A, S, C | Sisa batas jam terbang kru tertentu | 200 |  |  |
| GET | `/crew-members/{id}/schedule` | A, S, C | Jadwal kru tertentu | 200 |  |  |
| GET | `/me/limits` | C | Sisa batas jam terbang kru yang sedang login | 200 |  |  |
| GET | `/me/schedule` | C | Jadwal kru yang sedang login | 200 |  |  |

### `leave`: Pengajuan dan keputusan cuti

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/leave-requests` | S, C | Daftar pengajuan cuti | 200 |  |  |
| POST | `/leave-requests` | C | Mengajukan cuti | 201 |  |  |
| GET | `/leave-requests/{id}` | S, C | Detail pengajuan cuti | 200 |  |  |
| POST | `/leave-requests/{id}/approve` | S | Menyetujui cuti | 200 | `If-Match` | `LEAVE_CONFLICTS_WITH_ASSIGNMENTS`, `STATE_TRANSITION_INVALID` |
| POST | `/leave-requests/{id}/cancel` | C | Membatalkan pengajuan cuti | 200 |  | `STATE_TRANSITION_INVALID` |
| POST | `/leave-requests/{id}/reject` | S | Menolak cuti | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |

### `swaps`: Tukar jadwal antarkru

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/swap-requests` | S, C | Daftar tukar jadwal | 200 |  |  |
| POST | `/swap-requests` | C | Mengajukan tukar jadwal | 201 | `Idempotency-Key` | `DUPLICATE_RESOURCE`, `PERIOD_NOT_EDITABLE`, `SWAP_ILLEGAL` |
| GET | `/swap-requests/{id}` | S, C | Detail tukar jadwal | 200 |  |  |
| POST | `/swap-requests/{id}/accept` | C | Target menerima tukar jadwal | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| POST | `/swap-requests/{id}/approve` | S | Scheduler menyetujui tukar jadwal | 200 | `If-Match` | `PERIOD_NOT_EDITABLE`, `STATE_TRANSITION_INVALID`, `SWAP_ILLEGAL` |
| POST | `/swap-requests/{id}/cancel` | C | Pemohon membatalkan tukar jadwal | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| POST | `/swap-requests/{id}/decline` | C | Target menolak tukar jadwal | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| POST | `/swap-requests/{id}/reject` | S | Scheduler menolak tukar jadwal | 200 | `If-Match` | `STATE_TRANSITION_INVALID` |
| GET | `/me/swap-options` | C | Pilihan tukar jadwal untuk satu penugasan sendiri (v1.1.0) | 200 |  | `PERIOD_NOT_EDITABLE` |

### `solver`: Solver roster otomatis (CP-SAT)

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/roster-periods/{periodId}/solver-runs` | S | Riwayat solver run periode | 200 |  |  |
| POST | `/roster-periods/{periodId}/solver-runs` | S | Meminta solver run | 202 | `Idempotency-Key` | `PERIOD_NOT_EDITABLE`, `SOLVER_RUN_ACTIVE` |
| GET | `/solver-runs/{id}` | S | Detail solver run | 200 |  |  |
| POST | `/solver-runs/{id}/accept` | S | Menerima usulan solver | 200 |  | `PERIOD_NOT_EDITABLE`, `STATE_TRANSITION_INVALID` |
| POST | `/solver-runs/{id}/cancel` | S | Membatalkan solver run | 200 |  | `STATE_TRANSITION_INVALID` |
| GET | `/solver-runs/{id}/suggestions` | S | Usulan solver run | 200 |  |  |

### `notifications`: Notifikasi milik pengguna

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/notifications` | A, S, C | Notifikasi milik pengguna yang login | 200 |  |  |
| POST | `/notifications/read-all` | A, S, C | Menandai semua notifikasi dibaca | 204 |  |  |
| POST | `/notifications/{id}/read` | A, S, C | Menandai satu notifikasi dibaca | 204 |  |  |

### `audit`: Jejak audit (hanya baca)

| Metode | Jalur | Peran | Ringkasan | Sukses | Header | Galat khusus |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/audit-events` | A, S | Daftar kejadian audit | 200 |  |  |
| GET | `/audit-events/{id}` | A, S | Detail kejadian audit beserta before dan after | 200 |  |  |

## 6. Alat bantu

Keduanya dibuat dari `openapi.json`, sehingga memuat 84 operasi yang sama dengan contoh body
dari kontrak.

- `postman/crew-roster.postman_collection.json`: koleksi Postman v2.1, satu folder per tag. Isi
  variabel koleksi `baseUrl`, `username`, dan `password` (jangan simpan kata sandi di berkas
  yang di-commit), jalankan `auth > Login`; token tersimpan otomatis di `accessToken`.
- `http/*.http`: satu berkas per tag untuk JetBrains HTTP Client (IntelliJ atau CLI `ijhttp`).
  Variabel umum ada di `http/http-client.env.json` (lingkungan `local`). Kata sandi ditulis di
  `http/http-client.private.env.json`, yang diabaikan git:

  ```json
  { "local": { "password": "<ROSTER_DEMO_PASSWORD>" } }
  ```

## 7. Perubahan sesudah beku

Semua perubahan di bawah aditif (aturan 1) dan lolos `oasdiff breaking`.

### v1.5.0

Agar jejak audit menunjukkan peran pelaku (ADR 0002 butir 89):

- `AuditEvent.actorRole` (enum `ADMIN`, `SCHEDULER`, `CREW`) pada `GET /audit-events` dan
  `GET /audit-events/{id}`: peran pelaku saat aksi dicatat, disalin seperti `actorUsername`, jadi
  perubahan peran sesudahnya tidak mengubahnya. Tidak dikirim untuk proses sistem (`actorUsername`
  `system`), pemakaian ulang refresh token, dan kejadian yang dicatat sebelum v1.5.0. Login gagal
  membawa peran akun yang dicoba.
- `GET /audit-events?actorRole=` menyaring menurut peran itu; nilai di luar enum 400
  `MALFORMED_REQUEST`, sama seperti filter enum lain. Kejadian tanpa peran tidak ikut bila filter
  dipakai.

### v1.4.0

Agar scheduler bisa membawa roster ke spreadsheet (ADR 0002 butir 87):

- `GET /reports/roster.csv?periodId=` (ADMIN, SCHEDULER; periode status apa pun) membalas
  `text/csv; charset=UTF-8` sebagai lampiran `roster-<startDate>-<endDate>.csv`: BOM UTF-8, pemisah
  koma, baris CRLF. Kolom: `Kode pairing`, `Lapor`, `Bebas tugas`, `Rute`, `Tipe pesawat`, `Posisi`,
  `Nomor pegawai`, `Nama`, `Menit terbang`; satu baris per penugasan di pairing aktif, urut waktu
  lapor, kode pairing, posisi, lalu nomor pegawai. Waktu `yyyy-MM-dd HH:mm` dalam zona kalender
  (bukan UTC, karena dibaca orang). Sel yang diawali `=`, `+`, `-`, `@`, tab, atau CR diberi awalan
  apostrof. Galat tetap JSON: 403 untuk kru, 404 untuk periode yang tidak ada.

### v1.3.0

Agar kru tahu dengan siapa ia bertugas (ADR 0002 butir 86):

- `ScheduleItem.crewmates` (`ScheduleCrewmate[]`: `position`, `employeeNo`, `fullName`) pada
  `GET /me/schedule` dan `GET /crew-members/{id}/schedule`. Isinya rekan lain di pairing yang sama,
  tanpa kru yang jadwalnya diminta, urut posisi lalu nomor pegawai; kosong bila tidak ada rekan.
  Kru tetap mendapat 404 untuk jadwal rekan, dan `GET /me/schedule.ics` tidak memuat rekan.

### v1.2.0

Menjawab dua pertanyaan kontrak dari frontend (ADR 0002 butir 84 dan 85):

- `GET /pairings/{id}/candidates?slotNo=` (opsional, 1 sampai jumlah komplemen posisi itu; di luar
  itu 400 `VALIDATION_FAILED` dengan `field: slotNo`). Tanpa `slotNo` perilakunya tetap: slot
  kosong pertama, daftar kosong bila posisi penuh. Dengan `slotNo` pada slot terisi, setiap
  kandidat dinilai sebagai pengganti penghuninya, sama dengan `PUT /assignments/{id}`; penghuni dan
  kru lain di pairing tidak ikut didaftar. Bentuk `CandidateResponse` tidak berubah.
- `GET /audit-events` kini menerima `sort=occurredAt,desc` (bawaan, terbaru dulu) dan
  `sort=occurredAt,asc`. Kolom lain tetap 400 `VALIDATION_FAILED` dengan `field: sort`. Sebelumnya
  setiap nilai `sort` ditolak, walau parameternya dideklarasikan.

### v1.1.0

Agar kru bisa mengajukan tukar jadwal dari antarmuka (ADR 0002 butir 82 dan 83):

- `ScheduleItem.assignmentId`: penugasan kru pada item jadwal, dipakai sebagai
  `requesterAssignmentId`.
- `GET /me/swap-options?assignmentId=` (C): rekan aktif berposisi sama beserta penugasan mereka di
  periode yang sama yang berangkat paling cepat `roster.swap.min-notice` lagi, dan
  `minNoticeOk` untuk penugasan itu. Hanya penugasan sendiri (lainnya 404) pada periode
  `PUBLISHED` (selainnya 409 `PERIOD_NOT_EDITABLE`). Aturan tidak dijalankan di sini.
- `SwapRequestResponse`: `requester` dan `target` (`crewMemberId`, `employeeNo`, `fullName`),
  serta `requesterAssignment` dan `counterAssignment` (`assignmentId`, `pairingId`,
  `pairingCode`, `position`, `spanStart`, `spanEnd`).
