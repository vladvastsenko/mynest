package fi.vladi.mynest.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.math.BigInteger
import java.time.LocalDate
import java.util.UUID

@Entity(tableName="incomes")
data class Income(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val date:String,val currency:String,val minor:Long,val category:String="",val notes:String="")

fun validateIncome(value:Income,today:LocalDate=LocalDate.now()){
    require(value.title.isNotBlank()&&value.minor>0)
    require(LocalDate.parse(value.date)<=today)
    validateExpenseCurrency(value.currency)
}
@Dao interface IncomeDao {
    @Query("SELECT * FROM incomes ORDER BY date DESC,id") fun observe():Flow<List<Income>>
    @Upsert suspend fun upsert(value:Income)
    @Transaction suspend fun save(value:Income){validateIncome(value);upsert(value)}
    @Query("DELETE FROM incomes WHERE id=:id") suspend fun delete(id:String)
}
fun incomeTotal(values:List<Income>,currency:String,month:String=""):BigInteger =
    values.filter{it.currency==currency&&(month.isBlank()||it.date.startsWith(month+"-"))}
        .fold(BigInteger.ZERO){a,b->a+BigInteger.valueOf(b.minor)}
fun incomeBalance(values:List<Income>,expenses:List<ExpenseEntry>,currency:String,month:String=""):BigInteger =
    incomeTotal(values,currency,month)-expenseTotal(filterExpenses(expenses,ExpenseFilter(month,currency)))
