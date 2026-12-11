package fi.vladi.mynest.core
val dashboardSections = listOf("assets","transport","supplies","care","documents","shopping","expenses","income","utilities","subscriptions","pets","settings")
data class DashboardLayout(val order: List<String> = dashboardSections, val hidden: Set<String> = emptySet()) {
    fun normalized(): DashboardLayout {
        val known = order.map { if(it=="calendar") "income" else it }.filter { it in dashboardSections }.distinct()
        return DashboardLayout(known + dashboardSections.filterNot { it in known }, hidden.intersect(dashboardSections.toSet()) - "settings")
    }
    fun moved(id: String, delta: Int): DashboardLayout {
        val current = normalized()
        val list = current.order.toMutableList()
        val from = list.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in list.indices) return current
        list.removeAt(from); list.add(to, id)
        return current.copy(order = list)
    }
    fun visible(id: String, visible: Boolean): DashboardLayout =
        normalized().let { it.copy(hidden = if (visible || id == "settings") it.hidden - id else it.hidden + id).normalized() }
}
