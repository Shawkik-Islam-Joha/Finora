package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.MetalAction.*
import java.math.BigDecimal
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal fun MetalPriceEntity.rate() = MetalRate(id, metal, purity, asOfMillis,
    WeightUnit.valueOf(unit), Bdt(priceMinor), deduction.toBigDecimal())

class RoomMetalRepository(private val db: FinoraDatabase, private val clock: Clock? = null) {
    private val dao = db.wealth()
    private val ledger = RoomTransactionRepository(db, clock)
    private val time get() = clock ?: Clock.systemDefaultZone()

    fun observe() = db.invalidationTracker.createFlow("holdings", "metal_details", "metal_prices", "asset_movements")
        .conflate().map { db.withTransaction { records() } }.flowOn(Dispatchers.Default)

    private suspend fun records(): List<MetalRecord> {
        val all = dao.nonInvestmentMovements(Long.MAX_VALUE).groupBy { it.holdingId }
        val events = dao.metalEvents().associateBy { it.id }
        val details = dao.metals().associateBy { it.holdingId }
        val prices = dao.metalPrices(time.millis()).map { it.rate() }.groupBy { it.metal to it.purity }
        val zone = time.zone
        return dao.metalHoldings().mapNotNull { h ->
            val movements = all[h.id] ?: return@mapNotNull null
            val m = details.getValue(h.id)
            val steps = movements.map { row ->
                val event = events.getValue(row.eventId)
                val account = event.accountId
                check((account != null) == (row.action == AssetAction.PURCHASE || row.action == AssetAction.SALE))
                MetalStep(row.eventId, MetalAction.valueOf(row.action.name),
                    Instant.ofEpochMilli(event.occurredAtMillis).atZone(zone).toLocalDate(), row.quantity.toBigDecimal(),
                    Bdt(row.amountMinor), Bdt(row.feesMinor), account)
            }
            val first = steps.first()
            val making = Bdt(m.makingMinor)
            val lot = MetalLot(h.name, m.metal, m.form, m.purity.toBigDecimal(), m.gross.toBigDecimal(),
                m.stones.toBigDecimal(), WeightUnit.valueOf(m.unit), first.amount, making, first.fees - making, m.notes)
            MetalRecord(h.id, lot, steps, prices[m.metal to m.purity].orEmpty())
        }
    }

    private suspend fun checkCurrent(old: MetalRecord) {
        require(records().singleOrNull { it.id == old.id } == old) { "Holding changed" }
    }

    // A new lot, restored weight or fallback quote can overflow even without a cash posting.
    private suspend fun validateValues() {
        val rows = records()
        for (row in rows) row.rate?.value(row.position.units)
        RoomWealthRepository(db, clock).summary().netWorth
    }

    private suspend fun stamp(id: String, day: LocalDate, previous: String? = null): Long {
        val local = time
        require(id.isNotBlank() && dao.event(id) == null && day <= LocalDate.now(local))
        val start = day.atStartOfDay(local.zone)
        require(start.toLocalDate() == day)
        val prior = previous?.let { requireNotNull(dao.event(it)).occurredAtMillis } ?: -1L
        val millis = if (previous == null) start.toInstant().toEpochMilli()
            else maxOf(start.toInstant().toEpochMilli(), Math.addExact(prior, 1L))
        require(millis <= local.millis() && Instant.ofEpochMilli(millis).atZone(local.zone).toLocalDate() == day)
        dao.addEvent(WealthEventEntity(id, WealthKind.ASSET, millis))
        return millis
    }

    private suspend fun post(id: String, name: String, account: String, kind: TransactionKind, amount: Bdt, at: Long) {
        require(db.accounts().find(account)?.type != AccountType.DEPOSIT)
        ledger.postPrincipal(LedgerEntry(id, account, kind, amount, at), name)
        dao.link(WealthLinkEntity(id, id, LinkRole.PRINCIPAL))
    }

    suspend fun acquire(id: String, lot: MetalLot, day: LocalDate, action: MetalAction, account: String?) {
        db.withTransaction {
            require(action in listOf(OPENING, GIFT, PURCHASE) && (account != null) == (action == PURCHASE))
            val at = stamp(id, day)
            dao.addHolding(HoldingEntity(id, lot.name, "METAL", "GRAM"))
            dao.addMetal(MetalEntity(id, lot.metal.trim().lowercase(), lot.form, lot.karats.plain(),
                lot.gross.plain(), lot.stones.plain(), lot.unit.name, lot.making.poisha, lot.notes))
            dao.addMovement(AssetMovementEntity(id, id, AssetAction.valueOf(action.name), lot.net.plain(),
                lot.cost.poisha, (lot.making + lot.extra).poisha))
            if (account != null) {
                require(lot.cost > Bdt.ZERO)
                post(id, lot.name, account, TransactionKind.METAL_BUY, lot.basis, at)
            }
            validateValues()
        }
    }

    suspend fun dispose(old: MetalRecord, id: String, day: LocalDate, action: MetalAction,
        grams: BigDecimal, amount: Bdt, fees: Bdt, account: String?) {
        db.withTransaction {
            checkCurrent(old)
            require(action in listOf(SALE, DAMAGE, LOSS))
            if (action == SALE) require(account != null && amount > fees)
            else require(account == null && amount == Bdt.ZERO && fees == Bdt.ZERO)
            old.position.sell(grams, amount, fees)
            val at = stamp(id, day, old.steps.last().id)
            dao.addMovement(AssetMovementEntity(id, old.id, AssetAction.valueOf(action.name),
                grams.plain(), amount.poisha, fees.poisha))
            if (account != null) post(id, old.lot.name, account, TransactionKind.METAL_SALE, amount - fees, at)
            validateValues()
        }
    }

    suspend fun price(old: MetalRecord, id: String, day: LocalDate, unit: WeightUnit, price: Bdt, deduction: BigDecimal) {
        db.withTransaction {
            checkCurrent(old)
            val previous = old.rate?.takeIf { Instant.ofEpochMilli(it.at).atZone(time.zone).toLocalDate() == day }
            val at = stamp(id, day, previous?.id)
            val row = MetalPriceEntity(id, old.lot.metal, old.lot.karats.plain(), at, unit.name, price.poisha, deduction.plain())
            dao.addPrice(row)
            validateValues()
        }
    }

    suspend fun removePrice(old: MetalRecord) {
        db.withTransaction {
            checkCurrent(old)
            check(dao.removePrice(requireNotNull(old.rate).id) == 1)
            validateValues()
        }
    }

    suspend fun edit(old: MetalRecord, name: String, notes: String) {
        db.withTransaction {
            checkCurrent(old)
            val lot = old.lot.copy(name = name.trim(), notes = notes.trim())
            val details = dao.metals().single { it.holdingId == old.id }
            check(dao.updateMetal(details.copy(notes = lot.notes)) == 1)
            check(dao.updateHolding(HoldingEntity(old.id, lot.name, "METAL", "GRAM")) == 1)
        }
    }

    // Reverse newest first. Keep event IDs reserved even after a correction.
    suspend fun reverse(old: MetalRecord) {
        db.withTransaction {
            checkCurrent(old)
            val step = old.steps.last()
            if (step.account != null) {
                val posted = requireNotNull(ledger.find(step.id))
                check(db.deposits().links(step.id).single() == WealthLinkEntity(step.id, step.id, LinkRole.PRINCIPAL))
                db.deposits().unlink(step.id)
                ledger.delete(posted)
            }
            check(dao.removeMovement(step.id) == 1)
            validateValues()
        }
    }
}
