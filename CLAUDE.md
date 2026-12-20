# Crew Roster Manager (AeroDemo Airways, data fiktif)

Spesifikasi lengkap: docs/PRD.md. Baca bagian yang relevan sebelum mengerjakan milestone.
Penyesuaian terhadap PRD yang sudah disetujui: docs/adr/0002-prd-adjustments.md.

## Perintah
- Build dan test semua modul: ./mvnw verify
- DB lokal: docker compose -f docker/compose.yaml up -d postgres
- Jalankan API: ./mvnw -pl roster-api spring-boot:run -Dspring-boot.run.profiles=local
- Satu modul: ./mvnw -pl roster-rules test
- Format kode: ./mvnw spotless:apply

## Aturan keras
1. Modul roster-rules murni Java: tanpa Spring, tanpa JPA, tanpa jam sistem (Clock disuntik). Dijaga tes ArchUnit.
2. Semua waktu di kode dan database = Instant / timestamptz (UTC). Zona Asia/Jakarta hanya untuk batas bulan dan tahun kalender dan untuk tampilan.
3. Jangan mengubah migrasi Flyway yang sudah ada. Perubahan skema = migrasi baru.
4. Nilai batas aturan hanya dari konfigurasi roster.rules.* (PRD bagian 10). Jangan hardcode angka di logika.
5. Jangan mengarang angka regulasi, endpoint, atau kolom. Bila spesifikasi diam, berhenti dan tanya.
6. Tidak ada data nyata. Semua nama, maskapai, dan rute fiktif.
7. Dependensi di luar daftar PRD bagian 4: tanya dulu.
8. Setiap perubahan perilaku punya tes. Rule engine: tes dulu, baru implementasi.
9. Jangan commit rahasia. Jangan push ke main. Jangan menjalankan perintah destruktif di luar folder repo.

## Gaya
- Kode, tabel, endpoint, pesan commit: Inggris. Penjelasan pelanggaran untuk pengguna: Indonesia, dari messages_id.properties.
- Conventional Commits. Satu milestone = satu branch = satu PR.
- Controller tipis, logika di service, aturan di roster-rules.
- DTO terpisah dari entity. Controller tidak mengembalikan entity.

## Selesai berarti
./mvnw verify hijau, OpenAPI ter-update, Definition of Done milestone terpenuhi, README diperbarui.
