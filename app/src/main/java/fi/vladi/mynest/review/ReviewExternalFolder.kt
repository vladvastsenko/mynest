package fi.vladi.mynest.review

/** Scope for the synthetic scheduling exercise, not a generic external-folder grant API. */
internal object ReviewExternalFolder {
    const val PROVIDER = "com.android.externalstorage.documents"
    private const val PARENT = "primary:Download/"
    private const val PREFIX = "MyNest-Review-"
    private val tokenPattern = Regex("[0-9a-f]{32}")

    fun folderName(token: String): String {
        require(tokenPattern.matches(token))
        return PREFIX + token
    }

    fun documentId(token: String): String = PARENT + folderName(token)

    fun accepts(authority: String?, treeDocumentId: String?, expectedToken: String): Boolean =
        authority == PROVIDER && tokenPattern.matches(expectedToken) && treeDocumentId == documentId(expectedToken)

    fun isReserved(authority: String?, treeDocumentId: String?): Boolean {
        if (authority != PROVIDER || treeDocumentId == null || !treeDocumentId.startsWith(PARENT + PREFIX)) return false
        return tokenPattern.matches(treeDocumentId.removePrefix(PARENT + PREFIX))
    }
}
