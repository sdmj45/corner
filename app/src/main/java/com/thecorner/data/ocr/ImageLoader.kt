package com.thecorner.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.thecorner.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chargement d'une image en mémoire, prêt pour l'analyse.
 *
 * Trois précautions, toutes nécessaires en pratique :
 *
 * 1. **Sous-échantillonnage** : une photo de 50 Mpx décodée telle quelle fait
 *    tomber l'application pour manque de mémoire. On décode d'abord les seules
 *    dimensions, puis on charge à une taille raisonnable.
 * 2. **Rotation EXIF** : une photo prise en portrait est souvent stockée en
 *    paysage avec une balise d'orientation. Sans correction, la reconnaissance
 *    de texte lit une image couchée et ne trouve rien.
 * 3. **Limite haute, pas basse** : on ne réduit jamais en dessous du seuil utile
 *    à l'OCR, sous peine de rendre les petits caractères illisibles.
 */
@Singleton
class ImageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    suspend fun load(uri: Uri, maxDimension: Int = MAX_ANALYSIS_DIMENSION): Bitmap? =
        withContext(ioDispatcher) {
            // Tout est encapsulé : un flux illisible, un format inconnu ou une
            // balise EXIF corrompue ne doivent jamais faire tomber l'application,
            // seulement produire « image illisible ».
            runCatching { decode(uri, maxDimension) }.getOrNull()
        }

    private fun decode(uri: Uri, maxDimension: Int): Bitmap? {
        // Première passe : dimensions seules.
        //
        // Attention : avec inJustDecodeBounds, decodeStream renvoie null **par
        // conception** — il ne remplit que `outWidth`/`outHeight`. Le test de
        // nullité doit donc porter sur le flux, surtout pas sur le résultat du
        // décodage, sinon aucune image n'est jamais acceptée.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Seconde passe : décodage réel, sous-échantillonné.
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null

        // L'orientation est accessoire : une capture d'écran n'a pas d'EXIF, et
        // un fichier au format non géré lève une exception qu'on ignore ici
        // plutôt que de perdre une image parfaitement décodée.
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).rotationDegrees
            } ?: 0
        }.getOrDefault(0)

        return if (rotation == 0) decoded else decoded.rotated(rotation)
    }

    private fun sampleSizeFor(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= maxDimension && h / 2 >= maxDimension) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun Bitmap.rotated(degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
            .also { if (it != this) recycle() }
    }

    companion object {
        /**
         * 2048 px sur le grand côté : assez pour que les caractères d'un numéro
         * de carte restent nets, assez peu pour tenir confortablement en mémoire.
         */
        const val MAX_ANALYSIS_DIMENSION = 2048

        /** Taille de conservation : l'image archivée n'a pas besoin d'être nette. */
        const val MAX_STORAGE_DIMENSION = 1280
    }
}
