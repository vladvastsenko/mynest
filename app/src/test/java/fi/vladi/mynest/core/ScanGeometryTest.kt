package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class ScanGeometryTest{
    @Test fun fullPageAndLimit(){
        assertTrue(validQuad(fullQuad))
        assertEquals(1200 to 2400,rectifiedSize(fullQuad,2000,4000))
    }
    @Test fun rejectsCrossingAndDegenerateCorners(){
        assertFalse(validQuad(listOf(fullQuad[0],fullQuad[2],fullQuad[1],fullQuad[3])))
        assertFalse(validQuad(List(4){ScanPoint(0f,0f)}))
    }
}
