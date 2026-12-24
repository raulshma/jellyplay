package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.feature.book.epub.interceptEpubFontRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AndroidEpubFontInterceptTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeFont(name: String, bytes: ByteArray = byteArrayOf(0, 1, 0, 0, 9, 8, 7, 6)): File {
        val fontsDir = tempFolder.newFolder("fonts-${System.nanoTime()}")
        val file = File(fontsDir, name).apply { writeBytes(bytes) }
        return file
    }

    @Test
    fun `serves ttf and otf fonts with mime type ACAO header and exact bytes`() {
        val bytes = byteArrayOf(0, 1, 0, 0, 11, 22, 33, 44, 55)
        val ttf = writeFont("abc-123.ttf", bytes)
        val otf = writeFont("def-456.otf", "OTTO-data".encodeToByteArray())
        val prefix = "https://jellyplay.local/__reader_fonts/"

        val ttfResponse = interceptEpubFontRequest(prefix + "abc-123.ttf", ttf.parentFile)
        assertNotNull(ttfResponse)
        ttfResponse!!
        assertEquals("font/ttf", ttfResponse.mimeType)
        assertEquals(200, ttfResponse.statusCode)
        assertEquals("OK", ttfResponse.reasonPhrase)
        assertEquals("*", ttfResponse.responseHeaders?.get("Access-Control-Allow-Origin"))
        assertEquals(bytes.toList(), ttfResponse.data?.readBytes()?.toList())
        ttfResponse.data?.close()

        val otfResponse = interceptEpubFontRequest(prefix + "def-456.otf", otf.parentFile)
        assertNotNull(otfResponse)
        assertEquals("font/otf", otfResponse!!.mimeType)
        otfResponse.data?.close()
    }

    @Test
    fun `rejects traversal encoded separators subdirectories and wrong extensions`() {
        val file = writeFont("good.ttf")
        val fontsDir = file.parentFile
        File(fontsDir, "sub").mkdirs()
        File(fontsDir, "sub" + File.separator + "nested.ttf").writeBytes(byteArrayOf(0, 1, 0, 0))
        writeFont("evil.exe")
        val prefix = "https://jellyplay.local/__reader_fonts/"

        val badUrls = listOf(
            null,
            "https://jellyplay.local/other/good.ttf",
            "https://other.example/__reader_fonts/good.ttf",
            prefix,
            prefix + "../${fontsDir.name}/good.ttf",
            prefix + "%2e%2e%2f${fontsDir.name}%2fgood.ttf",
            prefix + "..%2F..%2Fgood.ttf",
            prefix + "sub%2Fnested.ttf",
            prefix + "sub/nested.ttf",
            prefix + "..\\good.ttf",
            prefix + "..%5Cgood.ttf",
            prefix + "evil.exe",
            prefix + "good.ttf?foo=1",
            prefix + "missing.ttf",
            prefix + "nested%252Fescape.ttf",
        )
        for (url in badUrls) {
            val response = interceptEpubFontRequest(url, fontsDir)
            if (response != null) {
                response.data?.close()
            }
            assertNull("expected null for $url", response)
        }
        // Symlink escape (where supported): canonical parent must still be fontsDir.
        val outside = File(fontsDir.parentFile, "outside-font.ttf").apply { writeBytes(byteArrayOf(0, 1, 0, 0)) }
        val link = File(fontsDir, "link.ttf")
        try {
            java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
            val linkResponse = interceptEpubFontRequest(prefix + "link.ttf", fontsDir)
            assertNull(linkResponse)
            linkResponse?.data?.close()
        } catch (ignored: Exception) {
            // Filesystem without symlink support — skip link case.
        }
    }
}
