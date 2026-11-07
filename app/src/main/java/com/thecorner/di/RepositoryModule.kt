package com.thecorner.di

import com.thecorner.core.security.AndroidKeystoreSecretCipher
import com.thecorner.core.security.SecretCipher
import com.thecorner.data.ai.GeminiAiProvider
import com.thecorner.data.family.FirebaseAuthRepository
import com.thecorner.data.family.FirestoreFamilyRepository
import com.thecorner.data.local.CardImageStore
import com.thecorner.data.ocr.OcrRepositoryImpl
import com.thecorner.data.repository.CardSecretsRepositoryImpl
import com.thecorner.data.repository.GiftCardRepositoryImpl
import com.thecorner.data.repository.TransactionRepositoryImpl
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.repository.AuthRepository
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.FamilyRepository
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.OcrRepository
import com.thecorner.domain.repository.TransactionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The presentation layer only ever sees domain interfaces: swapping the local
 * implementation for a synchronised one (phase 4) requires no change to any
 * screen.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindGiftCardRepository(impl: GiftCardRepositoryImpl): GiftCardRepository

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(impl: TransactionRepositoryImpl): TransactionRepository

    @Binds
    @Singleton
    abstract fun bindCardSecretsRepository(impl: CardSecretsRepositoryImpl): CardSecretsRepository

    @Binds
    @Singleton
    abstract fun bindSecretCipher(impl: AndroidKeystoreSecretCipher): SecretCipher

    @Binds
    @Singleton
    abstract fun bindOcrRepository(impl: OcrRepositoryImpl): OcrRepository

    @Binds
    @Singleton
    abstract fun bindCardImageRepository(impl: CardImageStore): CardImageRepository

    /**
     * The single assistant provider. The interface exists so the application
     * can work without one, not so it can host several.
     */
    @Binds
    @Singleton
    abstract fun bindAiProvider(impl: GeminiAiProvider): AiProvider

    // --- Phase 4: family sharing ---

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: FirebaseAuthRepository): AuthRepository

    @Binds
    @Singleton
    abstract fun bindFamilyRepository(impl: FirestoreFamilyRepository): FamilyRepository
}
