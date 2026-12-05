package com.trackit.app.di

import android.content.Context
import androidx.room.Room
import com.trackit.app.data.local.TrackItDatabase
import com.trackit.app.data.local.dao.BudgetSettingDao
import com.trackit.app.data.local.dao.CategoryDao
import com.trackit.app.data.local.dao.NfcLocationDao
import com.trackit.app.data.local.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TrackItDatabase {
        return Room.databaseBuilder(
            context,
            TrackItDatabase::class.java,
            "trackit_database"
        )
        .addMigrations(
            TrackItDatabase.MIGRATION_1_2,
            TrackItDatabase.MIGRATION_2_3,
            TrackItDatabase.MIGRATION_3_4,
            TrackItDatabase.MIGRATION_4_5,
            TrackItDatabase.MIGRATION_5_6,
            TrackItDatabase.MIGRATION_6_7,
            TrackItDatabase.MIGRATION_7_8,
            TrackItDatabase.MIGRATION_8_9,
            TrackItDatabase.MIGRATION_9_10,
            TrackItDatabase.MIGRATION_10_11,
            TrackItDatabase.MIGRATION_11_12,
            TrackItDatabase.MIGRATION_12_13,
            TrackItDatabase.MIGRATION_13_14,
            TrackItDatabase.MIGRATION_14_15,
            TrackItDatabase.MIGRATION_15_16,
            TrackItDatabase.MIGRATION_16_17
        )
        .build()
    }

    @Provides
    fun provideTransactionDao(database: TrackItDatabase): TransactionDao =
        database.transactionDao()

    @Provides
    fun provideCategoryDao(database: TrackItDatabase): CategoryDao =
        database.categoryDao()

    @Provides
    fun provideBudgetSettingDao(database: TrackItDatabase): BudgetSettingDao =
        database.budgetSettingDao()

    @Provides
    fun provideProfileDao(database: TrackItDatabase): com.trackit.app.data.local.dao.ProfileDao =
        database.profileDao()

    @Provides
    fun provideCategoryBudgetDao(database: TrackItDatabase): com.trackit.app.data.local.dao.CategoryBudgetDao =
        database.categoryBudgetDao()

    @Provides
    fun provideNfcLocationDao(database: TrackItDatabase): NfcLocationDao =
        database.nfcLocationDao()
}

