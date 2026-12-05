* **Perbaikan Bug Penonaktifan Transaksi Berulang**:
    * Memperbaiki bug munculnya pesan *"Pilih kategori"* saat menonaktifkan transaksi berulang pada Mode Pengeluaran Saja (*Expense-Only Mode*).
    * `updateType()` kini hanya mereset kategori jika tipe transaksi benar-benar berubah, dan tidak lagi terpicu ulang saat sedang mengedit transaksi yang sudah ada.
* **Pemisahan & Pembersihan Modul Wedding**:
    * Menghapus seluruh fitur, UI, navigasi, sinkronisasi Firestore, dan tabel Room DB terkait modul Wedding (kini dipisahkan ke aplikasi **Nikahin**).
    * Migrasi database Room v16 → v17 untuk membersihkan tabel dan kolom legacy Wedding secara aman tanpa mengganggu data transaksi keuangan dan cache lokasi NFC.
    * Penyederhanaan alur profil, onboarding, pengaturan, dan admin khusus untuk **TrackIt Expense Tracker**.
* **Perbaikan Riwayat BCA Flazz Gen 2 & KMT (v4.2.1 - v4.2.4)**:
    * Dukungan KAI Commuter Kartu Multi Trip (KMT) via FeliCa `NfcF` dan redesain UI kartu NFC.
    * Engine transaksi BCA Flazz Gen 2 (`FLAZZ_GET_CHALLENGE`), ekstraksi ASCII Terminal ID, dan resolusi lokasi cerdas (`nfc_locations`).
