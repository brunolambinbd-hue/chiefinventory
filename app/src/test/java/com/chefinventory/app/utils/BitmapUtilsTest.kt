package com.chefinventory.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BitmapUtilsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBitmapUtils_ValidFileUri_DecodesArgb8888Bitmap() {
        // Create a dummy bitmap file in context cache directory
        val file = File(context.cacheDir, "test_image.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val uri = Uri.fromFile(file)
        val decoded = BitmapUtils.getBitmapFromUri(context, uri)

        assertThat(decoded).isNotNull()
        assertThat(decoded?.config).isEqualTo(Bitmap.Config.ARGB_8888)

        // Cleanup
        file.delete()
    }

    @Test
    @Config(sdk = [27])
    @CoveredRequirement("6.1.1.9")
    fun testBitmapUtils_LegacyApi27_DecodesBitmapViaMediaStore() {
        val file = File(context.cacheDir, "test_legacy_api27.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val uri = Uri.fromFile(file)
        val decoded = BitmapUtils.getBitmapFromUri(context, uri)

        assertThat(decoded).isNotNull()
        assertThat(decoded?.config).isEqualTo(Bitmap.Config.ARGB_8888)

        file.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBitmapUtils_Rgb565Bitmap_ConvertsToArgb8888() {
        val file = File(context.cacheDir, "test_rgb565.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val uri = Uri.fromFile(file)
        val decoded = BitmapUtils.getBitmapFromUri(context, uri)

        assertThat(decoded).isNotNull()
        assertThat(decoded?.config).isEqualTo(Bitmap.Config.ARGB_8888)

        file.delete()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testBitmapUtils_InvalidUri_ReturnsNull() {
        val mockContext = mock<Context>()
        whenever(mockContext.contentResolver).thenThrow(RuntimeException("ContentResolver error"))

        val invalidUri = Uri.parse("file:///invalid.png")
        val decoded = BitmapUtils.getBitmapFromUri(mockContext, invalidUri)

        assertThat(decoded).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveBitmapToInternalStorage_SavesFileToInternalStorageDirectoryAndReturnsValidUri() {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val fileName = "test_recipe_image_persistent.jpg"

        val savedUri = BitmapUtils.saveBitmapToInternalStorage(context, bitmap, fileName)

        assertThat(savedUri).isNotNull()
        val expectedFile = File(context.filesDir, "recipe_images/$fileName")
        assertThat(expectedFile.exists()).isTrue()
        assertThat(expectedFile.length()).isGreaterThan(0L)

        // Cleanup
        expectedFile.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testScaleBitmapToMaxDimension_ScalesLargeBitmapToMaxDimensionAndPreservesAspectRatio() {
        val largeBitmap = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        val scaled = BitmapUtils.scaleBitmapToMaxDimension(largeBitmap, maxDimension = 1920)

        assertThat(scaled.width).isAtMost(1920)
        assertThat(scaled.height).isAtMost(1920)
        assertThat(scaled.width).isEqualTo(1920)
        assertThat(scaled.height).isEqualTo(1440)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBitmapUtils_ExhaustiveBranchCoverage() {
        // 1. scaleBitmapToMaxDimension with small bitmap (width <= max && height <= max) -> returns same instance
        val smallBitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val sameScaled = BitmapUtils.scaleBitmapToMaxDimension(smallBitmap, maxDimension = 1920)
        assertThat(sameScaled).isSameInstanceAs(smallBitmap)

        // 2. scaleBitmapToMaxDimension with height > width large bitmap
        val tallBitmap = Bitmap.createBitmap(2000, 4000, Bitmap.Config.ARGB_8888)
        val scaledTall = BitmapUtils.scaleBitmapToMaxDimension(tallBitmap, maxDimension = 1920)
        assertThat(scaledTall.height).isEqualTo(1920)
        assertThat(scaledTall.width).isEqualTo(960)

        // 3. saveBitmapToInternalStorage when directory does NOT exist vs ALREADY exists
        val imagesDir = File(context.filesDir, "recipe_images")
        if (imagesDir.exists()) imagesDir.deleteRecursively()
        assertThat(imagesDir.exists()).isFalse()

        // First save creates recipe_images directory
        val uri1 = BitmapUtils.saveBitmapToInternalStorage(context, smallBitmap, "small1.jpg")
        assertThat(imagesDir.exists()).isTrue()
        assertThat(File(uri1.path!!).exists()).isTrue()

        // Second save when recipe_images directory ALREADY exists
        val uri2 = BitmapUtils.saveBitmapToInternalStorage(context, smallBitmap, "small2.jpg")
        assertThat(File(uri2.path!!).exists()).isTrue()

        // 4. saveBitmapToInternalStorage with large bitmap -> scaledBitmap != bitmap (triggers recycle)
        val uri3 = BitmapUtils.saveBitmapToInternalStorage(context, tallBitmap, "large.jpg")
        assertThat(File(uri3.path!!).exists()).isTrue()

        // 5. scaleBitmapToMaxDimension with default maxDimension parameter (default = 1920)
        val defaultScaled = BitmapUtils.scaleBitmapToMaxDimension(tallBitmap)
        assertThat(defaultScaled.height).isEqualTo(1920)

        // 6. scaleBitmapToMaxDimension with width <= max (1000) AND height > max (3000)
        val tallNarrowBitmap = Bitmap.createBitmap(1000, 3000, Bitmap.Config.ARGB_8888)
        val scaledNarrow = BitmapUtils.scaleBitmapToMaxDimension(tallNarrowBitmap, maxDimension = 1920)
        assertThat(scaledNarrow.height).isEqualTo(1920)
        assertThat(scaledNarrow.width).isEqualTo(640)

        // 7. ensureArgb8888 with ARGB_8888 vs RGB_565 (or non-ARGB_8888)
        val argbBitmap = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)
        assertThat(BitmapUtils.ensureArgb8888(argbBitmap)).isSameInstanceAs(argbBitmap)

        val rgbBitmap = Bitmap.createBitmap(50, 50, Bitmap.Config.RGB_565)
        val converted = BitmapUtils.ensureArgb8888(rgbBitmap)
        assertThat(converted.config).isEqualTo(Bitmap.Config.ARGB_8888)
    }
}
