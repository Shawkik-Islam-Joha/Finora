import com.shawkikjoha.finora.domain.*
import java.time.LocalDate
import kotlin.system.measureNanoTime
import kotlin.random.Random

// Host JVM comparison only. No Room, Compose, or device startup in these figures.
fun main() {
    val days = List(6) { LocalDate.of(2026, 1, 1).plusMonths(it.toLong()) }
    val cuts = List(6) { (it + 1L) * 1000 }
    val accounts = List(20) {
        LedgerAccount("a$it", AccountType.entries[it % 6], days[it % 4], Bdt(10000), it % 7 == 0)
    }
    val random = Random(49)
    val rows = List(100000) { i ->
        val source = random.nextInt(20)
        val kind = TransactionKind.entries.random(random)
        LedgerEntry("t$i", "a$source", kind, Bdt(random.nextLong(1, 100000)), random.nextLong(6500),
            if (kind == TransactionKind.TRANSFER) "a" + ((source + 1) % 20) else null)
    }
    fun previous() = days.mapIndexed { i, date ->
        val open = accounts.filter { it.openedOn <= date }
        val ids = open.map { it.id }.toSet()
        LedgerSnapshot(open, emptyList(), rows.filter { it.occurredAtMillis <= cuts[i] &&
            it.accountId in ids && (it.destinationAccountId == null || it.destinationAccountId in ids) }).summary()
    }
    fun updated() = LedgerSnapshot(accounts, emptyList(), rows).history(days, cuts)
    val expected = previous()
    repeat(4) { check(updated() == expected && previous() == expected) }
    fun profile(label: String, run: () -> List<LedgerSummary>) {
        val times = List(11) { measureNanoTime { check(run() == expected) } / 1e6 }.sorted()
        println("$label median ms = " + times[5] + " range " + times.first() + ".." + times.last())
    }
    profile("previous", ::previous)
    profile("updated", ::updated)
}
