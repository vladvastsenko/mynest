package fi.vladi.mynest.data

import java.time.LocalDate

/** Stable record keys make editing idempotent and avoid copying projected expenses. */
internal fun recordCostId(kind:String,id:String)="record-cost:$kind:$id"
internal data class RecordCost(val minor:Long?,val currency:String,val date:String,val included:Boolean)

internal suspend fun FinanceDao.setSourceIncluded(key:String,included:Boolean){
    val old=label(key)
    if(old!=null||!included)saveLabel((old?:ExpenseLabel(key)).copy(excluded=!included))
}

/** Call inside the same Room transaction as the source record write.
 * A cost entered without the checkbox is retained as an excluded entry; it never
 * contributes to expense totals, budgets or exports of included expenses.
 */
internal suspend fun NestDatabase.saveRecordCost(kind:String,id:String,module:String,recordId:String,title:String,cost:RecordCost,documentId:String?=null){
    val key=recordCostId(kind,id)
    val source="manual:$key"
    if(cost.minor==null){
        require(!cost.included)
        finance().deleteExpense(key)
        finance().resetLabel(source)
        return
    }
    val previous=finance().expense(key)
    val category=previous?.category?:if(module in expenseCategories)module else "personal"
    finance().save(ManualExpense(key,title,cost.date,cost.currency,cost.minor,category,previous?.notes.orEmpty(),documentId?:previous?.documentId,module,recordId))
    finance().setSourceIncluded(source,cost.included)
}
