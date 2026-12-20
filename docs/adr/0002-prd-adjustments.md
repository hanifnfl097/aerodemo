# ADR 0002: Penyesuaian terhadap PRD fase 1

- Status: diterima (butir 1 sampai 3 dan 8 diputuskan pemilik proyek pada 2026-12-20; butir 4 sampai 7 dibuat saat M0 dan dilaporkan di laporan M0)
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

## Keputusan pendukung (bukan penyimpangan)

- **Aturan ArchUnit hidup di test jar `roster-rules`** (`com.aerodemo.roster.architecture.ArchitectureRules`) dan dipakai ulang oleh `roster-api` dan `roster-solver`. Mekanisme test jar ini nanti juga dipakai untuk builder PRD 20 (`CrewBuilder`, `SnapshotBuilder`, dan seterusnya).
- **Tiap aturan punya tes negatif dengan kelas fixture pelanggar** (`ArchitectureRulesTest`). Selama modul masih kosong, aturan memakai `allowEmptyShould(true)`, jadi tes negatif inilah yang membuktikan aturan benar-benar menangkap pelanggaran.
- **Flyway aktif di API dan solver.** Advisory lock PostgreSQL membuat migrasi bersamaan aman, sehingga urutan start keduanya tidak penting dan solver tidak gagal `ddl-auto=validate` karena skema belum ada.
