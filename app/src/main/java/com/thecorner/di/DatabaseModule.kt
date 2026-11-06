package com.thecorner.di

import android.content.Context
import androidx.room.Room
import com.thecorner.data.local.CornerDatabase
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
            // Les clés étrangères garantissent qu'aucune transaction ne survit
            // orpheline à la suppression définitive d'une carte.
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(*CornerDatabase.ALL_MIGRATIONS)
            // Aucun fallbackToDestructiveMigration : perdre les cartes de la famille
            // lors d'une mise à jour serait inacceptable. Chaque évolution de schéma
            // devra fournir une migration explicite et testée.
            .build()

    @Provides
    fun provideGiftCardDao(database: CornerDatabase): GiftCardDao = database.giftCardDao()

    @Provides
    fun provideTransactionDao(database: CornerDatabase): GiftCardTransactionDao =
        database.giftCardTransactionDao()
}
