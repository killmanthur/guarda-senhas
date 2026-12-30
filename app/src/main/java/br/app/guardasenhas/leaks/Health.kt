package br.app.guardasenhas.leaks

import br.app.guardasenhas.ui.groupBySite
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.IgnoredAlert
import br.app.guardasenhas.vault.Leak
import com.nulabinc.zxcvbn.Zxcvbn
import java.util.concurrent.TimeUnit

/** O que há de errado com as senhas do cofre, por id. */
class Health(
    /** Quantas vezes cada uma apareceu em vazamentos. */
    val leaked: Map<String, Int> = emptyMap(),
    /** As de outros sites que usam a mesma senha. */
    val reused: Map<String, List<Entry>> = emptyMap(),
    val weak: Set<String> = emptySet(),
    /** As que a pessoa mandou ignorar. Não aparecem nas de cima. */
    val ignored: Set<String> = emptySet(),
    /** Quando foi conferida a que está há mais tempo sem conferir. Nulo se falta alguma. */
    val checkedAt: Long? = null,
) {
    val isClean get() = leaked.isEmpty() && reused.isEmpty() && weak.isEmpty()
}

private val WEEK = TimeUnit.DAYS.toMillis(7)
private val DAY = TimeUnit.DAYS.toMillis(1)

/** Um dia basta para não perguntar de novo a cada login. O relógio pode ter voltado. */
fun Leak.isFresh(now: Long) = now - checkedAt in 0 until DAY

/** As que nunca foram conferidas ou foram há uma semana ou mais. */
fun dueForCheck(entries: List<Entry>, leaks: List<Leak>, now: Long): Set<String> {
    val recent = leaks.filter { now - it.checkedAt in 0 until WEEK }.map { it.hash }.toSet()
    return hashesOf(entries) - recent
}

fun hashesOf(entries: List<Entry>): Set<String> =
    entries.filter { it.password.isNotEmpty() }.map { leakHash(it.password) }.toSet()

fun IgnoredAlert.covers(entry: Entry) = entryId == entry.id && hash == leakHash(entry.password)

fun healthOf(
    entries: List<Entry>, leaks: List<Leak>, ignoredAlerts: List<IgnoredAlert> = emptyList(), isWeak: (String) -> Boolean,
): Health {
    val filled = entries.filter { it.password.isNotEmpty() }
    val byHash = leaks.associateBy { it.hash }
    val alerts = ignoredAlerts.associateBy { it.entryId }
    val ignored = filled.filter { alerts[it.id]?.covers(it) == true }.map { it.id }.toSet()
    val checks = filled.map { it.id to byHash[leakHash(it.password)] }

    // Duas contas do mesmo dono, ou o site e o app dele, não contam como senha repetida.
    val siteOf = groupBySite(filled).flatMap { group -> group.entries.map { it.id to group.site } }.toMap()
    val reused = filled.groupBy { it.password }.values
        .flatMap { same -> same.map { entry -> entry.id to same.filter { siteOf[it.id] != siteOf[entry.id] } } }
        .filter { (_, others) -> others.isNotEmpty() }.toMap() - ignored

    return Health(
        leaked = checks.mapNotNull { (id, leak) -> leak?.takeIf { it.count > 0 }?.let { id to it.count } }.toMap() - ignored,
        reused = reused,
        weak = filled.filter { it.id !in ignored && isWeak(it.password) }.map { it.id }.toSet(),
        ignored = ignored,
        checkedAt = if (checks.any { it.second == null }) null else checks.minOfOrNull { it.second!!.checkedAt },
    )
}

/** Mede no aparelho, com o zxcvbn. Lembra o resultado, porque medir centenas de senhas leva um instante. */
class Strength {
    private val zxcvbn = Zxcvbn()
    private val known = HashMap<String, Boolean>()

    @Synchronized
    fun isWeak(password: String): Boolean = known.getOrPut(password) {
        // O tempo cresce muito com o tamanho, e uma senha desse tamanho já se decide no começo.
        zxcvbn.measure(password.take(MAX_LENGTH)).score < SAFE_SCORE
    }

    @Synchronized
    fun forget() = known.clear()

    private companion object {
        /** De 0 a 4. A partir de 3, resiste mesmo a quem roubou o banco de dados do site. */
        const val SAFE_SCORE = 3
        const val MAX_LENGTH = 64
    }
}
