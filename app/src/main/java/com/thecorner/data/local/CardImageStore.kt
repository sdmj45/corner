package com.thecorner.data.local

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.DomainResult
import com.thecorner.core.utils.IdGenerator
import com.thecorner.core.utils.domainCatching
import com.thecorner.data.ocr.ImageLoader
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.repository.CardImageRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stockage interne des images de cartes.
 *
 * Les fichiers vivent dans `filesDir/card_images/`, hors de toute portée
 * partagée. La référence enregistrée en base est un simple nom de fichier et
 * non un chemin absolu : le répertoire de données change d'un appareil à
 * l'autre, et une référence relative survit à une restauration.
 */
@Singleton
class CardImageStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
    private val idGenerator: IdGenerator,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CardImageRepository {

    private val directory: File
        get() = File(context.filesDir, DIRECTORY).apply { if (!exists()) mkdirs() }

    override suspend fun store(sourceUri: String): DomainResult<String> =
        withContext(ioDispatcher) {
            val bitmap = imageLoader.load(
                sourceUri.toUri(),
                maxDimension = ImageLoader.MAX_STORAGE_DIMENSION,
            ) ?: return@withContext DomainResult.Failure(DomainError.ImageUnreadable)

            domainCatching {
                val name = "${idGenerator.newId()}.jpg"
                File(directory, name).outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                name
            }
        }

    override suspend fun resolve(reference: String): String? = withContext(ioDispatcher) {
        File(directory, reference).takeIf { it.exists() }?.absolutePath
    }

    override suspend fun delete(reference: String): DomainResult<Unit> =
        withContext(ioDispatcher) {
            domainCatching {
                File(directory, reference).takeIf { it.exists() }?.delete()
                Unit
            }
        }

    private companion object {
        const val DIRECTORY = "card_images"
        const val JPEG_QUALITY = 85
    }
}
