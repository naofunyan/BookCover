package com.naofunyan.bookcover.extractor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class BitmapDecodeUtilsInstrumentedTest {

    private lateinit var context: Context
    private lateinit var testDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testDir = File(context.cacheDir, "exif_instrumented_tests").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    /**
     * Generates a 120x60 JPEG with a pure RED top-left quadrant and pure BLUE everywhere else,
     * then tags it with the requested EXIF orientation via Android's native ExifInterface.
     */
    private fun createAsymmetricExifJpeg(fileName: String, exifOrientation: Int): File {
        val file = File(testDir, fileName)
        val src = createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(src)
            canvas.drawColor(Color.BLUE)
            val redPaint = Paint().apply {
                color = Color.RED
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, 60f, 30f, redPaint)

            FileOutputStream(file).use { out ->
                assertTrue(src.compress(Bitmap.CompressFormat.JPEG, 100, out))
            }
        } finally {
            src.recycle()
        }

        val exif = ExifInterface(file.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation.toString())
        exif.saveAttributes()
        return file
    }

    private fun isPredominantlyRed(pixel: Int): Boolean =
        Color.red(pixel) > 180 && Color.green(pixel) < 80 && Color.blue(pixel) < 80

    private fun isPredominantlyBlue(pixel: Int): Boolean =
        Color.blue(pixel) > 180 && Color.red(pixel) < 80 && Color.green(pixel) < 80

    @Test
    fun exifRotate90_swapsDimensionsAndMovesRedQuadrantToTopRight() {
        val file = createAsymmetricExifJpeg("rotate90.jpg", ExifInterface.ORIENTATION_ROTATE_90)
        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
            openStream = { FileInputStream(file) },
            reqWidth = 400,
            reqHeight = 400
        )
        assertNotNull(decoded)
        try {
            assertEquals(60, decoded!!.originalWidth)
            assertEquals(120, decoded.originalHeight)
            assertEquals(60, decoded.bitmap.width)
            assertEquals(120, decoded.bitmap.height)

            // Rotating 90 deg clockwise moves top-left -> top-right
            assertTrue("Expected RED in top-right", isPredominantlyRed(decoded.bitmap.getPixel(45, 15)))
            assertTrue("Expected BLUE in top-left", isPredominantlyBlue(decoded.bitmap.getPixel(15, 15)))
            assertTrue("Expected BLUE in bottom-right", isPredominantlyBlue(decoded.bitmap.getPixel(45, 105)))
        } finally {
            decoded!!.bitmap.recycle()
        }
    }

    @Test
    fun exifRotate180_preservesDimensionsAndMovesRedQuadrantToBottomRight() {
        val file = createAsymmetricExifJpeg("rotate180.jpg", ExifInterface.ORIENTATION_ROTATE_180)
        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
            openStream = { FileInputStream(file) },
            reqWidth = 400,
            reqHeight = 400
        )
        assertNotNull(decoded)
        try {
            assertEquals(120, decoded!!.originalWidth)
            assertEquals(60, decoded.originalHeight)
            assertEquals(120, decoded.bitmap.width)
            assertEquals(60, decoded.bitmap.height)

            // Rotating 180 deg moves top-left -> bottom-right
            assertTrue("Expected RED in bottom-right", isPredominantlyRed(decoded.bitmap.getPixel(105, 45)))
            assertTrue("Expected BLUE in top-left", isPredominantlyBlue(decoded.bitmap.getPixel(15, 15)))
        } finally {
            decoded!!.bitmap.recycle()
        }
    }

    @Test
    fun exifRotate270_swapsDimensionsAndMovesRedQuadrantToBottomLeft() {
        val file = createAsymmetricExifJpeg("rotate270.jpg", ExifInterface.ORIENTATION_ROTATE_270)
        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
            openStream = { FileInputStream(file) },
            reqWidth = 400,
            reqHeight = 400
        )
        assertNotNull(decoded)
        try {
            assertEquals(60, decoded!!.originalWidth)
            assertEquals(120, decoded.originalHeight)
            assertEquals(60, decoded.bitmap.width)
            assertEquals(120, decoded.bitmap.height)

            // Rotating 270 deg clockwise moves top-left -> bottom-left
            assertTrue("Expected RED in bottom-left", isPredominantlyRed(decoded.bitmap.getPixel(15, 105)))
            assertTrue("Expected BLUE in top-right", isPredominantlyBlue(decoded.bitmap.getPixel(45, 15)))
            assertTrue("Expected BLUE in top-left", isPredominantlyBlue(decoded.bitmap.getPixel(15, 15)))
        } finally {
            decoded!!.bitmap.recycle()
        }
    }
}
