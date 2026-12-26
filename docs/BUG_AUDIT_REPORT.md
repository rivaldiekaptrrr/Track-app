# Laporan Audit Bug & Code Review — TrackIt (Work Tree)

**Tanggal Audit:** 26 Desember 2026  
**Cakupan:** Seluruh perubahan uncommitted pada work tree (46 file termodifikasi/dihapus + file baru modul `accounts`, `transfers`, dan pengujian) serta jalur *voice trigger* (`VoiceWidgetProvider`, `VoiceTileService`, `TransparentVoiceActivity`, `shortcuts.xml`).  
**Metode:** Gabungan skill **`find-bugs`** (keamanan, race condition, edge case, integritas data), **`code-review` (two-axis: Standards & Spec)** terhadap [`.agent/AGENTS.md`](file:///C:/Rivaldi/Track-app/.agent/AGENTS.md) + *Fowler Smell Baseline* + [`docs/Qalta_Accounts_Transfers_Report.md`](file:///C:/Rivaldi/Track-app/docs/Qalta_Accounts_Transfers_Report.md).

> **Status Perbaikan (26 Desember 2026):** Seluruh temuan **Critical (C-1..C-3)**, **High (H-1..H-10)**, dan sebagian besar **Medium (M-1..M-5, M-7..M-10)** serta **Low (validasi input, ikon default, logging error, `SELECT *` migrasi)** telah diperbaiki. Item `M-6` (membutuhkan kolom schema Room baru) serta item opsional/refactor arsitektur (`reorder` UI, Undo transfer, riwayat per akun, pemecahan file > 800 baris, *MigrationTest*) dicatat di bawah sebagai tindak lanjut terpisah.

---

## Ringkasan Jumlah Temuan

| Severity | Jumlah | Status | Fokus Utama |
|---|---:|---|---|
| **Critical** | 3 | 3 Selesai | Korupsi data migrasi DB `v17→v18`, penghapusan kategori saat sync, Transfer rusak di mode *Expense Only* |
| **High** | 10 | 10 Selesai | Widget/Tile/Shortcut suara buka `MainActivity`, bypass biometrik, transaksi NFC/Voice/Batch tanpa `accountId`, double-count PDF/CSV, kehilangan metadata edit, sync crash & field hilang |
| **Medium** | 10 | 9 Selesai, 1 Deferred | Hapus transfer dari Search jadi *orphan leg*, konversi non-atomik, `CategoryDetailViewModel` tidak ikut filter, dedupe & konflik sync, stale `updatedAt` (`M-6` ditunda untuk migrasi schema berikutnya) |
| **Low / Standards** | 6 | 3 Selesai, 3 Opsional | Validasi angka rusak, ikon default, error logging & `SELECT *` selesai; ukuran file, duplikasi SQL/Flow, dan API UI opsional & gap MigrationTest dicatat |

---

## 1. Critical

### C-1. [FIXED] `MIGRATION_17_18` dapat menghapus `category_budgets` & mengosongkan `categoryId` transaksi
- **File:Line:** [`TrackItDatabase.kt:587-643`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/TrackItDatabase.kt#L587-L643)
- **Problem:** `transactions_new` (`ON DELETE SET NULL`) dan `category_budgets_new` (`ON DELETE CASCADE`) dibuat dengan Foreign Key aktif yang mengarah ke `categories`, lalu `DROP TABLE categories` dieksekusi sebelum tabel anak sementara dipisahkan (berbeda dengan `MIGRATION_18_19` yang sudah memakai staging `*_tmp` tanpa FK).
- **Evidence:** Saat `PRAGMA foreign_keys = ON`, `DROP TABLE categories` memicu cascade sehingga seluruh `category_budgets` terhapus dan `transactions.categoryId` menjadi `NULL`.
- **Fix:** Gunakan pola staging `*_tmp` tanpa FK (seperti di `MIGRATION_18_19`), drop tabel lama anak lalu induk, kemudian buat ulang `categories` dulu sebelum mengisi ulang `transactions` dan `category_budgets`.

### C-2. [FIXED] `SyncManager.pullCategories` menghapus kategori lokal tanpa memigrasikan referensi transaksi/budget
- **File:Line:** [`SyncManager.kt:285-287`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt#L285-L287)
- **Problem:** Saat terjadi tabrakan nama kategori (`existingByName != null && existingByName.id != remote.id`), kategori lokal langsung dihapus dengan `categoryDao.delete(existingByName)` tanpa memindahkan `categoryId` transaksi atau `category_budgets` ke `remote.id`.
- **Evidence:** Menghapus kategori lokal memicu FK `ON DELETE CASCADE` (budget kategori hilang) dan `ON DELETE SET NULL` (riwayat transaksi kehilangan kategori).
- **Fix:** `insert(remote)` terlebih dahulu → jalankan remapping `transactionDao.updateTransactionsCategory(oldId, remote.id)` dan remap `category_budgets` → baru hapus `existingByName`.

### C-3. [FIXED] Transfer & Pelunasan Hutang tertimpa menjadi `EXPENSE` pada mode *Expense Only*
- **File:Line:** [`AddEditTransactionScreen.kt:288-290`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/transaction/AddEditTransactionScreen.kt#L288-L290)
- **Problem:** Blok `else if (!formState.isEditing) { LaunchedEffect(Unit) { viewModel.updateType("EXPENSE") } }` tetap berjalan meskipun layar dibuka dengan `startTransfer = true` (dari tombol **Transfer** atau **Lunasi via Transfer** di tab Dompet).
- **Evidence:** Guard tidak mengecualikan `formState.type != "TRANSFER"`.
- **Fix:** Ubah guard menjadi `else if (!formState.isEditing && formState.type != "TRANSFER")`.

---

## 2. High

### H-1. [FIXED] Quick Settings Tile & App Shortcut masih membuka `MainActivity`, bukan `TransparentVoiceActivity`
- **File:Line:** [`VoiceTileService.kt:14-17`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/service/VoiceTileService.kt#L14-L17), [`shortcuts.xml:9-14`](file:///C:/Rivaldi/Track-app/app/src/main/res/xml/shortcuts.xml#L9-L14), [`MainActivity.kt:255`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/MainActivity.kt#L255)
- **Problem:** Kedua pemicu suara cepat masih mengirim `Intent` ke `MainActivity` dengan extra `START_VOICE_IMMEDIATELY = true`, sehingga membuka UI penuh aplikasi (`AddEditTransactionScreen`) alih-alih pop-up *Speech-to-Text*.
- **Evidence:** Commit `d67b9b4` hanya memindahkan `VoiceWidgetProvider.kt` ke `TransparentVoiceActivity`.
- **Fix:** Arahkan `VoiceTileService` dan `shortcuts.xml` langsung ke `TransparentVoiceActivity`.

### H-2. [FIXED] Home Screen Widget berisiko menyimpan `PendingIntent` lama (`MainActivity`)
- **File:Line:** [`VoiceWidgetProvider.kt:20-36`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/widget/VoiceWidgetProvider.kt#L20-L36), [`voice_widget_info.xml:5`](file:///C:/Rivaldi/Track-app/app/src/main/res/xml/voice_widget_info.xml#L5), [`AndroidManifest.xml:80-90`](file:///C:/Rivaldi/Track-app/app/src/main/AndroidManifest.xml#L80-L90)
- **Problem:** `updatePeriodMillis="0"`, `requestCode = 0`, tidak ada `action` eksplisit, dan tidak menangani `Intent.ACTION_MY_PACKAGE_REPLACED`.
- **Evidence:** Widget yang sudah terpasang sebelum commit `d67b9b4` dapat tetap memakai `PendingIntent` lama yang ter-cache oleh launcher setelah update APK.
- **Fix:** Tangani `MY_PACKAGE_REPLACED` di manifest & `VoiceWidgetProvider.onReceive()` untuk me-refresh seluruh widget aktif, gunakan `requestCode = appWidgetId`, dan set `action` eksplisit.

### H-3. [FIXED] (Security) Bypass Biometric Lock lewat Intent extra `START_VOICE_IMMEDIATELY`
- **File:Line:** [`MainActivity.kt:104-106`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/MainActivity.kt#L104-L106), [`AndroidManifest.xml:26-37`](file:///C:/Rivaldi/Track-app/app/src/main/AndroidManifest.xml#L26-L37)
- **Problem:** `MainActivity` berstatus `android:exported="true"`. Aplikasi eksternal mana pun dapat mengirim extra `START_VOICE_IMMEDIATELY = true` untuk menyetel `isAuthenticated = true` dan **melewati kunci biometrik** ke seluruh aplikasi.
- **Fix:** Hapus bypass `isAuthenticated = true` dari `MainActivity` dan pindahkan seluruh trigger suara cepat ke `TransparentVoiceActivity`.

### H-4. [FIXED] Transaksi dari NFC, Voice Widget, dan Voice Batch tidak memiliki `accountId`
- **File:Line:** [`NfcViewModel.kt:196`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/nfc/NfcViewModel.kt#L196), [`TransparentVoiceActivity.kt:200,306`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/voice/TransparentVoiceActivity.kt#L200), [`TransactionViewModel.kt:394`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/transaction/TransactionViewModel.kt#L394)
- **Problem:** Transaksi dari NFC dan `TransparentVoiceActivity` tersimpan dengan `accountId = null`, sedangkan `saveBatchTransactions` tidak memanggil `ensureDefaultAccount()` jika `selectedAccountId == null`.
- **Evidence:** `AccountDao` menghitung saldo dengan `WHERE t.accountId = a.id`, sehingga transaksi tersebut hilang dari saldo dompet dan dari `allTimeBalance` di Dashboard.
- **Fix:** Inject `AccountRepository` dan selalu isi `accountId = accountRepository.ensureDefaultAccount().id` (sekaligus fallback di `saveBatchTransactions`).

### H-5. [FIXED] `FirestoreMapper.dblOrZero` mengubah angka integer menjadi `0.0`
- **File:Line:** [`FirestoreMapper.kt:52-56`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/FirestoreMapper.kt#L52-L56)
- **Problem:** Hanya mengecek `f.has("doubleValue")`. Jika Firestore menyimpan angka bulat sebagai `integerValue`, nilainya diam-diam menjadi `0.0` (menghapus nominal transaksi, budget, dan `initialBalance`).
- **Fix:** Tambahkan fallback `else if (f.has("integerValue")) f.getString("integerValue").toDoubleOrNull() ?: 0.0`.

### H-6. [FIXED] Exception tak tertangani di `SyncManager` dapat membuat aplikasi crash
- **File:Line:** [`SyncManager.kt:69,96,319`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt#L69)
- **Problem:** `syncScope = CoroutineScope(Dispatchers.IO)` tidak memiliki `SupervisorJob()` maupun `CoroutineExceptionHandler`. `startSync()` dan `pullCategoryBudgets()` tidak dibungkus `try/catch` (mis. `SQLiteConstraintException` saat menarik budget yang kategorinya belum ada).
- **Fix:** Gunakan `CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)` dan bungkus body `startSync()` serta `categoryBudgetDao.insert(remote)` dalam `try/catch`.

### H-7. [FIXED] `SyncManager.performInitialSync` tidak meng-upload `budget_settings` dan `category_budgets`
- **File:Line:** [`SyncManager.kt:230-268`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt#L230-L268)
- **Problem:** Pada registrasi akun baru, hanya kategori, grup, akun, transfer, dan transaksi yang di-push ke Firestore; pengaturan anggaran terlewat.
- **Fix:** Push `budgetSettingDao.getBudgetSettingSync()` dan seluruh `categoryBudgetDao.getAllBudgets().first()` saat initial sync.

### H-8. [FIXED] Ekspor PDF & CSV menghitung ganda transfer dan memasukkan penyesuaian saldo
- **File:Line:** [`MainActivity.kt:406,431`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/MainActivity.kt#L406), [`PdfExporter.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/PdfExporter.kt), [`CsvExporter.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/CsvExporter.kt)
- **Problem:** `getTransactionsByDateRange()` mengembalikan kedua leg setiap transfer serta baris `isAdjustment = true`, lalu exporter menjumlahkan semuanya ke total pemasukan/pengeluaran.
- **Fix:** Saring baris `isAdjustment` dan deduplikasi / kecualikan `transferId != null` sesuai preferensi filter statistik sebelum dikirim ke `PdfExporter`/`CsvExporter`.

### H-9. [FIXED] Mengedit transaksi mereset `createdAt`, `recurringDayOfMonth`, dan `lastGeneratedDate`
- **File:Line:** [`TransactionViewModel.kt:505-529`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/transaction/TransactionViewModel.kt#L505-L529)
- **Problem:** Saat menyimpan hasil edit, ViewModel membuat objek `TransactionEntity(...)` baru dengan `createdAt = System.currentTimeMillis()` dan field recurring bernilai `null`.
- **Evidence:** Mengacak urutan daftar transaksi, merusak deduplikasi `createdAt` saat sync, serta menghapus jadwal tanggal transaksi berulang.
- **Fix:** Simpan objek `TransactionEntity` asli di state form dan gunakan `.copy(...)` untuk field yang berubah.

### H-10. [FIXED] Migrasi kategori saat hapus di `CustomKeywordScreen` tidak di-sync ke Firestore
- **File:Line:** [`CustomKeywordScreen.kt:99-103`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/settings/CustomKeywordScreen.kt#L99-L103)
- **Problem:** `confirmDeleteAndMigrate` memanggil `transactionRepository.updateTransactionsCategory()` yang menjalankan query SQL mentah tanpa mem-push transaksi yang berubah ke Firestore.
- **Evidence:** Setelah logout/login ulang, transaksi yang sudah dimigrasikan akan kembali mengarah ke kategori lama (atau `null`).
- **Fix:** Ambil daftar transaksi terdampak lalu panggil `syncManager.pushTransaction()` untuk tiap transaksi (atau jalankan migrasi lewat repository).

---

## 3. Medium

### M-1. [FIXED] Menghapus transfer dari layar Search meninggalkan *orphan leg*
- **File:Line:** [`SearchTransactionViewModel.kt:103`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/search/SearchTransactionViewModel.kt#L103)
- **Problem:** `deleteTransaction()` memanggil `transactionRepository.deleteById()` langsung tanpa mengecek `transferId` (berbeda dengan `DashboardViewModel.kt:220-226`).
- **Impact:** Salah satu leg transfer terhapus sementara leg pasangannya tetap ada dan merusak saldo akun tersebut secara permanen.
- **Fix:** Cek `tx?.transferId`; jika tidak null, panggil `transferRepository.deleteTransfer(transferId)`.

### M-2. [FIXED] Transaksi transfer tampil ganda di hasil Pencarian
- **File:Line:** [`SearchTransactionViewModel.kt:57-65`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/search/SearchTransactionViewModel.kt#L57-L65)
- **Problem:** `searchTransactions` tidak memanggil `TransferPresentationHelper.dedupeTransferPairs()` dan tidak mengisi `transferLabel`/`accountName`.
- **Impact:** Kedua leg transfer muncul terpisah dan menggelembungkan `totalExpense` / `totalIncome` di ringkasan pencarian.
- **Fix:** Gunakan `dedupeTransferPairs` dan `mapTransferPairs` seperti di `DashboardViewModel`.

### M-3. [FIXED] Konversi `Transaction ↔ Transfer` tidak atomik
- **File:Line:** [`TransferRepository.kt:184-218`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/repository/TransferRepository.kt#L184-L218)
- **Problem:** `replaceTransactionWithTransfer` dan `replaceTransferWithTransaction` melakukan insert/delete terpisah di luar `database.withTransaction`.
- **Fix:** Bungkus seluruh mutasi DB lokal dalam satu `database.withTransaction { ... }`, lalu panggil sync setelah transaksi sukses.

### M-4. [FIXED] `MIGRATION_17_18` edge case saat tabel `profiles` kosong
- **File:Line:** [`TrackItDatabase.kt:572-605`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/TrackItDatabase.kt#L572-L605)
- **Problem:** Jika tabel `profiles` kosong, hanya `default_cash_1` yang dibuat, tetapi baris transaksi lama tetap dipetakan ke `'default_cash_' || profileId`. Transaksi dengan `profileId != 1` tidak terhubung ke akun mana pun.
- **Fix:** Kumpulkan distinct `profileId` dari `transactions` juga (atau arahkan ke `default_cash_1` bila akun tujuannya tidak ada).

### M-5. [FIXED] `CategoryDetailViewModel` mengabaikan 3 toggle filter statistik
- **File:Line:** [`CategoryDetailViewModel.kt:89-92`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/chart/category_detail/CategoryDetailViewModel.kt#L89-L92)
- **Problem:** Memanggil `getSpendingByCategoryAndType` tanpa membaca `PreferencesManager` (`includeTransfers`, `includeAdjustments`, `includeDebt`), sehingga persentase kategori bisa berbeda dengan `ChartViewModel`.
- **Fix:** Observe ketiga flag dari `PreferencesManager` dan teruskan ke query.

### M-6. [DEFERRED] `forgiveDebtAccount` terklasifikasi sebagai *adjustment*, bukan *debt*
- *Catatan:* Membutuhkan kolom penanda baru di schema Room (mis. `isDebtForgiveness`) agar tidak memicu bump ke DB `v20` saat ini; dijadwalkan pada pembaruan schema berikutnya.
- **File:Line:** [`TransferRepository.kt:246-254`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/repository/TransferRepository.kt#L246-L254), [`TransactionDao.kt:47-64`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/dao/TransactionDao.kt#L47-L64)
- **Problem:** Mengikhlaskan hutang membuat transaksi `isAdjustment = true, transferId = null`, sehingga dikontrol oleh toggle `includeAdjustments` bukan `includeDebt`.

### M-7. [FIXED] Kelemahan resolusi konflik & orphan legs saat `SyncManager.pullTransactions`
- **File:Line:** [`SyncManager.kt:177,187,448`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt#L177)
- **Problem:** Deduplikasi `getByCreatedAt()` rawan bentrok pada timestamp yang sama; pull menimpa edit lokal terbaru tanpa membandingkan `updatedAt`; dan `pullTransfers()` melewati transfer yang akunnya hilang sementara `pullTransactions()` tetap menyimpan leg-nya (menyebabkan query `NOT EXISTS` di `TransactionDao` salah mengklasifikasikan orphan).
- **Fix:** Bandingkan `updatedAt` sebelum overwrite; validasi keberadaan `accountId`/`transferId` sebelum insert leg.

### M-8. [FIXED] Metadata sync tidak lengkap (`deleteGroup` & `disableRecurringChain`)
- **File:Line:** [`AccountRepository.kt:151`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/repository/AccountRepository.kt#L151), [`TransactionRepository.kt:106-114`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/repository/TransactionRepository.kt#L106-L114)
- **Problem:** `deleteGroup` mem-push `it.copy(groupId = null)` tanpa memperbarui `updatedAt`; `disableRecurringChain` hanya mem-push `current` dan `parent`, meninggalkan child recurring lain tetap aktif di Firestore.

### M-9. [FIXED] `ensureDefaultAccount()` berpotensi mem-push `default_cash_1` sebelum sync awal selesai
- **File:Line:** [`MainActivity.kt:360`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/MainActivity.kt#L360), [`AccountsViewModel.kt:55`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/accounts/AccountsViewModel.kt#L55)
- **Problem:** Saat login di perangkat baru/install ulang, `ensureDefaultAccount()` dapat langsung membuat dan meng-upload `default_cash_1` ke Firestore sebelum pull awal selesai.

### M-10. [FIXED] `TransparentVoiceActivity` berpotensi membuka instance lama / nominal transfer terpotong
- **File:Line:** [`VoiceWidgetProvider.kt:24-26`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/widget/VoiceWidgetProvider.kt#L24-L26), [`TransactionViewModel.kt:126`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/transaction/TransactionViewModel.kt#L126)
- **Problem:** `FLAG_ACTIVITY_CLEAR_TOP` tanpa `singleInstance`/`CLEAR_TASK` dapat mengembalikan state lama; dan `(outgoingLeg.amount - incomingLeg.amount).coerceAtLeast(0.0)` memotong selisih negatif menjadi `0` saat mengedit transfer dengan `incoming > outgoing`.

---

## 4. Low, Spec Gaps & Code Smells

1. **[FIXED] Default ikon akun tidak terpilih:** [`AccountFormScreen.kt:44,52`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/accounts/AccountFormScreen.kt#L44) memakai default `"wallet"`, sedangkan `iconChoices` berisi `"account_balance_wallet"`.
2. **[FIXED] Validasi input saldo longgar:** [`AccountFormScreen.kt:119,241`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/accounts/AccountFormScreen.kt#L119) dan [`AdjustBalanceScreen.kt:51,98`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/accounts/AdjustBalanceScreen.kt#L51) menerima string invalid seperti `"12-34"` lalu diam-diam fallback ke `0.0` / `currentBalance`.
3. **[OPSIONAL] API repository belum terhubung ke UI (Spec §2):** `reorderAccounts`, `reorderGroups`, `restoreTransferBundle` (Undo hapus transfer), dan `getTransactionsByAccount` (riwayat per akun) belum punya pemanggil UI; query `getTotalSpentInMonthSync` / `getTotalSpentByCategoryInMonthSync` / `getSpendingByCategory` / `countExpensesForDaySync` di `TransactionDao.kt` masih hardcode `transferId IS NULL AND isAdjustment = 0`.
4. **[FIXED] Error swallowing:** `FirestoreMapper.kt` mengembalikan `null` di blok `catch` tanpa log; `TransactionViewModel.kt:264` diam-diam mengembalikan `left` pada pembagian nol (kini mengembalikan `Double.NaN` agar ditolak oleh `evaluateMathExpression`).
5. **[SEBAGIAN — `SELECT *` FIXED] Batas ukuran file & duplikasi (`.agent/AGENTS.md` & Fowler Baseline):**
   - File > 800 baris: `AddEditTransactionScreen.kt` (~1.100 baris), `TrackItDatabase.kt` (~892 baris) *(opsional refactor)*.
   - *Duplicated Code*: subquery transfer/debt 18 baris diulang 4 kali di `TransactionDao.kt`; blok `combine(analyticsFlags)` diulang di `DashboardViewModel.kt` dan `ChartViewModel.kt` *(opsional refactor)*.
   - **[FIXED]** `TrackItDatabase.kt` (`MIGRATION_18_19`) kini menggunakan daftar kolom eksplisit, bukan `INSERT INTO ... SELECT *`.
6. **[SEBAGIAN — Test `H-5` ditambahkan] Cakupan pengujian belum lengkap (Spec §3 & AGENTS.md):** Regresi `dblOrZero` (`integerValue`) sudah ditambahkan di `FirestoreMapperAccountsTest.kt`; unit/migration test untuk `MIGRATION_17_18`, `MIGRATION_18_19`, `TransferRepository`, `AccountRepository`, `SyncManager`, dan alur transfer di `TransactionViewModel` masih disarankan untuk tahap berikutnya.

---

## 5. Catatan Scope Creep (Axis: Spec Compliance)
- **Penghapusan penuh fitur Profil** (sesuai persetujuan user pada sesi `/grill-me`): penghapusan `ProfileEntity`/`ProfileDao`/`ProfileRepository`/`ProfileManagementScreen`, `profileId`, penambahan `MIGRATION_18_19` (`version = 19`), dan penulisan ulang `BottomNavBar.kt` (menghapus animasi bounce/switcher/badge).
- **Penghapusan file root:** `implementation_plan.md` dan `weddingplanner.md`.
- **Argumen navigasi tambahan:** `AddTransaction` menambah `startTransfer`, `fromAccountId`, `toAccountId`, `prefillAmount` (mendukung prefill pelunasan hutang).

---

## Pre-Conclusion Audit (`/find-bugs` Phase 5)
- **File yang direview penuh / diverifikasi diff:** `VoiceWidgetProvider.kt`, `VoiceTileService.kt`, `TransparentVoiceActivity.kt`, `AndroidManifest.xml`, `voice_widget_info.xml`, `widget_voice.xml`, `shortcuts.xml`, `themes.xml`, `TrackItApp.kt`, `MainActivity.kt`, `TrackItDatabase.kt`, `DatabaseModule.kt`, `TransactionDao.kt`, `AccountDao.kt`, `AccountGroupDao.kt`, `TransferDao.kt`, `AccountRepository.kt`, `TransferRepository.kt`, `TransferPresentationHelper.kt`, `FirestoreMapper.kt`, `SyncManager.kt`, `PdfExporter.kt`, `CsvExporter.kt`, `CustomKeywordScreen.kt`, `CategoryDetailViewModel.kt`, `ChartViewModel.kt`, `DashboardViewModel.kt`, `SearchTransactionViewModel.kt`, `TransactionViewModel.kt`, `AddEditTransactionScreen.kt`, `AccountFormScreen.kt`, `AdjustBalanceScreen.kt`, `NfcViewModel.kt`.
- **Checklist Keamanan:**
  - Injection / XSS / Cryptography / DoS: tidak ditemukan isu baru.
  - Auth/Authorization: **Ditemukan H-3** (bypass biometrik via exported Intent extra `START_VOICE_IMMEDIATELY`).
  - Data integrity / Race conditions / State / Business logic: **Ditemukan C-1 s/d C-3, H-1 s/d H-10, M-1 s/d M-10**.
- **Belum diverifikasi secara runtime:** Eksekusi Gradle test, perilaku migrasi aktual di emulator SQLite, dan perilaku caching launcher HP pengguna (perlu konfirmasi apakah pemicu yang ditekan adalah *Home Screen Widget*, *Quick Settings Tile*, atau *App Shortcut*).
