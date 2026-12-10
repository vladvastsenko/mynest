package fi.vladi.mynest.data

data class ExpenseEntry(val key:String,val date:String,val currency:String,val minor:Long,val title:String,val documentId:String?=null,val module:String="",val recordId:String="")
fun expenseEntries(receipts:List<Receipt>,vehicles:List<VehicleLog>,care:List<CareLog>):List<ExpenseEntry>{
 val result=linkedMapOf<String,ExpenseEntry>()
 fun add(e:ExpenseEntry){result.putIfAbsent(e.key,e)}
 receipts.sortedBy{it.documentId}.forEach{r->r.totalMinor?.let{add(ExpenseEntry("receipt:"+r.documentId,r.date,r.currency,it,r.merchant,r.documentId,"documents",r.documentId))}}
 vehicles.sortedWith(compareBy({it.date},{it.id})).forEach{v->v.costMinor?.let{add(ExpenseEntry(v.documentId?.let{"receipt:"+it}?:"vehicle-log:"+v.id,v.date,v.currency,it,v.title,v.documentId,"transport",v.vehicleId))}}
 care.sortedWith(compareBy({it.date},{it.id})).forEach{c->c.costMinor?.let{add(ExpenseEntry(c.documentId?.let{"receipt:"+it}?:"care-log:"+c.id,c.date,c.currency,it,c.title,c.documentId,"care",c.planId.orEmpty()))}}
 return result.values.sortedWith(compareByDescending<ExpenseEntry>{it.date}.thenBy{it.key})
}
