package com.shawkikjoha.finora.domain

/** Signed reservation change. Only positive contributions may include incoming funds. */
data class SavingsAllocation(
    val id: String,
    val goalId: String,
    val accountId: String,
    val delta: Bdt,
    val funding: Funding = Funding.OnHand,
) {
    init {
        require(id.isNotBlank() && goalId.isNotBlank() && accountId.isNotBlank())
        require(delta != Bdt.ZERO && (funding == Funding.OnHand || delta > Bdt.ZERO))
    }
}

sealed interface Funding {
    data object OnHand : Funding
    data class Transfer(val from: String) : Funding
    data class Existing(val original: PostedTransaction) : Funding
}

interface WealthRepository {
    fun reservations(): kotlinx.coroutines.flow.Flow<List<Reservation>>
    /** The optional cash posting, link and reservation commit together or all fail. */
    suspend fun allocate(command: SavingsAllocation)
    suspend fun summary(): WealthSummary
    suspend fun reserved(accountId: String): Bdt
}
