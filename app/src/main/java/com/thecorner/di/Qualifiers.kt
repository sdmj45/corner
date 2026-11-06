package com.thecorner.di

import javax.inject.Qualifier

/** Dispatcher for I/O work: database, files, network. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Dispatcher for computation: aggregations, OCR analysis. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** Coroutine scope tied to the application lifecycle. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
