package fi.vladi.mynest.data
import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.Currency
import java.util.UUID
import java.math.BigInteger

@Entity(tableName="manual_expenses",foreignKeys=[ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.SET_NULL)],indices=[Index(value=["documentId"],unique=true)])
data class ManualExpense(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val date:String,val currency:String,val minor:Long,val category:String="personal",val notes:String="",val documentId:String?=null,val module:String="",val recordId:String="")
@Entity(tableName="expense_labels",foreignKeys=[ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["receiptId"],onDelete=ForeignKey.SET_NULL)],indices=[Index("receiptId")])
data class ExpenseLabel(@PrimaryKey val sourceKey:String,val category:String="",val receiptId:String?=null,val excluded:Boolean=false)
@Entity(tableName="expense_budgets",primaryKeys=["month","currency","category"])
data class ExpenseBudget(val month:String,val currency:String,val category:String="",val limitMinor:Long)
val expenseCategories=setOf("personal","assets","transport","care","supplies","shopping","documents","utilities","subscriptions","pets","medicine","calendar","other")
fun validExpenseCategory(value:String)=value in expenseCategories||value.startsWith("custom:")&&value.removePrefix("custom:").isNotBlank()&&value.length<=128
fun validateExpenseCurrency(code:String){require(code.length==3&&code==code.uppercase(java.util.Locale.ROOT)&&Currency.getInstance(code).defaultFractionDigits in 0..4)}
@Dao interface FinanceDao{
 @Query("SELECT * FROM manual_expenses WHERE id=:id") suspend fun expense(id:String):ManualExpense?
 @Query("SELECT * FROM manual_expenses ORDER BY date DESC,id") fun expenses():Flow<List<ManualExpense>>
 @Query("SELECT * FROM expense_labels WHERE sourceKey=:key") suspend fun label(key:String):ExpenseLabel?
 @Query("SELECT * FROM expense_labels") fun labels():Flow<List<ExpenseLabel>>
 @Query("SELECT * FROM expense_budgets ORDER BY month DESC,currency,category") fun budgets():Flow<List<ExpenseBudget>>
 @Upsert suspend fun upsertExpense(e:ManualExpense)
 @Transaction suspend fun save(e:ManualExpense){
  require(e.title.isNotBlank()&&e.minor>=0&&validExpenseCategory(e.category))
  require(LocalDate.parse(e.date)<=LocalDate.now());validateExpenseCurrency(e.currency)
  require(e.module in setOf("","assets","transport","care","supplies","shopping","documents","calendar","utilities","subscriptions","pets","medicine"))
  require(e.module.isBlank()==e.recordId.isBlank())
  upsertExpense(e)
 }
 @Query("DELETE FROM manual_expenses WHERE id=:id") suspend fun deleteExpense(id:String)
 @Upsert suspend fun upsertLabel(l:ExpenseLabel)
 @Transaction suspend fun saveLabel(l:ExpenseLabel){
  require(l.sourceKey.isNotBlank()&&(l.category.isBlank()||validExpenseCategory(l.category)))
  require(l.receiptId==null||!l.sourceKey.startsWith("receipt:"))
  upsertLabel(l)
 }
 @Query("DELETE FROM expense_labels WHERE sourceKey=:key") suspend fun resetLabel(key:String)
 @Upsert suspend fun upsertBudget(b:ExpenseBudget)
 @Transaction suspend fun saveBudget(b:ExpenseBudget){
  require(YearMonth.parse(b.month).toString()==b.month&&b.limitMinor>0)
  validateExpenseCurrency(b.currency);require(b.category.isBlank()||validExpenseCategory(b.category))
  upsertBudget(b)
 }
 @Query("DELETE FROM expense_budgets WHERE month=:month AND currency=:currency AND category=:category") suspend fun deleteBudget(month:String,currency:String,category:String)
}
data class ExpenseFilter(val month:String="",val currency:String="",val category:String="",val query:String="")
fun filterExpenses(entries:List<ExpenseEntry>,f:ExpenseFilter)=entries.filter{e->
 (f.month.isBlank()||e.date.startsWith(f.month+"-"))&&(f.currency.isBlank()||e.currency==f.currency)&&(f.category.isBlank()||e.category==f.category)&&
 (f.query.isBlank()||listOf(e.title,e.notes,e.date,e.currency).any{it.contains(f.query,true)})
}
fun expenseTotal(entries:List<ExpenseEntry>):BigInteger=entries.filterNot{it.hidden}.fold(BigInteger.ZERO){a,e->a+BigInteger.valueOf(e.minor)}
fun budgetSpent(b:ExpenseBudget,entries:List<ExpenseEntry>)=expenseTotal(filterExpenses(entries,ExpenseFilter(b.month,b.currency,b.category)))
fun monthlySeries(entries:List<ExpenseEntry>,currency:String,end:YearMonth):List<Pair<String,BigInteger>> =
 (5L downTo 0L).map{offset->val m=end.minusMonths(offset).toString();m to expenseTotal(filterExpenses(entries,ExpenseFilter(m,currency)))}
fun categorySeries(entries:List<ExpenseEntry>,currency:String):List<Pair<String,BigInteger>> =
 entries.filter{it.currency==currency}.groupBy{it.category}.map{(k,v)->k to expenseTotal(v)}.sortedByDescending{it.second}
fun moneyText(minor:BigInteger,code:String):String=java.math.BigDecimal(minor,Currency.getInstance(code).defaultFractionDigits).toPlainString()+" "+code
fun NestDatabase.expenseEntriesFlow(includeHidden:Boolean=false):Flow<List<ExpenseEntry>> = combine(
 combine(receipts().all(),transport().logs(),care().logs()){a,b,c->Triple(a,b,c)},
 combine(inventory().assets(),inventory().assetLinks()){a,b->a to b},
 combine(finance().expenses(),finance().labels()){a,b->a to b},combine(shopping().imports(),stock().batches(),shopping().items()){a,b,c->Triple(a,b,c)}
 ){s,a,m,stock->expenseEntries(s.first,s.second,s.third,a.first,a.second,m.first,m.second,includeHidden,stock.first,stock.second,stock.third)}
