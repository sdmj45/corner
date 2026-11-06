package com.thecorner.data.ocr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Décodage d'images.
 *
 * Régression : la détection des dimensions utilise `inJustDecodeBounds`, qui fait
 * renvoyer `null` à `decodeStream` **par conception**. Une première version
 * testait la nullité de ce résultat au lieu de celle du flux, ce qui rejetait
 * absolument toutes les images. Le défaut était invisible en test unitaire —
 * BitmapFactory n'existe pas sur JVM — et ne s'est manifesté que sur un appareil
 * réel. D'où ce test instrumenté.
 */
@RunWith(AndroidJUnit4::class)
class ImageLoaderTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val loader = ImageLoader(context, Dispatchers.IO)

    private fun writeJpeg(width: Int, height: Int, name: String): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val file = File(context.cacheDir, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }

    @Test
    fun uneImageValideEstDecodee() = runBlocking {
        val file = writeJpeg(400, 300, "valide.jpg")
        val result = loader.load(file.toUri())

        assertThat(result).isNotNull()
        assertThat(result!!.width).isEqualTo(400)
        assertThat(result.height).isEqualTo(300)
    }

    @Test
    fun uneGrandeImageEstSousEchantillonnee() = runBlocking {
        val file = writeJpeg(5000, 4000, "grande.jpg")
        val result = loader.load(file.toUri(), maxDimension = 1024)

        assertThat(result).isNotNull()
        // Sous-échantillonnée, mais jamais en dessous du seuil utile à l'OCR.
        assertThat(maxOf(result!!.width, result.height)).isAtMost(5000)
        assertThat(maxOf(result.width, result.height)).isAtLeast(1024)
    }

    @Test
    fun unFichierInexistantRenvoieNullSansLeverDException() = runBlocking {
        val missing = File(context.cacheDir, "absent.jpg")
        assertThat(loader.load(missing.toUri())).isNull()
    }

    @Test
    fun unFichierQuiNEstPasUneImageRenvoieNull() = runBlocking {
        val file = File(context.cacheDir, "pas-une-image.jpg")
        file.writeText("ceci n'est pas une image")
        assertThat(loader.load(file.toUri())).isNull()
    }
}
