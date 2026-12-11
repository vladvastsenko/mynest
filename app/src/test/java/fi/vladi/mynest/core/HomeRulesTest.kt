package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.math.BigInteger
class HomeRulesTest{
 @Test fun monthlyAnchorRestores31AfterFebruary(){
  val p=HomePayment(id="p",module="subscriptions",title="Internet",due="2027-01-31",currency="EUR",minor=100,months=1,anchor=31)
  val feb=nextHomePayment(p);assertEquals("2027-02-28",feb.due);assertEquals("2027-03-31",nextHomePayment(feb).due)
  assertFalse(nextHomePayment(p.copy(months=0)).active)
  assertNotEquals(paymentExpenseId(p),paymentExpenseId(feb))
 }
 @Test fun meterReadingValidationAndConsumption(){
  val a=MeterReading("a","m","2026-12-01","100.5")
  val b=MeterReading("b","m","2026-12-10","102.75")
  validateMeterReadings(listOf(b,a),LocalDate.parse("2026-12-11"))
  assertEquals("2.25",stockText(meterConsumption(listOf(b,a)).first().second!!))
  assertTrue(runCatching{validateMeterReadings(listOf(a,b.copy(value="90")),LocalDate.parse("2026-12-11"))}.isFailure)
  assertTrue(runCatching{validateMeterReadings(listOf(a,b.copy(date=a.date)),LocalDate.parse("2026-12-11"))}.isFailure)
 }
 @Test fun categoryReconcilesDiscountAndDifference(){
  val receipt=ReceiptBundle(Receipt("r","Shop","2026-12-01","EUR",270),listOf(ReceiptLine("r",0,"Milk","1",200,200),ReceiptLine("r",1,"Soap","1",100,100),ReceiptLine("r",2,"Discount","1",null,-20)))
  val rows=purchaseCategoryTotals(listOf(receipt),"EUR","2026-12",listOf(ShoppingPreference("milk","Milk","Food")),listOf(StockProduct(id="s",title="Soap",category="Home",unit="pc")),emptyList(),emptyList()).toMap()
  assertEquals(BigInteger.valueOf(200),rows["Food"]);assertEquals(BigInteger.valueOf(100),rows["Home"]);assertEquals(BigInteger.valueOf(-30),rows[""])
  assertEquals(BigInteger.valueOf(270),rows.values.fold(BigInteger.ZERO){a,b->a+b})
  assertTrue(purchaseCategoryTotals(listOf(receipt),"USD","2026-12",emptyList(),emptyList(),emptyList(),emptyList()).isEmpty())
 }
 @Test fun favoritesSkipActiveAndKeepUnit(){
  val f=ShoppingPreference("milk","Milk","Food",true,"2","L")
  val p=StockProduct(id="p",title="Milk",unit="L")
  val s=favoriteSuggestions(listOf(f),listOf(p),emptyList()).single()
  assertEquals("p",s.productId);assertEquals("2",s.quantity)
  assertTrue(favoriteSuggestions(listOf(f),listOf(p),listOf(ShoppingItem(title="MILK"))).isEmpty())
  assertEquals("",favoriteSuggestions(listOf(f),listOf(p.copy(unit="pc")),emptyList()).single().quantity)
 }
 @Test fun projectedPetAndPaymentReminders(){
  val p=HomePayment(id="p",module="utilities",title="Water",due="2027-01-01",currency="EUR",minor=100,months=1,anchor=1)
  val pet=Pet("cat","Cat","Cat")
  val r=PetRecord("v","cat","vaccine","Vaccine","2026-12-01","2027-12-01","yearly")
  val result=homeCalendarEntries(emptyList(),listOf(p),listOf(pet),listOf(r))
  assertEquals(setOf("utilities","pets"),result.map{it.module}.toSet())
  assertTrue(result.all{it.automatic})
  assertEquals("yearly",result.first{it.module=="pets"}.repeat)
 }
}
