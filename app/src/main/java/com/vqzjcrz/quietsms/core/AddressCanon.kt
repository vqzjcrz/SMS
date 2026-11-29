package com.vqzjcrz.quietsms.core

/**
 * Groups every spelling of the same number ("5551234567", "+1 (555) 123-4567",
 * "15551234567", "+15551234567/TYPE=PLMN") into one cluster so that a
 * conversation is identified by *who is in it*, never by the system thread id.
 *
 * This is the core of the group-chat fix: the system threads table can hold
 * several threads for the same people (self number left in the recipient list,
 * different number formats, bad imports). We key conversations by the
 * canonical participant set and merge those threads back together.
 *
 * Register every address you will compare before calling [canonical], so
 * every cluster has settled on its best spelling.
 */
class AddressCanon(private val normalizer: (String) -> String) {

    private class Cluster(var best: String)

    private val exact = HashMap<String, Cluster>()
    private val byTail = HashMap<String, MutableList<Cluster>>()

    fun register(raw: String) {
        val n = normalizer(raw)
        if (n.isEmpty()) return
        val existing = exact[n]
        if (existing != null) return
        val cluster = findLoose(n) ?: Cluster(n).also { addToIndex(n, it) }
        if (better(n, cluster.best)) {
            cluster.best = n
            addToIndex(n, cluster)
        }
        exact[n] = cluster
    }

    fun registerAll(raws: Iterable<String>) = raws.forEach { register(it) }

    /** Canonical spelling for [raw]; registers it if unseen. */
    fun canonical(raw: String): String {
        val n = normalizer(raw)
        if (n.isEmpty()) return ""
        exact[n]?.let { return it.best }
        register(raw)
        return exact[n]?.best ?: n
    }

    fun same(a: String, b: String): Boolean {
        val ca = canonical(a)
        return ca.isNotEmpty() && ca == canonical(b)
    }

    /**
     * Canonical, de-duplicated, sorted participants with the user's own
     * numbers removed. If only the user is left (note to self) the self
     * number is kept so the conversation is not empty.
     */
    fun participants(addresses: Iterable<String>, selves: Collection<String>): List<String> {
        val selfSet = selves.map { canonical(it) }.filter { it.isNotEmpty() }.toSet()
        val all = addresses.map { canonical(it) }.filter { it.isNotEmpty() }.toSortedSet()
        val others = all.filterNot { it in selfSet }
        return if (others.isEmpty()) all.toList() else others
    }

    private fun addToIndex(n: String, c: Cluster) {
        if (!Addresses.isPhoneLike(n)) return
        val d = Addresses.digitsOnly(n)
        if (d.length < 7) return
        val list = byTail.getOrPut(d.takeLast(7)) { mutableListOf() }
        if (c !in list) list.add(c)
    }

    private fun findLoose(n: String): Cluster? {
        if (!Addresses.isPhoneLike(n)) return null
        val d = Addresses.digitsOnly(n)
        if (d.length < 7) return null
        return byTail[d.takeLast(7)]?.firstOrNull { Addresses.looseEquals(n, it.best) }
    }

    private fun better(candidate: String, current: String): Boolean {
        if (candidate == current) return false
        val cp = candidate.startsWith("+")
        val op = current.startsWith("+")
        if (cp != op) return cp
        return candidate.length > current.length
    }

    companion object {
        fun keyOf(participants: List<String>): String = participants.sorted().joinToString("|")
    }
}
