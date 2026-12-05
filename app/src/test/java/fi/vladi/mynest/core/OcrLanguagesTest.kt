package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class OcrLanguagesTest {
    @Test fun allSupportedLanguagesHaveModels() {
        assertEquals(languages.map{it.tag}.toSet(),ocrLanguages.keys)
        assertEquals(25,ocrLanguages.values.toSet().size)
        assertEquals("rus",ocrLanguages["ru"])
        assertEquals("ell",ocrLanguages["el"])
        assertEquals("ukr",ocrLanguages["uk"])
    }
}
