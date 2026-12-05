package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class OcrHintsTest {
    @Test fun labeledFinnishAndRussian() {
        assertEquals(PlateHints("X-120","ABC123"),plateHints("Malli: X-120\nSarjanumero: ABC123","Malli","Sarjanumero"))
        assertEquals(PlateHints("М-10","12345"),plateHints("Модель: М-10\nСерийный номер: 12345","Модель","Серийный номер"))
    }
    @Test fun rejectsAmbiguityAndUnlabelledData() {
        assertEquals(PlateHints(),plateHints("Model: AB1\nModel: AB2\n34567","Model","Serial number"))
        assertEquals(PlateHints(serial="AB123"),plateHints("S/N: AB123","Model","Serial number"))
    }
}
