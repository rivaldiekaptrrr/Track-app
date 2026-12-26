# Implementation Plan: Accounts, Account Groups, Transfer Antar-Akun, Debt & Balance Adjustment

Dokumen ini adalah **rencana implementasi (*implementation plan*)** untuk mengadopsi arsitektur **Accounts (`accounts`)**, **Account Groups (`account_groups`)**, **Transfer Antar-Akun (`transfers` double-entry)**, **Debt Accounts (`kind = 'debt'`)**, dan **Balance Adjustment (`is_adjustment`)** — hasil adaptasi dari Qalta v2.3.1 — ke dalam **TrackIt**.

---

## 0. Prinsip Adaptasi terhadap Arsitektur TrackIt

| Konsep Qalta | Adaptasi di TrackIt | Alasan |
|---|---|---|
| `space_id` (`spaces`) | **`profileId: Long`** (`ProfileEntity`) | TrackIt sudah memisahkan ruang kerja per `profileId` di seluruh tabel (`transactions`, `categories`, `budget_settings`, `category_budgets`). |
| Drizzle SQLite + `deleted_at` triggers | **Room DB v17 → v18** + [`FirestoreRestClient`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/FirestoreRestClient.kt) / [`SyncManager`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt) | TrackIt memakai Room + push/pull REST langsung ke Firestore lewat Repository. |
| `TEXT` UUID Primary Key | **`String` UUID** (konsisten dengan `TransactionEntity.id` & `CategoryEntity.id`) | Kompatibel dengan dokumen Firestore dan menghindari tabrakan ID saat sinkronisasi. |
| `currency` per akun | Default `"IDR"` (siap diperluas di fase multi-currency) | Menjaga skema future-proof tanpa membebani UI saat ini. |
| `1 transfer = 1 header + 2 legs` | Diadopsi **penuh** | Mendukung biaya admin transfer (BCA `-252.500` → GoPay `+250.000`), Top-Up e-Money NFC tanpa *double counting*, dan perhitungan saldo 1 query. |
| `kind = 'debt'` di tabel `accounts` | Diadopsi **penuh** | Hutang/piutang otomatis memakai alur transfer yang sama untuk pinjam, cicilan, pelunasan, dan ikhlaskan (*forgive*). |
| `is_adjustment = 1` | Diadopsi **penuh** | Koreksi saldo aktual tidak mengotori grafik pengeluaran/pemasukan bulanan. |

---

## 1. Skema Database & Migrasi Room (`v17 → v18`)

### 1.1 Entity Baru

1. **`app/src/main/java/com/trackit/app/data/local/entity/AccountGroupEntity.kt`**
   - Tabel: `account_groups`
   - Kolom:
     - `id: String` (PK, UUID)
     - `profileId: Long` (default `1`)
     - `name: String`
     - `sortOrder: Int` (default `0`)
     - `createdAt: Long`
     - `updatedAt: Long`

2. **`app/src/main/java/com/trackit/app/data/local/entity/AccountEntity.kt`**
   - Tabel: `accounts`
   - FK: `groupId` → `account_groups.id` (`ON DELETE SET NULL`)
   - Kolom:
     - `id: String` (PK, UUID)
     - `profileId: Long` (default `1`)
     - `name: String`
     - `currency: String` (default `"IDR"`)
     - `initialBalance: Double` (default `0.0`) — saldo awal; saldo tampil dihitung `initialBalance + SUM(transactions)`
     - `iconName: String` (default `"wallet"`)
     - `colorHex: String` (default `"#1565C0"`)
     - `groupId: String?` (nullable)
     - `sortOrder: Int` (default `0`)
     - `excludeFromAllAccounts: Boolean` (default `false`) — sembunyikan tabungan/dana darurat dari Total Saldo Aktif
     - `kind: String` (default `"REGULAR"`) — `"REGULAR"` atau `"DEBT"`
     - `createdAt: Long`
     - `updatedAt: Long`

3. **`app/src/main/java/com/trackit/app/data/local/entity/TransferEntity.kt`**
   - Tabel: `transfers` (tanpa kolom `amount`; nominal disimpan di 2 baris `transactions`)
   - FK: `fromAccountId` → `accounts.id` (`ON DELETE CASCADE`), `toAccountId` → `accounts.id` (`ON DELETE CASCADE`)
   - Kolom:
     - `id: String` (PK, UUID)
     - `profileId: Long` (default `1`)
     - `fromAccountId: String`
     - `toAccountId: String`
     - `date: Long`
     - `note: String` (default `""`)
     - `createdAt: Long`
     - `updatedAt: Long`

### 1.2 Perubahan pada [`TransactionEntity.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/entity/TransactionEntity.kt)
Tambahkan kolom baru dengan default aman agar data lama tidak rusak:
- `accountId: String? = null` (index)
- `transferId: String? = null` (index)
- `isAdjustment: Boolean = false`

### 1.3 Kategori Sintetis & Konvensi `type`
Definisikan konstanta di `app/src/main/java/com/trackit/app/data/local/entity/SystemCategoryIds.kt`:
- `TRANSFER_OUT = "__transfer_expense__"`, `TRANSFER_IN = "__transfer_income__"`
- `ADJUSTMENT_OUT = "__adjustment_expense__"`, `ADJUSTMENT_IN = "__adjustment_income__"`
- `DEBT_OUT = "__debt_expense__"`, `DEBT_IN = "__debt_income__"`

Untuk menjaga kompatibilitas query analitik di [`TransactionDao.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/dao/TransactionDao.kt):
- Transaksi biasa tetap memakai `amount` positif dengan `type = "EXPENSE"` atau `"INCOME"`.
- Pada perhitungan saldo per akun:
  $$\text{Saldo Akun} = \text{initialBalance} + \sum \begin{cases} +\text{amount} & \text{jika } \text{type} = \text{'INCOME'} \\ -\text{amount} & \text{jika } \text{type} = \text{'EXPENSE'} \end{cases}$$
- Pada perhitungan transfer 2-leg:
  - Leg keluar (`fromAccountId`): `type = "EXPENSE"`, `categoryId = TRANSFER_OUT`, `transferId = transfer.id`, `amount = fromAmount` (positif).
  - Leg masuk (`toAccountId`): `type = "INCOME"`, `categoryId = TRANSFER_IN`, `transferId = transfer.id`, `amount = toAmount` (positif).
  - *(Jika ada biaya admin Rp 2.500: `fromAmount = 252500`, `toAmount = 250000` — selisih otomatis tercatat akurat di kedua saldo akun.)*

### 1.4 Checklist `MIGRATION_17_18`
File yang diubah:
- [`TrackItDatabase.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/TrackItDatabase.kt): naikkan `version = 18`, daftarkan `AccountGroupEntity`, `AccountEntity`, `TransferEntity`, tambah DAO getter & `MIGRATION_17_18`.
- [`DatabaseModule.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/di/DatabaseModule.kt): daftarkan `MIGRATION_17_18` dan provider `AccountGroupDao`, `AccountDao`, `TransferDao`.

Langkah SQL di `MIGRATION_17_18`:
1. `CREATE TABLE IF NOT EXISTS account_groups (...)`
2. `CREATE TABLE IF NOT EXISTS accounts (...)`
3. `CREATE TABLE IF NOT EXISTS transfers (...)`
4. `ALTER TABLE transactions ADD COLUMN accountId TEXT DEFAULT NULL`
5. `ALTER TABLE transactions ADD COLUMN transferId TEXT DEFAULT NULL`
6. `ALTER TABLE transactions ADD COLUMN isAdjustment INTEGER NOT NULL DEFAULT 0`
7. Buat index pada `transactions(accountId)`, `transactions(transferId)`, `accounts(profileId)`, `accounts(groupId)`, `transfers(profileId)`.
8. **Backfill data lama**: untuk setiap baris di `profiles`, buat 1 akun default (`id = "default_cash_${profileId}"`, `name = "Tunai"`, `kind = "REGULAR"`, `iconName = "payments"`), lalu `UPDATE transactions SET accountId = 'default_cash_' || profileId WHERE accountId IS NULL`.

---

## 2. Fase Implementasi

### Fase 1 — Data Layer (Entity, DAO, Migrasi)
- [ ] Buat `AccountGroupEntity`, `AccountEntity`, `TransferEntity`, dan `SystemCategoryIds`.
- [ ] Perbarui `TransactionEntity` & tulis `MIGRATION_17_18` di `TrackItDatabase.kt` + `DatabaseModule.kt`.
- [ ] Buat `AccountGroupDao`: CRUD, `getGroupsByProfile(profileId)`, `updateSortOrders(list)`.
- [ ] Buat `AccountDao`:
  - `getAccountsWithBalance(profileId, kind)`: query `Flow` yang menghitung `totalBalance` dari `initialBalance` + agregasi `transactions`.
  - `updateSortOrders(list)`.
  - `setGroupForAccounts(groupId, accountIds)`.
- [ ] Buat `TransferDao`: CRUD, `getById`, `getLegsByTransferId(transferId)`.
- [ ] Perbarui [`TransactionDao.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/dao/TransactionDao.kt):
  - Tambahkan filter opsional pada query `getTotalSpentInMonth`, `getTotalIncomeInMonth`, `getSpendingByCategoryAndType` agar mengecualikan `transferId IS NOT NULL`, `isAdjustment = 1`, atau kategori `DEBT_*` sesuai toggle preferensi.
  - Tambahkan `getTransactionsByAccount(accountId)`.

### Fase 2 — Domain & Repository Layer
- [ ] Buat `AccountRepository` (`createAccount`, `updateAccount`, `deleteAccount`, `createGroup`, `updateGroup`, `deleteGroup`, `setGroupAccounts`, `reorderAccounts`, `reorderGroups`).
- [ ] Buat `TransferRepository` dengan operasi atomik (`database.withTransaction`):
  - **Validasi**: `requireSameProfile(fromAccountId, toAccountId)` (melempar error jika salah satu akun tidak ada atau beda `profileId`).
  - `createTransfer(fromAccountId, toAccountId, fromAmount, toAmount, date, note)` → 1 row `transfers` + 2 rows `transactions`.
  - `updateTransfer(...)` → update header + kedua leg.
  - `deleteTransfer(transferId)` → hapus kedua leg + header (simpan bundle untuk **Undo** via `restoreTransferBundle`).
  - `replaceTransactionWithTransfer(...)` & `replaceTransferWithTransaction(...)`.
  - `adjustBalance(accountId, targetBalance, date, note)` → hitung `delta = targetBalance - currentBalance`, simpan 1 transaksi dengan `isAdjustment = true`.
  - `getDebtTransferDirection(fromKind, toKind)`: `REGULAR → DEBT` = `THEY_OWE`, `DEBT → REGULAR` = `I_OWE`.
  - `forgiveDebtAccount(accountId)` → buat adjustment/settlement untuk menolkan sisa saldo hutang.
- [ ] Buat helper murni `TransferPresentationHelper.kt`:
  - `dedupeTransferPairs(transactions: List<TransactionEntity>)`: menggabungkan 2 leg dengan `transferId` sama menjadi **1 item ringkasan** pada tampilan *"Semua Akun"* (`DashboardScreen` & `SearchTransactionScreen`).
- [ ] Tambahkan preferensi filter analitik di [`PreferencesManager.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/data/local/PreferencesManager.kt):
  - `includeTransfersInAnalytics: Boolean` (default `false`)
  - `includeAdjustmentsInAnalytics: Boolean` (default `false`)
  - `includeDebtInAnalytics: Boolean` (default `false`)

### Fase 3 — Cloud Sync (Firestore REST)
- [ ] Perbarui [`FirestoreMapper.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/FirestoreMapper.kt):
  - Tambahkan field `accountId`, `transferId`, `isAdjustment` pada `TransactionEntity.toFirestoreJson()` & `toTransactionEntity()`.
  - Tambahkan mapper untuk `AccountGroupEntity`, `AccountEntity`, `TransferEntity`.
- [ ] Perbarui [`SyncManager.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/util/SyncManager.kt):
  - Tambahkan method push/delete untuk `account_groups`, `accounts`, `transfers`.
  - Pada `startSync()` pull paralel, pastikan urutan upsert ke Room menghormati dependensi FK:
    1. `profiles`
    2. `account_groups`
    3. `accounts`
    4. `categories`
    5. `transfers`
    6. `transactions`

### Fase 4 — Navigasi & UI Jetpack Compose
- [ ] Tambahkan rute baru di [`Screen.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/navigation/Screen.kt) & [`TrackItNavHost.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/navigation/TrackItNavHost.kt):
  - `Accounts` (`accounts`) — daftar akun reguler per grup, akun *ungrouped*, dan daftar kontak hutang (`kind = "DEBT"`).
  - `AccountForm` (`account_form?accountId={accountId}&kind={kind}`) — form tambah/edit akun reguler & akun hutang.
  - `AccountGroupForm` (`account_group_form?groupId={groupId}`) — form tambah/edit grup & checklist anggota akun.
  - `AdjustBalance` (`adjust_balance/{accountId}`) — input saldo aktual dengan badge delta real-time (`+` hijau / `−` merah).
- [ ] Perbarui [`AddEditTransactionScreen.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/transaction/AddEditTransactionScreen.kt):
  - Tambahkan tab ke-3: **Transfer** (selain *Pengeluaran* & *Pemasukan*).
  - Dropdown pilih Akun untuk transaksi biasa.
  - Form Transfer 2-sisi (*Dari Akun* ↔ *Ke Akun*) dengan tombol **Swap**, input nominal kirim & terima (mendukung biaya admin).
- [ ] Perbarui [`DashboardScreen.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/dashboard/DashboardScreen.kt):
  - Tampilkan ringkasan *Total Saldo Aktif* (mengecualikan `excludeFromAllAccounts` dan akun `DEBT`) + akses cepat ke layar `Accounts`.
  - Gunakan `dedupeTransferPairs` pada daftar transaksi terbaru agar transfer tampil sebagai 1 baris (`BCA → GoPay`).
- [ ] Perbarui [`SettingsScreen.kt`](file:///C:/Rivaldi/Track-app/app/src/main/java/com/trackit/app/ui/settings/SettingsScreen.kt):
  - Tambahkan toggle: *Sertakan transfer di statistik*, *Sertakan penyesuaian saldo di statistik*, *Sertakan hutang/piutang di statistik*.
- [ ] Integrasi **NFC e-Money** (opsional di akhir Fase 4):
  - Saat hasil scan NFC (`NfcScanBottomSheet`) menunjukkan transaksi **Top Up**, tawarkan opsi *"Catat sebagai Transfer"* dari rekening bank/e-wallet ke akun kartu e-Money agar grafik pengeluaran tidak ganda.

---

## 3. Strategi Pengujian (Wajib Sebelum Merge)

1. **Unit Test (`app/src/test/java/com/trackit/app/data/`)**:
   - `TransferPresentationHelperTest`:
     - Deduplikasi 2 leg transfer dengan `transferId` sama menjadi 1 item.
     - Leg tunggal tetap tampil saat filter per-akun.
   - `BalanceCalculationTest`:
     - Hitung saldo dari `initialBalance` + `INCOME` − `EXPENSE`.
     - Transfer dengan biaya admin (`from = 252.500`, `to = 250.000`) mengubah kedua saldo akun dengan tepat.
     - `excludeFromAllAccounts = true` dan `kind = "DEBT"` tidak masuk ke Total Saldo Aktif.
   - `AdjustBalanceTest`:
     - `targetBalance > currentBalance` → `INCOME` dengan `isAdjustment = true`.
     - `targetBalance < currentBalance` → `EXPENSE` dengan `isAdjustment = true`.
   - `DebtDirectionTest`:
     - `REGULAR → DEBT` = `THEY_OWE`, `DEBT → REGULAR` = `I_OWE`.
   - `FirestoreMapperAccountsTest`:
     - Round-trip JSON Firestore untuk `AccountGroupEntity`, `AccountEntity`, `TransferEntity`, dan kolom baru `TransactionEntity`.
2. **Migration Test**:
   - Pastikan upgrade DB dari `v17 → v18` mempertahankan seluruh transaksi lama dan menghubungkannya ke akun default `Tunai` per profil.
3. **Manual Smoke Test**:
   - Buat grup *Bank* & *E-Wallet*, tambah akun *BCA*, *GoPay*, *Dana Darurat* (`excludeFromAllAccounts`).
   - Lakukan transfer *BCA → GoPay* dengan biaya admin, cek tampilan *"Semua Akun"* (1 kartu) vs per-akun (leg keluar/masuk).
   - Cek grafik statistik: pastikan transfer & penyesuaian saldo tidak menaikkan total pengeluaran saat toggle nonaktif.
   - Logout/login ulang untuk memverifikasi sinkronisasi Firestore memulihkan grup, akun, dan transfer dengan benar.
