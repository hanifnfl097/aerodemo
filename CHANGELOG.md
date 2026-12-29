# Changelog

Format mengikuti [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/); versi mengikuti tag
rilis. Kontrak `/api/v1` hanya bertambah sejak v0.5.0 (docs/api/CONTRACT.md bagian 1).

## [1.5.0]

### Ditambahkan

- `AuditEvent.actorRole` (`ADMIN`, `SCHEDULER`, `CREW`): peran pelaku saat aksi dicatat, pada
  `GET /audit-events` dan `GET /audit-events/{id}`. Tidak dikirim untuk proses sistem dan untuk
  kejadian yang dicatat sebelum v1.5.0.
- Filter `actorRole` di `GET /audit-events`.
- Migrasi `V14__audit_actor_role.sql`: kolom `audit_events.actor_role`.

Alasan: jejak audit perlu menunjukkan peran yang dipakai saat aksi, karena peran pengguna bisa
diubah kemudian (ADR 0002 butir 89).

## [1.4.1]

### Diubah

- Label posisi `FLIGHT_ATTENDANT` di CSV roster dan teks notifikasi menjadi "Pramugari/a"
  (semula "Awak kabin"), sama dengan aplikasi web. Notifikasi yang sudah terkirim tidak berubah.

Alasan: satu istilah untuk posisi kabin di semua tempat (ADR 0002 butir 88).

## [1.4.0]

### Ditambahkan

- `GET /reports/roster.csv?periodId=` (ADMIN, SCHEDULER): roster satu periode sebagai CSV, satu
  baris per penugasan (kode pairing, lapor, bebas tugas, rute, tipe pesawat, posisi, nomor pegawai,
  nama, menit terbang). Waktu dalam zona kalender, pemisah koma, BOM UTF-8, dengan pelindung rumus
  spreadsheet.

Alasan: scheduler perlu membawa roster ke spreadsheet (ADR 0002 butir 87).

## [1.3.0]

### Ditambahkan

- `ScheduleItem.crewmates` pada `GET /me/schedule` dan `GET /crew-members/{id}/schedule`: rekan
  lain di pairing yang sama (posisi, nomor pegawai, nama), urut posisi lalu nomor. Tidak masuk ke
  `GET /me/schedule.ics`.

Alasan: kru perlu tahu dengan siapa ia bertugas (ADR 0002 butir 86).

## [1.2.0]

### Ditambahkan

- `GET /pairings/{id}/candidates?slotNo=`: kandidat untuk slot tertentu. Pada slot terisi, setiap
  kandidat dinilai sebagai pengganti penghuninya, sama dengan `PUT /assignments/{id}`.

### Diperbaiki

- `GET /audit-events` menolak setiap nilai `sort` walau kontrak mendeklarasikannya. Kini
  `sort=occurredAt,asc|desc` diterima; bawaan tetap terbaru dulu.

Alasan: pertanyaan kontrak frontend butir 5 dan 7 (ADR 0002 butir 84 dan 85).

## [1.1.0]

### Ditambahkan

- `ScheduleItem.assignmentId` pada `GET /me/schedule` dan `GET /crew-members/{id}/schedule`.
- `GET /me/swap-options?assignmentId=` (CREW): rekan seposisi dan penugasan mereka yang bisa
  diambil sebagai gantinya, beserta `minNoticeOk`.
- `SwapRequestResponse`: `requester`, `target`, `requesterAssignment`, `counterAssignment`.

Alasan: tukar jadwal dari antarmuka kru (ADR 0002 butir 82 dan 83).

## [1.0.0]

Rilis pertama: rule engine, penugasan, penerbitan, solver CP-SAT, cuti, tukar jadwal,
notifikasi, iCal, laporan beban kerja, dan demo (docs/release-checklist.md).
