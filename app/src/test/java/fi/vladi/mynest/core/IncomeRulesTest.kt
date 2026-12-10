package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import java.time.LocalDate
class IncomeRulesTest{
 @Test fun currencyAndMonthStaySeparate(){
  val rows=listOf(Income(title="Salary",date="2026-01-05",currency="EUR",minor=100),Income(title="Salary",date="2026-02-05",currency="EUR",minor=200),Income(title="Sale",date="2026-01-05",currency="USD",minor=300))
  assertEquals(BigInteger.valueOf(100),incomeTotal(rows,"EUR","2026-01"))
  assertEquals(BigInteger.valueOf(300),incomeTotal(rows,"EUR"))
  assertEquals(BigInteger.valueOf(300),incomeTotal(rows,"USD"))
  assertEquals(BigInteger.valueOf(100),incomeBalance(rows,emptyList(),"EUR","2026-01"))
 }
 @Test fun validatesActualPositiveIncome(){
  val value=Income(title="Salary",date="2026-01-01",currency="EUR",minor=1)
  validateIncome(value,LocalDate.parse("2026-01-02"))
  assertTrue(runCatching{validateIncome(value.copy(minor=0),LocalDate.parse("2026-01-02"))}.isFailure)
  assertTrue(runCatching{validateIncome(value.copy(date="2026-01-03"),LocalDate.parse("2026-01-02"))}.isFailure)
 }
 @Test fun incomeCalendarModule(){assertTrue("income" in calendarModules)}
}
