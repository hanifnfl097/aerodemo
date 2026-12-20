# Crew Roster Manager

Crew Roster Manager adalah backend REST API untuk menyusun, memvalidasi, dan menerbitkan roster bulanan pilot dan awak kabin maskapai fiktif **AeroDemo Airways**. Nilai utamanya ada di rule engine: setiap pelanggaran batas jam terbang, jam tugas, dan istirahat dijelaskan dalam satu kalimat yang menyebut aturan, angka batas, dan kru yang terlibat. Proyek ini adalah demo portofolio dengan data fiktif, bukan alat operasional maskapai.

> **Status:** fase 1, milestone M0 (fondasi). Belum ada endpoint bisnis. Spesifikasi lengkap ada di [docs/PRD.md](docs/PRD.md).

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

Swagger UI baru tersedia sejak M1. Di M0, cek kesehatan aplikasi lewat `http://localhost:8080/actuator/health`. Di Windows, pakai `start` atau buka URL-nya di browser sebagai ganti `open`.

PostgreSQL compose dipublikasikan ke host di port **5433** agar tidak bentrok dengan PostgreSQL yang terpasang native. Untuk menjalankan API langsung dari IDE atau Maven:

```text
docker compose -f docker/compose.yaml up -d postgres
./mvnw -pl roster-api spring-boot:run -Dspring-boot.run.profiles=local
```

## Aturan yang diterapkan

_Diisi di M3._ Aturan R01 sampai R14 mengikuti CASR Part 121 dan kerangka ICAO Annex 6 Part I.

> **Peringatan:** angka batas aturan diambil dari sumber sekunder dan **belum dicocokkan dengan teks regulasi resmi, serta belum ditinjau pilot**. Semua angka hidup di konfigurasi `roster.rules.*` (PRD bagian 10), sehingga bisa dikoreksi tanpa mengubah kode.

## API

_Diisi sejak M1:_ ringkasan endpoint, tautan Swagger demo, dan kontrak `docs/api/openapi.json`.

## Menjalankan tes

```text
./mvnw verify          # format, unit, integrasi (Testcontainers), ArchUnit, cakupan
./mvnw spotless:apply  # rapikan format sebelum commit
./mvnw -pl roster-rules test
```

Tes integrasi (`*IT`) memakai PostgreSQL sungguhan lewat Testcontainers, jadi Docker harus berjalan. Ambang cakupan JaCoCo: `roster-rules` 90 persen baris dan 80 persen cabang; modul lain 70 persen baris.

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
