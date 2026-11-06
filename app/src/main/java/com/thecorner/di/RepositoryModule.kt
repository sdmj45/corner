package com.thecorner.di

import com.thecorner.core.security.AndroidKeystoreSecretCipher
import com.thecorner.core.security.SecretCipher
import com.thecorner.data.ai.GeminiAiProvider
import com.thecorner.data.local.CardImageStore
import com.thecorner.data.ocr.OcrRepositoryImpl
import com.thecorner.data.repository.CardSecretsRepositoryImpl
import com.thecorner.data.repository.GiftCardRepositoryImpl
import com.thecorner.data.repository.TransactionRepositoryImpl
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.repository.CardImageRepository
import com.thecorner.domain.repository.CardSecretsRepository
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.repository.OcrRepository
import com.thecorner.domain.repository.TransactionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * La couche présentation ne connaît que les interfaces du domaine : remplacer
 * l'implémentation locale par une implémentation synchronisée (phase 4) ne
 * nécessitera aucune modification des écrans.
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
     * Unique fournisseur d'assistance. L'interface existe pour que
     * l'application fonctionne sans lui, pas pour en accueillir plusieurs.
     */
    @Binds
    @Singleton
    abstract fun bindAiProvider(impl: GeminiAiProvider): AiProvider
}
