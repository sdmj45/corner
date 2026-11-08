package com.thecorner.di

import android.content.Context
import androidx.room.Room
import com.thecorner.data.local.CornerDatabase
import com.thecorner.data.local.dao.CardTombstoneDao
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardTransactionDao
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
    fun provideDatabase(@ApplicationContext context: Context): CornerDatabase =
        Room.databaseBuilder(
            context,
            CornerDatabase::class.java,
            CornerDatabase.DATABASE_NAME,
        )
            // Foreign keys guarantee that no transaction outlives, orphaned,
            // the permanent deletion of its card.
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(*CornerDatabase.ALL_MIGRATIONS)
            // No fallbackToDestructiveMigration: losing the family's cards during
            // an update would be unacceptable. Every schema change must ship an
            // explicit, tested migration.
            .build()

    @Provides
    fun provideGiftCardDao(database: CornerDatabase): GiftCardDao = database.giftCardDao()

    @Provides
    fun provideTombstoneDao(database: CornerDatabase): CardTombstoneDao =
        database.cardTombstoneDao()

    @Provides
    fun provideTransactionDao(database: CornerDatabase): GiftCardTransactionDao =
        database.giftCardTransactionDao()
}
