package com.thecorner.di

import javax.inject.Qualifier

/** Répartiteur pour les entrées/sorties (base de données, fichiers, réseau). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Répartiteur pour les calculs (agrégations, analyse OCR). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** Portée coroutine liée au cycle de vie de l'application. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
