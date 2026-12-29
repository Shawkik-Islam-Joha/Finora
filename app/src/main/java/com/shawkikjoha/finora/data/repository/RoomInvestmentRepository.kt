package com.shawkikjoha.finora.data.repository

import androidx.room.withTransaction
import com.shawkikjoha.finora.data.local.dao.InvestmentRow
import com.shawkikjoha.finora.data.local.database.FinoraDatabase
import com.shawkikjoha.finora.data.local.entity.*
import com.shawkikjoha.finora.domain.*
import com.shawkikjoha.finora.domain.InvestmentAction.*
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

internal fun List<InvestmentRow>.toInvestments(today: LocalDate): List<Investment> =
    groupBy { it.entry.holdingId }.values.map { rows ->
        val first = rows.first()
        val info = AssetInfo(first.name, AssetClass.valueOf(first.assetClass), first.unit,
            first.entry.ownership.toBigDecimal())
        val entries = rows.map { row ->
            val e = row.entry
            InvestmentEntry(e.eventId, LocalDate.ofEpochDay(e.day), InvestmentAction.valueOf(e.operation),
                row.quantity?.toBigDecimal() ?: BigDecimal.ZERO, Bdt(row.amountMinor ?: e.valueMinor),
                Bdt(row.feesMinor ?: 0), e.rate.toBigDecimal(), row.accountId, e.notes)
        }
        Investment(info, entries, today)
    }.sortedBy { it.info.name.lowercase() }

class RoomInvestmentRepository(private val db: FinoraDatabase, private val clock: Clock? = null) {
    private val dao = db.wealth()
    private val ledger = RoomTransactionRepository(db, clock)
    private val local get() = clock ?: Clock.systemDefaultZone()

    fun observe() = db.invalidationTracker.createFlow("holdings", "investment_entries", "asset_movements", "wealth_links")
        .conflate().map {
            val today = LocalDate.now(local)
            dao.investments(local.millis(), today.toEpochDay()).toInvestments(today)
        }.flowOn(Dispatchers.Default)

    private suspend fun requireCurrent(old: Investment) {
        val today = LocalDate.now(local)
        // Include all persisted entries so a clock change cannot hide a newer movement during reversal.
        val rows = dao.investments(Long.MAX_VALUE, Long.MAX_VALUE).filter { it.entry.holdingId == old.id }
        require(rows.toInvestments(today).singleOrNull() == old) { "Holding changed" }
    }

    suspend fun save(info: AssetInfo, entry: InvestmentEntry, old: Investment? = null) {
        db.withTransaction {
            val time = local
            val today = LocalDate.now(time)
            val id = entry.id
            if (dao.event(id) != null) throw LedgerViolation(LedgerError.DUPLICATE_ID)
            if (old != null) {
                requireCurrent(old)
                require(info == old.info)
            }
            val next = Investment(info, old?.entries.orEmpty() + entry, today)
            val start = entry.day.atStartOfDay(time.zone).toInstant().toEpochMilli()
            val previous = old?.entries?.last()?.let { requireNotNull(dao.event(it.id)).occurredAtMillis }
            val at = if (previous == null) start else maxOf(start, Math.addExact(previous, 1L))
            require(at <= time.millis() && Instant.ofEpochMilli(at).atZone(time.zone).toLocalDate() == entry.day)
            if (old == null) dao.addHolding(HoldingEntity(id, info.name, info.type.name, info.unit))
            dao.addEvent(WealthEventEntity(id, WealthKind.ASSET, at))
            val action = entry.action
            val movement = action.acquisition || action.disposal
            if (movement) dao.addMovement(AssetMovementEntity(id, next.id, AssetAction.valueOf(action.name),
                entry.quantity.plain(), entry.amount.poisha, entry.fees.poisha))
            dao.addInvestment(InvestmentEntity(id, next.id, entry.day.toEpochDay(), action.name,
                info.ownership.plain(), if (movement) 0L else entry.amount.poisha, entry.rate.plain(), entry.notes))
            entry.account?.let { account ->
                require(db.accounts().find(account)?.type != AccountType.DEPOSIT)
                val kind = when (action) {
                    PURCHASE -> TransactionKind.ASSET_BUY
                    SALE -> TransactionKind.ASSET_SALE
                    DIVIDEND -> TransactionKind.INCOME
                    else -> error("Unexpected cash entry")
                }
                val amount = if (action == PURCHASE) Bdt.ZERO - entry.cash else entry.cash
                val leg = LedgerEntry(id, account, kind, amount, at)
                if (action == DIVIDEND) ledger.create(leg, "Dividend · " + info.name)
                else ledger.postPrincipal(leg, info.name)
                dao.link(WealthLinkEntity(id, id, if (action == DIVIDEND) LinkRole.DIVIDEND else LinkRole.PRINCIPAL))
            }
            RoomWealthRepository(db, clock).summary().netWorth
        }
    }

    suspend fun edit(old: Investment, name: String, unit: String) {
        db.withTransaction {
            requireCurrent(old)
            val info = old.info.copy(name = name.trim(), unit = unit.trim())
            check(dao.updateHolding(HoldingEntity(old.id, info.name, info.type.name, info.unit)) == 1)
        }
    }

    suspend fun reverse(old: Investment) {
        db.withTransaction {
            requireCurrent(old)
            val entry = old.entries.last()
            if (entry.action.posts) {
                val posted = requireNotNull(ledger.find(entry.id))
                check(db.deposits().links(entry.id).single().transactionId == entry.id)
                db.deposits().unlink(entry.id)
                ledger.delete(posted)
            }
            if (entry.action.acquisition || entry.action.disposal) check(dao.removeMovement(entry.id) == 1)
            check(dao.removeInvestment(entry.id) == 1)
            // Retain the event ID as a retry guard, even when the first acquisition is removed.
            RoomWealthRepository(db, clock).summary().netWorth
        }
    }
}
