package fi.vladi.mynest.data

import androidx.room.withTransaction

// Independent attachment metadata in the existing encrypted expense-label table.
// It is not a monetary source and survives edits to the optional shopping cost.
internal const val SHOPPING_RECEIPT_PREFIX="shopping-receipt:"
internal fun shoppingReceiptKey(itemId:String)=SHOPPING_RECEIPT_PREFIX+itemId

internal suspend fun NestDatabase.attachShoppingReceipt(itemId:String,documentId:String)=withTransaction{
    require(shopping().get(itemId)!=null)
    val document=inventory().document(documentId)?:error("Missing receipt")
    require(document.mime.startsWith("image/")||document.mime=="application/pdf")
    val key=shoppingReceiptKey(itemId)
    val old=finance().label(key)
    require(old?.receiptId==null||old.receiptId==documentId)
    if(document.category=="photo"||document.category=="other")
        inventory().updateDocument(document.copy(category="receipt"))
    finance().saveLabel(ExpenseLabel(key,receiptId=documentId))
}
