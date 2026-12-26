package com.trackit.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.trackit.app.data.local.dao.AccountDao
import com.trackit.app.data.local.dao.AccountGroupDao
import com.trackit.app.data.local.dao.BudgetSettingDao
import com.trackit.app.data.local.dao.CategoryDao
import com.trackit.app.data.local.dao.TransactionDao
import com.trackit.app.data.local.dao.TransferDao
import com.trackit.app.data.local.entity.AccountEntity
import com.trackit.app.data.local.entity.AccountGroupEntity
import com.trackit.app.data.local.entity.BudgetSettingEntity
import com.trackit.app.data.local.entity.CategoryEntity
import com.trackit.app.data.local.entity.TransactionEntity
import com.trackit.app.data.local.entity.TransferEntity
import com.trackit.app.data.local.dao.NfcLocationDao
import com.trackit.app.data.local.entity.NfcLocationEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        BudgetSettingEntity::class,
        com.trackit.app.data.local.entity.CategoryBudgetEntity::class,
        NfcLocationEntity::class,
        AccountGroupEntity::class,
        AccountEntity::class,
        TransferEntity::class
    ],
    version = 19,
    exportSchema = false
)
abstract class TrackItDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun budgetSettingDao(): BudgetSettingDao
    abstract fun categoryBudgetDao(): com.trackit.app.data.local.dao.CategoryBudgetDao
    abstract fun nfcLocationDao(): NfcLocationDao
    abstract fun accountGroupDao(): AccountGroupDao
    abstract fun accountDao(): AccountDao
    abstract fun transferDao(): TransferDao

    companion object {
        /**
         * Migration from version 1 to 2: Add customKeywords column to categories table.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN customKeywords TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN type TEXT NOT NULL DEFAULT 'EXPENSE'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN type TEXT NOT NULL DEFAULT 'EXPENSE'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create profiles table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `iconName` TEXT NOT NULL, 
                        `colorHex` TEXT NOT NULL, 
                        `createdAt` INTEGER NOT NULL
                    )
                """)
                
                // Add default profile
                val time = System.currentTimeMillis()
                db.execSQL("INSERT INTO profiles (id, name, iconName, colorHex, createdAt) VALUES (1, 'Pribadi', 'person', '#1565C0', $time)")

                // Add profileId to existing tables and map existing data to Profile 1
                db.execSQL("ALTER TABLE categories ADD COLUMN profileId INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE transactions ADD COLUMN profileId INTEGER NOT NULL DEFAULT 1")
                
                // Recreate budget_settings table to change primary key from id to profileId
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budget_settings_new` (
                        `profileId` INTEGER PRIMARY KEY NOT NULL, 
                        `monthlyBudget` REAL NOT NULL
                    )
                """)
                db.execSQL("INSERT INTO budget_settings_new (profileId, monthlyBudget) SELECT 1, monthlyBudget FROM budget_settings")
                db.execSQL("DROP TABLE budget_settings")
                db.execSQL("ALTER TABLE budget_settings_new RENAME TO budget_settings")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `category_budgets` (
                        `categoryId` INTEGER NOT NULL,
                        `amount` REAL NOT NULL,
                        `alertPercentage` REAL NOT NULL DEFAULT 0.9,
                        `lastWarningMonth` TEXT NOT NULL DEFAULT '',
                        `profileId` INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY(`categoryId`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """)
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add mode & weddingProfileId columns to profiles table
                db.execSQL("ALTER TABLE profiles ADD COLUMN mode TEXT NOT NULL DEFAULT 'EXPENSE'")
                db.execSQL("ALTER TABLE profiles ADD COLUMN weddingProfileId TEXT")

                // Create wedding_profiles table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_profiles` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `groomName` TEXT NOT NULL,
                        `brideName` TEXT NOT NULL,
                        `weddingDate` INTEGER NOT NULL,
                        `totalBudgetCap` REAL NOT NULL DEFAULT 0,
                        `religionType` TEXT NOT NULL DEFAULT 'ISLAM',
                        `religionDetail` TEXT,
                        `culturalPresetGroom` TEXT,
                        `culturalPresetBride` TEXT,
                        `createdAt` INTEGER NOT NULL
                    )
                """)

                // Create wedding_tasks table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_tasks` (
                        `taskId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `phaseMonth` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT,
                        `pic` TEXT NOT NULL DEFAULT 'BOTH',
                        `isCompleted` INTEGER NOT NULL DEFAULT 0,
                        `dueDate` INTEGER,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_tasks_weddingProfileId` ON `wedding_tasks` (`weddingProfileId`)")

                // Create wedding_documents table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_documents` (
                        `docId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `docName` TEXT NOT NULL,
                        `ownerType` TEXT NOT NULL DEFAULT 'BOTH',
                        `isCompleted` INTEGER NOT NULL DEFAULT 0,
                        `localFilePath` TEXT,
                        `adminCost` REAL NOT NULL DEFAULT 0,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_documents_weddingProfileId` ON `wedding_documents` (`weddingProfileId`)")

                // Create wedding_expenses table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_expenses` (
                        `expenseId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `totalEstimated` REAL NOT NULL,
                        `totalPaid` REAL NOT NULL DEFAULT 0,
                        `paidBySource` TEXT NOT NULL DEFAULT 'BERSAMA',
                        `paymentStatus` TEXT NOT NULL DEFAULT 'UNPAID',
                        `notes` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_expenses_weddingProfileId` ON `wedding_expenses` (`weddingProfileId`)")

                // Create wedding_payment_terms table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_payment_terms` (
                        `termId` TEXT NOT NULL PRIMARY KEY,
                        `expenseId` TEXT NOT NULL,
                        `termName` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `dueDate` INTEGER NOT NULL,
                        `isPaid` INTEGER NOT NULL DEFAULT 0,
                        `paidDate` INTEGER,
                        FOREIGN KEY(`expenseId`) REFERENCES `wedding_expenses`(`expenseId`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_payment_terms_expenseId` ON `wedding_payment_terms` (`expenseId`)")

                // Create wedding_guests table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_guests` (
                        `guestId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `guestName` TEXT NOT NULL,
                        `phoneNumber` TEXT,
                        `groupAllocation` TEXT NOT NULL DEFAULT 'TEMAN_CPP',
                        `sessionTarget` TEXT NOT NULL DEFAULT 'KEDUANYA',
                        `estimatedPax` INTEGER NOT NULL DEFAULT 2,
                        `rsvpStatus` TEXT NOT NULL DEFAULT 'PENDING',
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_guests_weddingProfileId` ON `wedding_guests` (`weddingProfileId`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // wedding_vendors table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_vendors` (
                        `vendorId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `picName` TEXT,
                        `phoneNumber` TEXT,
                        `instagramHandle` TEXT,
                        `contractValue` REAL NOT NULL DEFAULT 0,
                        `notes` TEXT,
                        `status` TEXT NOT NULL DEFAULT 'PROSPEK',
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_vendors_weddingProfileId` ON `wedding_vendors` (`weddingProfileId`)")

                // wedding_seserahan table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_seserahan` (
                        `itemId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `itemName` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL DEFAULT 1,
                        `estimatedPrice` REAL NOT NULL DEFAULT 0,
                        `status` TEXT NOT NULL DEFAULT 'BELUM_BELI',
                        `notes` TEXT,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_seserahan_weddingProfileId` ON `wedding_seserahan` (`weddingProfileId`)")

                // wedding_committee table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_committee` (
                        `memberId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `memberName` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `side` TEXT NOT NULL DEFAULT 'KELUARGA_CPP',
                        `phoneNumber` TEXT,
                        `uniformDescription` TEXT,
                        `fabricMeters` REAL NOT NULL DEFAULT 0,
                        `uniformStatus` TEXT NOT NULL DEFAULT 'BELUM_DIBAGI',
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_committee_weddingProfileId` ON `wedding_committee` (`weddingProfileId`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // wedding_events table (tab acara: Akad, Resepsi, Siraman, dll.)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_events` (
                        `eventId` TEXT NOT NULL PRIMARY KEY,
                        `weddingProfileId` TEXT NOT NULL,
                        `eventName` TEXT NOT NULL,
                        `eventDate` INTEGER NOT NULL,
                        `eventLocation` TEXT,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`weddingProfileId`) REFERENCES `wedding_profiles`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_events_weddingProfileId` ON `wedding_events` (`weddingProfileId`)")

                // wedding_rundown_items table (baris timetable per acara)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `wedding_rundown_items` (
                        `itemId` TEXT NOT NULL PRIMARY KEY,
                        `eventId` TEXT NOT NULL,
                        `timeStart` TEXT NOT NULL,
                        `durationMinutes` INTEGER NOT NULL DEFAULT 15,
                        `sessionTitle` TEXT NOT NULL,
                        `pic` TEXT,
                        `mcScript` TEXT,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(`eventId`) REFERENCES `wedding_events`(`eventId`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wedding_rundown_items_eventId` ON `wedding_rundown_items` (`eventId`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wedding_profiles ADD COLUMN quote TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wedding_profiles ADD COLUMN quoteEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE wedding_profiles ADD COLUMN quoteFontSize TEXT NOT NULL DEFAULT 'SEDANG'")
                db.execSQL("ALTER TABLE wedding_profiles ADD COLUMN quoteFontStyle TEXT NOT NULL DEFAULT 'ITALIC'")
            }
        }

        /**
         * Migration 11 → 12: Add profileId to wedding_profiles for 1:1 link with ProfileEntity.
         * Default is 0 (unlinked) for existing data.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wedding_profiles ADD COLUMN profileId INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("PRAGMA foreign_keys=OFF")

                // 1. Migrate categories: id (Long -> String/TEXT)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `categories_new` (
                        `id` TEXT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `iconName` TEXT NOT NULL, 
                        `colorHex` TEXT NOT NULL, 
                        `customKeywords` TEXT NOT NULL DEFAULT '', 
                        `type` TEXT NOT NULL DEFAULT 'EXPENSE', 
                        `isHidden` INTEGER NOT NULL DEFAULT 0, 
                        `profileId` INTEGER NOT NULL DEFAULT 1, 
                        PRIMARY KEY(`id`)
                    )
                """)
                db.execSQL("""
                    INSERT INTO `categories_new` (`id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden`, `profileId`)
                    SELECT CAST(`id` AS TEXT), `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden`, `profileId` FROM `categories`
                """)
                db.execSQL("DROP TABLE `categories`")
                db.execSQL("ALTER TABLE `categories_new` RENAME TO `categories`")

                // 2. Migrate category_budgets: categoryId (Long -> String/TEXT)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `category_budgets_new` (
                        `categoryId` TEXT NOT NULL, 
                        `amount` REAL NOT NULL, 
                        `alertPercentage` REAL NOT NULL DEFAULT 0.9, 
                        `lastWarningMonth` TEXT NOT NULL DEFAULT '', 
                        `profileId` INTEGER NOT NULL DEFAULT 1, 
                        PRIMARY KEY(`categoryId`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON DELETE CASCADE
                    )
                """)
                db.execSQL("""
                    INSERT INTO `category_budgets_new` (`categoryId`, `amount`, `alertPercentage`, `lastWarningMonth`, `profileId`)
                    SELECT CAST(`categoryId` AS TEXT), `amount`, `alertPercentage`, `lastWarningMonth`, `profileId` FROM `category_budgets`
                """)
                db.execSQL("DROP TABLE `category_budgets`")
                db.execSQL("ALTER TABLE `category_budgets_new` RENAME TO `category_budgets`")

                // 3. Migrate transactions: id (Long -> String/TEXT), categoryId (Long -> String/TEXT)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transactions_new` (
                        `id` TEXT NOT NULL, 
                        `amount` REAL NOT NULL, 
                        `description` TEXT NOT NULL, 
                        `categoryId` TEXT, 
                        `date` INTEGER NOT NULL, 
                        `createdAt` INTEGER NOT NULL, 
                        `isRecurring` INTEGER NOT NULL DEFAULT 0, 
                        `recurringType` TEXT, 
                        `recurringDayOfMonth` INTEGER, 
                        `type` TEXT NOT NULL DEFAULT 'EXPENSE', 
                        `profileId` INTEGER NOT NULL DEFAULT 1, 
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON DELETE SET NULL
                    )
                """)
                db.execSQL("""
                    INSERT INTO `transactions_new` (`id`, `amount`, `description`, `categoryId`, `date`, `createdAt`, `isRecurring`, `recurringType`, `recurringDayOfMonth`, `type`, `profileId`)
                    SELECT CAST(`id` AS TEXT), `amount`, `description`, CAST(`categoryId` AS TEXT), `date`, `createdAt`, `isRecurring`, `recurringType`, `recurringDayOfMonth`, `type`, `profileId` FROM `transactions`
                """)
                db.execSQL("DROP TABLE `transactions`")
                db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")

                db.execSQL("PRAGMA foreign_keys=ON")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `wedding_tasks` ADD COLUMN `completedDate` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `parentRecurringId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `lastGeneratedDate` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `nfc_locations` (
                        `locationId` TEXT NOT NULL,
                        `locationName` TEXT NOT NULL,
                        `isUserCustom` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`locationId`)
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `wedding_rundown_items`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_events`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_committee`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_seserahan`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_vendors`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_guests`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_payment_terms`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_expenses`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_documents`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_tasks`")
                db.execSQL("DROP TABLE IF EXISTS `wedding_profiles`")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `profiles_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL
                    )
                """)
                db.execSQL("""
                    INSERT INTO `profiles_new` (`id`, `name`, `iconName`, `colorHex`, `createdAt`, `mode`)
                    SELECT `id`, `name`, `iconName`, `colorHex`, `createdAt`, `mode` FROM `profiles` WHERE `mode` != 'WEDDING'
                """)
                db.execSQL("DROP TABLE `profiles`")
                db.execSQL("ALTER TABLE `profiles_new` RENAME TO `profiles`")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()

                // 1. Create new Account Groups, Accounts, and Transfers tables (no profileId)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `account_groups` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `accounts` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `currency` TEXT NOT NULL DEFAULT 'IDR',
                        `initialBalance` REAL NOT NULL DEFAULT 0.0,
                        `iconName` TEXT NOT NULL DEFAULT 'account_balance_wallet',
                        `colorHex` TEXT NOT NULL DEFAULT '#1565C0',
                        `groupId` TEXT,
                        `sortOrder` INTEGER NOT NULL DEFAULT 0,
                        `excludeFromAllAccounts` INTEGER NOT NULL DEFAULT 0,
                        `kind` TEXT NOT NULL DEFAULT 'REGULAR',
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`groupId`) REFERENCES `account_groups`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_groupId` ON `accounts` (`groupId`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transfers` (
                        `id` TEXT NOT NULL,
                        `fromAccountId` TEXT NOT NULL,
                        `toAccountId` TEXT NOT NULL,
                        `date` INTEGER NOT NULL,
                        `note` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`fromAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`toAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_fromAccountId` ON `transfers` (`fromAccountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_toAccountId` ON `transfers` (`toAccountId`)")

                // 2. Preserve old profiles as Account Groups + default 'Tunai' account per old profile
                val createdAccountIds = mutableSetOf<String>()
                var createdCount = 0
                val profileCursor = db.query("SELECT id, name FROM profiles ORDER BY id ASC")
                profileCursor.use {
                    while (it.moveToNext()) {
                        val oldProfileId = it.getLong(0)
                        val oldName = it.getString(1).ifBlank { "Profil $oldProfileId" }
                        val groupId = "group_profile_$oldProfileId"
                        val defaultAccountId = "default_cash_$oldProfileId"
                        db.execSQL(
                            """
                            INSERT OR IGNORE INTO `account_groups`
                            (`id`, `name`, `sortOrder`, `createdAt`, `updatedAt`)
                            VALUES (?, ?, ?, ?, ?)
                            """.trimIndent(),
                            arrayOf(groupId, oldName, createdCount, now, now)
                        )
                        db.execSQL(
                            """
                            INSERT OR IGNORE INTO `accounts`
                            (`id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`)
                            VALUES (?, 'Tunai', 'IDR', 0.0, 'payments', '#2E7D32', ?, ?, 0, 'REGULAR', ?, ?)
                            """.trimIndent(),
                            arrayOf(defaultAccountId, groupId, createdCount, now, now)
                        )
                        createdAccountIds.add(defaultAccountId)
                        createdCount++
                    }
                }
                // Edge case: ensure every distinct profileId referenced by transactions has a backing account (M-4)
                val txProfileCursor = db.query("SELECT DISTINCT profileId FROM transactions ORDER BY profileId ASC")
                txProfileCursor.use {
                    while (it.moveToNext()) {
                        val txProfileId = it.getLong(0)
                        val accountId = "default_cash_$txProfileId"
                        if (createdAccountIds.add(accountId)) {
                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO `accounts`
                                (`id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`)
                                VALUES (?, ?, 'IDR', 0.0, 'payments', '#2E7D32', NULL, ?, 0, 'REGULAR', ?, ?)
                                """.trimIndent(),
                                arrayOf(accountId, if (txProfileId == 1L) "Tunai" else "Tunai $txProfileId", createdCount, now, now)
                            )
                            createdCount++
                        }
                    }
                }
                if (createdCount == 0) {
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO `accounts`
                        (`id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`)
                        VALUES ('default_cash_1', 'Tunai', 'IDR', 0.0, 'payments', '#2E7D32', NULL, 0, 0, 'REGULAR', ?, ?)
                        """.trimIndent(),
                        arrayOf(now, now)
                    )
                }

                // 3. Stage child & parent data in FK-free *_tmp tables first (prevents FK cascade wiping data - C-1)
                db.execSQL("""
                    CREATE TABLE `transactions_tmp` AS
                    SELECT
                        `id`, `amount`, `description`, `categoryId`, `date`, `createdAt`,
                        `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`,
                        `lastGeneratedDate`, `type`, 'default_cash_' || `profileId` AS `accountId`,
                        NULL AS `transferId`, 0 AS `isAdjustment`
                    FROM `transactions`
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE `category_budgets_tmp` AS
                    SELECT `categoryId`, `amount`, `alertPercentage`, `lastWarningMonth`
                    FROM `category_budgets`
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE `categories_tmp` AS
                    SELECT `id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden`
                    FROM `categories`
                """.trimIndent())

                // 4. Drop old child tables before parent
                db.execSQL("DROP TABLE `transactions`")
                db.execSQL("DROP TABLE `category_budgets`")
                db.execSQL("DROP TABLE `categories`")

                // 5. Recreate categories first (parent)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `customKeywords` TEXT NOT NULL DEFAULT '',
                        `type` TEXT NOT NULL DEFAULT 'EXPENSE',
                        `isHidden` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `categories` (`id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden`)
                    SELECT `id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden` FROM `categories_tmp`
                """.trimIndent())
                db.execSQL("DROP TABLE `categories_tmp`")

                // 6. Recreate transactions with exact FK & indices
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `description` TEXT NOT NULL,
                        `categoryId` TEXT,
                        `date` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `isRecurring` INTEGER NOT NULL,
                        `recurringType` TEXT,
                        `recurringDayOfMonth` INTEGER,
                        `parentRecurringId` TEXT,
                        `lastGeneratedDate` INTEGER,
                        `type` TEXT NOT NULL DEFAULT 'EXPENSE',
                        `accountId` TEXT,
                        `transferId` TEXT,
                        `isAdjustment` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `transactions` (
                        `id`, `amount`, `description`, `categoryId`, `date`, `createdAt`,
                        `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`,
                        `lastGeneratedDate`, `type`, `accountId`, `transferId`, `isAdjustment`
                    )
                    SELECT
                        `id`, `amount`, `description`, `categoryId`, `date`, `createdAt`,
                        `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`,
                        `lastGeneratedDate`, `type`, `accountId`, `transferId`, `isAdjustment`
                    FROM `transactions_tmp`
                """.trimIndent())
                db.execSQL("DROP TABLE `transactions_tmp`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transferId` ON `transactions` (`transferId`)")

                // 7. Recreate category_budgets with exact FK
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `category_budgets` (
                        `categoryId` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `alertPercentage` REAL NOT NULL DEFAULT 0.9,
                        `lastWarningMonth` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`categoryId`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT OR REPLACE INTO `category_budgets` (`categoryId`, `amount`, `alertPercentage`, `lastWarningMonth`)
                    SELECT `categoryId`, `amount`, `alertPercentage`, `lastWarningMonth` FROM `category_budgets_tmp`
                """.trimIndent())
                db.execSQL("DROP TABLE `category_budgets_tmp`")

                // 8. Recreate budget_settings with single global row id = 'default'
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `budget_settings_new` (
                        `id` TEXT NOT NULL,
                        `monthlyBudget` REAL NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `budget_settings_new` (`id`, `monthlyBudget`)
                    SELECT 'default', `monthlyBudget` FROM `budget_settings` ORDER BY `profileId` ASC LIMIT 1
                """.trimIndent())
                db.execSQL("DROP TABLE `budget_settings`")
                db.execSQL("ALTER TABLE `budget_settings_new` RENAME TO `budget_settings`")

                // 9. Drop profiles table
                db.execSQL("DROP TABLE IF EXISTS `profiles`")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                fun hasTable(tableName: String): Boolean {
                    db.query(
                        "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                        arrayOf(tableName)
                    ).use { return it.moveToFirst() }
                }

                fun hasColumn(tableName: String, columnName: String): Boolean {
                    db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                        val nameIdx = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) {
                            if (nameIdx >= 0 && cursor.getString(nameIdx) == columnName) return true
                        }
                        return false
                    }
                }

                // If coming from v17 -> new v18 (already migrated), nothing left to do.
                val needsCleanup = hasTable("profiles") || hasColumn("transactions", "profileId") ||
                    hasColumn("accounts", "profileId") || hasColumn("account_groups", "profileId") ||
                    hasColumn("transfers", "profileId") || hasColumn("categories", "profileId") ||
                    hasColumn("budget_settings", "profileId") || hasColumn("category_budgets", "profileId")
                if (!needsCleanup) return

                val now = System.currentTimeMillis()

                // 1. Account Groups -> Accounts -> Transfers (stage child tables without FK first)
                if (hasColumn("account_groups", "profileId") || hasColumn("accounts", "profileId") || hasColumn("transfers", "profileId")) {
                    db.execSQL("CREATE TABLE `account_groups_tmp` AS SELECT `id`, `name`, `sortOrder`, `createdAt`, `updatedAt` FROM `account_groups`")
                    db.execSQL("""
                        CREATE TABLE `accounts_tmp` AS SELECT
                            `id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`,
                            `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`
                        FROM `accounts`
                    """.trimIndent())
                    db.execSQL("CREATE TABLE `transfers_tmp` AS SELECT `id`, `fromAccountId`, `toAccountId`, `date`, `note`, `createdAt`, `updatedAt` FROM `transfers`")

                    db.execSQL("DROP TABLE `transfers`")
                    db.execSQL("DROP TABLE `accounts`")
                    db.execSQL("DROP TABLE `account_groups`")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `account_groups` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `sortOrder` INTEGER NOT NULL DEFAULT 0,
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                    """.trimIndent())
                    db.execSQL("INSERT INTO `account_groups` (`id`, `name`, `sortOrder`, `createdAt`, `updatedAt`) SELECT `id`, `name`, `sortOrder`, `createdAt`, `updatedAt` FROM `account_groups_tmp`")
                    db.execSQL("DROP TABLE `account_groups_tmp`")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `accounts` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `currency` TEXT NOT NULL DEFAULT 'IDR',
                            `initialBalance` REAL NOT NULL DEFAULT 0.0,
                            `iconName` TEXT NOT NULL DEFAULT 'account_balance_wallet',
                            `colorHex` TEXT NOT NULL DEFAULT '#1565C0',
                            `groupId` TEXT,
                            `sortOrder` INTEGER NOT NULL DEFAULT 0,
                            `excludeFromAllAccounts` INTEGER NOT NULL DEFAULT 0,
                            `kind` TEXT NOT NULL DEFAULT 'REGULAR',
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`id`),
                            FOREIGN KEY(`groupId`) REFERENCES `account_groups`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                        )
                    """.trimIndent())
                    db.execSQL("INSERT INTO `accounts` (`id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`) SELECT `id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt` FROM `accounts_tmp`")
                    db.execSQL("DROP TABLE `accounts_tmp`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_groupId` ON `accounts` (`groupId`)")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `transfers` (
                            `id` TEXT NOT NULL,
                            `fromAccountId` TEXT NOT NULL,
                            `toAccountId` TEXT NOT NULL,
                            `date` INTEGER NOT NULL,
                            `note` TEXT NOT NULL DEFAULT '',
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`id`),
                            FOREIGN KEY(`fromAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                            FOREIGN KEY(`toAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())
                    db.execSQL("INSERT INTO `transfers` (`id`, `fromAccountId`, `toAccountId`, `date`, `note`, `createdAt`, `updatedAt`) SELECT `id`, `fromAccountId`, `toAccountId`, `date`, `note`, `createdAt`, `updatedAt` FROM `transfers_tmp`")
                    db.execSQL("DROP TABLE `transfers_tmp`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_fromAccountId` ON `transfers` (`fromAccountId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_toAccountId` ON `transfers` (`toAccountId`)")
                }

                // 2. Categories -> Transactions & Category Budgets (stage child tables without FK first)
                if (hasColumn("categories", "profileId") || hasColumn("transactions", "profileId") || hasColumn("category_budgets", "profileId")) {
                    db.execSQL("""
                        CREATE TABLE `transactions_tmp` AS SELECT
                            `id`, `amount`, `description`, `categoryId`, `date`, `createdAt`,
                            `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`,
                            `lastGeneratedDate`, `type`, `accountId`, `transferId`, `isAdjustment`
                        FROM `transactions`
                    """.trimIndent())
                    db.execSQL("CREATE TABLE `category_budgets_tmp` AS SELECT `categoryId`, `amount`, `alertPercentage`, `lastWarningMonth` FROM `category_budgets`")
                    db.execSQL("CREATE TABLE `categories_tmp` AS SELECT `id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden` FROM `categories`")

                    db.execSQL("DROP TABLE `transactions`")
                    db.execSQL("DROP TABLE `category_budgets`")
                    db.execSQL("DROP TABLE `categories`")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `categories` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `iconName` TEXT NOT NULL,
                            `colorHex` TEXT NOT NULL,
                            `customKeywords` TEXT NOT NULL DEFAULT '',
                            `type` TEXT NOT NULL DEFAULT 'EXPENSE',
                            `isHidden` INTEGER NOT NULL DEFAULT 0,
                            PRIMARY KEY(`id`)
                        )
                    """.trimIndent())
                    db.execSQL("INSERT INTO `categories` (`id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden`) SELECT `id`, `name`, `iconName`, `colorHex`, `customKeywords`, `type`, `isHidden` FROM `categories_tmp`")
                    db.execSQL("DROP TABLE `categories_tmp`")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `transactions` (
                            `id` TEXT NOT NULL,
                            `amount` REAL NOT NULL,
                            `description` TEXT NOT NULL,
                            `categoryId` TEXT,
                            `date` INTEGER NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `isRecurring` INTEGER NOT NULL,
                            `recurringType` TEXT,
                            `recurringDayOfMonth` INTEGER,
                            `parentRecurringId` TEXT,
                            `lastGeneratedDate` INTEGER,
                            `type` TEXT NOT NULL DEFAULT 'EXPENSE',
                            `accountId` TEXT,
                            `transferId` TEXT,
                            `isAdjustment` INTEGER NOT NULL DEFAULT 0,
                            PRIMARY KEY(`id`),
                            FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                        )
                    """.trimIndent())
                    db.execSQL("INSERT INTO `transactions` (`id`, `amount`, `description`, `categoryId`, `date`, `createdAt`, `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`, `lastGeneratedDate`, `type`, `accountId`, `transferId`, `isAdjustment`) SELECT `id`, `amount`, `description`, `categoryId`, `date`, `createdAt`, `isRecurring`, `recurringType`, `recurringDayOfMonth`, `parentRecurringId`, `lastGeneratedDate`, `type`, `accountId`, `transferId`, `isAdjustment` FROM `transactions_tmp`")
                    db.execSQL("DROP TABLE `transactions_tmp`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_accountId` ON `transactions` (`accountId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_transferId` ON `transactions` (`transferId`)")

                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `category_budgets` (
                            `categoryId` TEXT NOT NULL,
                            `amount` REAL NOT NULL,
                            `alertPercentage` REAL NOT NULL DEFAULT 0.9,
                            `lastWarningMonth` TEXT NOT NULL DEFAULT '',
                            PRIMARY KEY(`categoryId`),
                            FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                    """.trimIndent())
                    db.execSQL("INSERT OR REPLACE INTO `category_budgets` (`categoryId`, `amount`, `alertPercentage`, `lastWarningMonth`) SELECT `categoryId`, `amount`, `alertPercentage`, `lastWarningMonth` FROM `category_budgets_tmp`")
                    db.execSQL("DROP TABLE `category_budgets_tmp`")
                }

                // 3. Budget Settings -> single global row id = 'default'
                if (hasColumn("budget_settings", "profileId")) {
                    db.execSQL("""
                        CREATE TABLE IF NOT EXISTS `budget_settings_new` (
                            `id` TEXT NOT NULL,
                            `monthlyBudget` REAL NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                    """.trimIndent())
                    db.execSQL("""
                        INSERT INTO `budget_settings_new` (`id`, `monthlyBudget`)
                        SELECT 'default', `monthlyBudget` FROM `budget_settings` ORDER BY `profileId` ASC LIMIT 1
                    """.trimIndent())
                    db.execSQL("DROP TABLE `budget_settings`")
                    db.execSQL("ALTER TABLE `budget_settings_new` RENAME TO `budget_settings`")
                }

                // 4. Ensure at least one default account exists & drop profiles table
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `accounts`
                    (`id`, `name`, `currency`, `initialBalance`, `iconName`, `colorHex`, `groupId`, `sortOrder`, `excludeFromAllAccounts`, `kind`, `createdAt`, `updatedAt`)
                    VALUES ('default_cash_1', 'Tunai', 'IDR', 0.0, 'payments', '#2E7D32', NULL, 0, 0, 'REGULAR', ?, ?)
                    """.trimIndent(),
                    arrayOf(now, now)
                )
                db.execSQL("DROP TABLE IF EXISTS `profiles`")
            }
        }

        fun getDefaultCategories(): List<CategoryEntity> = listOf(
            // Expense Categories
            CategoryEntity(name = "Makanan", iconName = "restaurant", colorHex = "#E8963B", type = "EXPENSE"),
            CategoryEntity(name = "Transportasi", iconName = "directions_car", colorHex = "#3D6373", type = "EXPENSE"),
            CategoryEntity(name = "Hiburan", iconName = "movie", colorHex = "#C24D6E", type = "EXPENSE"),
            CategoryEntity(name = "Tagihan", iconName = "receipt_long", colorHex = "#7B61D9", type = "EXPENSE"),
            CategoryEntity(name = "Belanja", iconName = "shopping_bag", colorHex = "#1B6B4F", type = "EXPENSE"),
            CategoryEntity(name = "Kesehatan", iconName = "local_hospital", colorHex = "#4EADAD", type = "EXPENSE"),
            CategoryEntity(name = "Pendidikan", iconName = "school", colorHex = "#D4A843", type = "EXPENSE"),
            CategoryEntity(name = "Lainnya", iconName = "more_horiz", colorHex = "#8B6BB5", type = "EXPENSE"),
            
            // Income Categories
            CategoryEntity(name = "Gaji", iconName = "payments", colorHex = "#2E7D32", type = "INCOME"),
            CategoryEntity(name = "Bonus", iconName = "card_giftcard", colorHex = "#F57F17", type = "INCOME"),
            CategoryEntity(name = "Investasi", iconName = "trending_up", colorHex = "#1565C0", type = "INCOME"),
            CategoryEntity(name = "Lainnya Masuk", iconName = "add_circle", colorHex = "#00838F", type = "INCOME")
        )
    }
}
