package com.thecorner.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.firestoreSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Firebase services used by family sharing.
 *
 * Only Authentication and Firestore. Neither Cloud Functions nor Cloud Storage
 * is available without a billing account, so every authorisation decision is
 * expressed in the Firestore security rules and there is no server code at
 * all.
 */
@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides
    @Singleton
    fun provideFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        // Firestore's own on-disk cache is switched off on purpose. Room is
        // the single source of truth for cards and balances; a second
        // persistent copy of the same rows would be one more thing able to
        // disagree with it, and the application already works offline without
        // it. Firestore here is a transport, not a store.
        firestoreSettings = firestoreSettings { setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()) }
    }
}
