package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import java.math.BigInteger
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
class FinanceRulesTest{
 @Test fun exactBudgetAndCurrency(){
  val rows=listOf(ExpenseEntry("a","2026-12-10","EUR",100,"Milk",category="supplies"),ExpenseEntry("b","2026-12-11","USD",100,"Milk",category="supplies"),ExpenseEntry("c","2026-11-30","EUR",300,"Car",category="transport"))
  assertEquals(BigInteger.valueOf(100),budgetSpent(ExpenseBudget("2026-12","EUR","supplies",200),rows))
  assertEquals(BigInteger.valueOf(300),monthlySeries(rows,"EUR",YearMonth.parse("2026-12"))[4].second)
  assertEquals(BigInteger.valueOf(100),monthlySeries(rows,"EUR",YearMonth.parse("2026-12")).last().second)
 }
 @Test fun receiptAuthoritativeAcrossAssetsAndManual(){
  val receipt=Receipt("d","Store","2026-12-10","EUR",500)
  val a=Asset(id="a",title="Appliance",purchased="2026-12-10",priceMinor=500)
  val m=ManualExpense(id="m",title="Cost",date="2026-12-10",currency="EUR",minor=600,documentId="d")
  val rows=expenseEntries(listOf(receipt),emptyList(),emptyList(),listOf(a),listOf(AssetDocument("a","d")),listOf(m))
  assertEquals(1,rows.size);assertEquals(500L,rows.single().minor);assertEquals(3,rows.single().sourceKeys.size)
 }
 @Test fun explicitReceiptAssociationAndExclude(){
  val a=Asset(id="a",title="Appliance",purchased="2026-12-10",priceMinor=500)
  val r=Receipt("d","Store","2026-12-10","EUR",700)
  val rows=expenseEntries(listOf(r),emptyList(),emptyList(),listOf(a),labels=listOf(ExpenseLabel("asset:a","assets","d")))
  assertEquals(1,rows.size);assertEquals(700L,rows.single().minor)
  val hidden=expenseEntries(emptyList(),emptyList(),emptyList(),listOf(a),labels=listOf(ExpenseLabel("asset:a",excluded=true)))
  assertTrue(hidden.isEmpty())
 }
 @Test fun totalsDoNotOverflowLong(){
  val a=ExpenseEntry("a","2026-12-10","EUR",Long.MAX_VALUE,"Cost")
  assertEquals(BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.TWO),expenseTotal(listOf(a,a.copy(key="b"))))
 }
}
