# Gap Analysis & Ide Pengembangan Fitur: Qalta vs TrackIt

Dokumen ini membandingkan fitur antara **TrackIt** (`C:\Rivaldi\Track-app`) dan hasil *reverse engineering* aplikasi **Qalta v2.3.1** (`C:\Rivaldi\qalta-reverse\Qalta_Feature_Report.md`) untuk mengidentifikasi celah fitur (*gap*) serta peluang pengembangan yang paling relevan bagi pengguna di Indonesia.

---

## 1. Matriks Perbandingan Fitur

| Area Fitur | **TrackIt** (Saat Ini) | **Qalta** (`v2.3.1`) | Catatan Gap |
|---|---|---|---|
| **Transaksi Dasar (Income/Expense)** | ✅ Ada (`TransactionEntity`) | ✅ Ada (`transactions`) | Setara |
| **Multi-Akun / Dompet & Transfer** | ⚠️ Hanya pemisahan **Profile** terpisah (`ProfileEntity`) | ✅ **Accounts + Account Groups + Transfer antar-akun** (`accounts`, `account_groups`, `transfers`) | TrackIt belum memiliki pencatatan perpindahan dana antar-dompet dalam 1 profil (misal Bank → Tunai / e-Money) |
| **Anggaran (Budgets)** | ✅ Global + per-kategori (`BudgetSettingEntity`, `CategoryBudgetEntity`) + worker notifikasi | ✅ Anggaran per-kategori + *Budget Widget* | Setara di inti; Qalta unggul di widget anggaran |
| **Transaksi Berulang (Recurring)** | ✅ Ada (`DAILY`, `WEEKLY`, `MONTHLY` + `RecurringTransactionWorker`) | ✅ Ada (`repeating_transactions`) | Setara |
| **Input Suara (Voice)** | ✅ **Regex Bahasa Indonesia + slang** (`gocap`, `noban`, `selawe`) + batch multi-transaksi (`VoiceParser`) + Quick Settings Tile | ✅ Speech recognition + cloud STT berbagai bahasa | TrackIt lebih kuat untuk bahasa & slang lokal |
| **NFC e-Money Reader** | ✅ **7 Kartu Indonesia + KMT FeliCa** + Cloud/Lokal Lokasi Terminal (`EmoneyCardParser`, `KmtCardParser`) | ❌ Tidak ada | **Keunggulan mutlak TrackIt** |
| **Auto-Catat Notifikasi Bank / E-Wallet** | ❌ Belum ada | ✅ `BankNotificationListener` (`BIND_NOTIFICATION_LISTENER_SERVICE`) | **Peluang besar untuk TrackIt** |
| **Scan Struk / Share Bukti QRIS** | ❌ Belum ada | ✅ Kamera scan struk (+ *split items*) & Share Target (gambar/PDF/CSV/Excel) | **Peluang besar untuk TrackIt** |
| **Utang & Piutang (Debts)** | ❌ Belum ada | ✅ Pelacakan pinjam/meminjamkan + opsi inklusi analitik | Fitur penting yang belum ada di TrackIt |
| **Target Tabungan (Goals)** | ❌ Belum ada | ✅ Pelacakan progres tabungan/target (`goals`) | Belum ada di TrackIt |
| **Mode Privasi (Sembunyikan Saldo)** | ⚠️ Hanya Kunci Biometrik layar penuh (`BiometricLockScreen`) | ✅ Toggle sembunyikan total saldo di beranda | *Quick win* untuk TrackIt |
| **Widget Layar Utama** | ⚠️ Hanya tombol Mic suara (`VoiceWidgetProvider`) | ✅ **3 Widget**: Summary Saldo, Perbandingan Pengeluaran, Progres Budget | Qalta jauh lebih lengkap |
| **Impor / Ekspor Data** | ✅ Ekspor **PDF & CSV** + Backup `.db` terenkripsi (`BackupManager`) | ✅ Impor CSV dari **13 aplikasi** + Ekspor CSV + Backup Google Drive | TrackIt unggul di PDF & enkripsi; Qalta unggul di Impor migrasi |
| **Cloud Sync & Kolaborasi** | ✅ Firestore REST Sync per user (`SyncManager`) | ✅ Supabase Sync + **Shared Cloud Spaces** (`/space/share`, `/space/join`) | Qalta mendukung keuangan bersama pasangan/keluarga |
| **Multi-Mata Uang & Kurs** | ❌ Hanya Rupiah (IDR) | ✅ Multi-currency + konversi kurs | Niche (travel / transaksi valas) |
| **Keamanan & Kontrol Akses** | ✅ Biometrik + Firebase RBAC + Panel Super Admin (`AdminDashboardScreen`) | ✅ Google/Apple Sign-In + RevenueCat | TrackIt punya kontrol lisensi internal |

---

## 2. Keunggulan Unik TrackIt (Moat Saat Ini)

Sebelum mengadopsi fitur baru, TrackIt sudah memiliki keunggulan pembeda yang tidak dimiliki Qalta:
1. **Ekosistem Kartu e-Money Indonesia**: Membaca saldo dan riwayat 7 kartu fisik (**BCA Flazz Gen 1/2, Mandiri e-Money G1/G2, BNI TapCash, BRI Brizzi, KAI Commuter KMT FeliCa, Bank DKI JakCard, Bank Mega MegaCash**) lengkap dengan resolusi nama gerbang tol & stasiun KRL.
2. **Voice Parser Natural Indonesia**: Mengenali nominal lisan dan slang lokal serta mampu memecah satu kalimat menjadi banyak transaksi secara *offline*.
3. **Ekspor Laporan PDF & Backup Terenkripsi**: Menghasilkan laporan PDF siap cetak serta backup `.db` lokal terenkripsi.

---

## 3. Rekomendasi Ide Fitur Baru untuk TrackIt

### Prioritas 1: Dampak Tertinggi & Selaras dengan Arsitektur TrackIt

#### 1. Auto-Catat dari Notifikasi Bank & QRIS (`NotificationListenerService`)
* **Referensi Qalta**: `expo.modules.qaltabanknotifications.BankNotificationListener` + `/settings/automation`.
* **Konsep Implementasi di TrackIt**:
  * Tambahkan Android `NotificationListenerService` khusus aplikasi perbankan & e-wallet Indonesia (**BCA mobile/myBCA, Livin' by Mandiri, BRImo, BNI mobile/wondr, SeaBank, GoPay, OVO, DANA, ShopeePay**).
  * Gunakan kembali pola *smart categorization* milik TrackIt (`NfcKeywordMatcher` & `customKeywords` pada `CategoryEntity`) untuk mengekstrak nominal, nama merchant, tipe (`EXPENSE`/`INCOME`), dan kategori otomatis.
  * Bisa langsung disimpan atau masuk sebagai notifikasi konfirmasi 1-tap agar data tetap akurat.

#### 2. Share Target Bukti QRIS / Transfer + Scan Struk (On-Device ML Kit OCR)
* **Referensi Qalta**: `ScanShareAlias` (`expo-share-intent`) + `captureReceiptPhoto` + `shouldSplitReceiptIntoItems`.
* **Konsep Implementasi di TrackIt**:
  * Daftarkan `intent-filter` `ACTION_SEND` (image & PDF) di `AndroidManifest.xml` agar TrackIt muncul di menu **Bagikan (Share Sheet)** Android saat user membagikan bukti transaksi QRIS/transfer dari m-banking atau e-wallet.
  * Integrasikan **Google ML Kit Text Recognition** (berjalan *on-device* / offline, tanpa biaya API) untuk membaca teks struk atau bukti transfer.
  * Terapkan fitur **Split Receipt Items** dengan memanfaatkan pengalaman *batch parsing* seperti pada `VoiceParser.parseBatch` untuk memecah satu struk belanja menjadi beberapa item kategori berbeda.

#### 3. Sumber Dana / Dompet (*Wallets*) & Transfer Antar-Dompet
* **Referensi Qalta**: `accounts`, `account_groups`, `transfers`.
* **Konsep Implementasi di TrackIt**:
  * Tambahkan entitas `WalletEntity` / `AccountEntity` di dalam satu `ProfileEntity` (contoh: *Tunai, Rekening BCA, GoPay, Kartu Flazz*).
  * Tambahkan tipe transaksi `TRANSFER` selain `EXPENSE` dan `INCOME`.
  * **Manfaat Utama**: Saat user memindai kartu NFC dan mendeteksi transaksi *Top Up* (misal Top Up Flazz Rp 100.000 dari BCA), pencatatan sebagai `TRANSFER` menjaga agar analitik pengeluaran bulanan tidak mengalami penghitungan ganda (*double counting*).

---

### Prioritas 2: *Quick Wins* (Implementasi Ringan, Dampak UX Tinggi)

#### 4. Mode Privasi (Sembunyikan Nominal di Dashboard)
* **Referensi Qalta**: `"How do I hide totals?"`.
* **Konsep**: Tambahkan tombol ikon mata di kartu ringkasan saldo Dashboard untuk menyensor angka menjadi `Rp ••••••` dan menyimpan preferensinya di `PreferencesManager`. Sangat berguna saat membuka aplikasi di tempat umum/transportasi publik.

#### 5. Pencatatan Utang & Piutang (*Debts / Talangan*)
* **Referensi Qalta**: `debtor_expense`, `debtor_income`, `include_debt_transfers_toggled`.
* **Konsep**:
  * Tambahkan modul pencatatan uang yang dipinjam/dipinjamkan (patungan, talangan, cicilan teman) lengkap dengan status lunas/belum lunas dan tanggal jatuh tempo.
  * Manfaatkan izin `READ_CONTACTS` serta [`ContactUtils.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/ContactUtils.kt) yang sudah tersedia di TrackIt untuk memilih nama kontak peminjam/pemberi pinjaman.
  * Sediakan opsi apakah nilai utang/piutang diikutsertakan dalam total analitik pengeluaran.

#### 6. Widget Layar Utama Ringkasan & Progres Budget (Jetpack Glance)
* **Referensi Qalta**: `HomeSummaryWidgetProvider`, `SpendingComparisonWidgetProvider`, `BudgetWidgetProvider`.
* **Konsep**: Melengkapi `VoiceWidgetProvider` yang sudah ada dengan:
  * **Summary Widget**: Menampilkan total pengeluaran bulan ini, sisa budget bulanan, serta tombol cepat `+`, `Mic`, dan `NFC`.
  * **Budget Widget**: Menampilkan progress bar kategori prioritas langsung di layar utama Android.

---

### Prioritas 3: Ekspansi Jangka Menengah

#### 7. Target Tabungan (*Financial Goals*)
* **Referensi Qalta**: `/goal`, `/goals`, tabel `goals`.
* **Konsep**: Pelacakan progres tabungan menuju target tertentu (Dana Darurat, DP Rumah, Liburan) dengan target nominal, tenggat waktu, dan alokasi setoran.

#### 8. Impor CSV (Migrasi Pengguna Baru & Restore Ringan)
* **Referensi Qalta**: `ImportCsvScreen` dengan dukungan 13 format aplikasi keuangan.
* **Konsep**: Menambahkan *CSV Importer* sebagai pasangan dari `CsvExporter` yang sudah ada, mendukung format CSV ekspor TrackIt sendiri maupun format populer lain (seperti *Money Manager*, *Wallet*, atau mutasi bank).

#### 9. Shared Space / Buku Kas Bersama
* **Referensi Qalta**: `spaces`, `/space/share`, `/space/join`.
* **Konsep**: Memanfaatkan infrastruktur Firestore (`FirestoreRestClient` & `SyncManager`) yang sudah berjalan di TrackIt agar satu profil keuangan bisa dibagikan ke pasangan atau keluarga melalui kode undangan.

#### 10. Multi-Mata Uang & Kurs
* **Referensi Qalta**: *Currencies and rates*.
* **Konsep**: Mendukung pencatatan transaksi valuta asing (USD, SGD, MYR, JPY, dll.) beserta konversi otomatis ke mata uang utama (IDR).

---

## 4. Kesimpulan Strategis

Jika ingin menciptakan pengalaman pencatatan keuangan dengan usaha ketik minimal (*zero-effort tracking*) sekaligus tetap mempertahankan keunggulan lokal Indonesia, kombinasi paling kuat untuk TrackIt adalah:
1. **Kartu NFC e-Money** (sudah ada ✅) — untuk tol, parkir, KRL, dan belanja ritel.
2. **Notification Listener Bank & QRIS** — untuk seluruh transaksi m-banking & e-wallet.
3. **Share Target + ML Kit OCR** — untuk bukti transfer dan struk belanja fisik.
