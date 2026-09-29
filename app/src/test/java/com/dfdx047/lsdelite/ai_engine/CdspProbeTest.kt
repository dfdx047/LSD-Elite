package com.dfdx047.lsdelite.ai_engine

import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertEquals

/**
 * Testes unitários para CdspProbe.isAvailable().
 *
 * Todos os testes usam statFn, socModelFn e logFn injetados —
 * nenhum acesso real ao filesystem ou Android.
 */
class CdspProbeTest {

    @Before
    fun setUp() {
        CdspProbe.resetCache()
        // Log noop para evitar dependências Android em testes JVM
        CdspProbe.logFn = { _, _ -> }
    }

    @After
    fun tearDown() {
        CdspProbe.resetCache()
    }

    private fun makeStatFn(vararg results: CdspProbe.StatResult): (String) -> CdspProbe.StatResult {
        val iter = results.iterator()
        return { _ -> iter.next() }
    }

    @Test
    fun allAbsent_returnsFalse() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        assertEquals(false, CdspProbe.isAvailable())
    }

    @Test
    fun onePresent_returnsTrue() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.PRESENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        assertEquals(true, CdspProbe.isAvailable())
    }

    @Test
    fun allDenied_returnsTrue() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.DENIED,
            CdspProbe.StatResult.DENIED,
            CdspProbe.StatResult.DENIED,
            CdspProbe.StatResult.DENIED,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        assertEquals(true, CdspProbe.isAvailable())
    }

    @Test
    fun firstAndSecondCallSameValue() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        val first = CdspProbe.isAvailable()
        val second = CdspProbe.isAvailable()
        assertEquals(first, second)
    }

    @Test
    fun sm8650_soc_returnsTrueWithoutStat() {
        // SM8650 não é CQ* nem QCS* — deve retornar true sem tocar em statFn
        var statCalled = false
        CdspProbe.statFn = { _ -> statCalled = true; CdspProbe.StatResult.ABSENT }
        CdspProbe.socModelFn = { "SM8650" }
        assertEquals(true, CdspProbe.isAvailable())
        assertEquals(false, statCalled) // statFn não deveria ser chamado
    }

    @Test
    fun cqSoc_allAbsent_returnsFalse() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        assertEquals(false, CdspProbe.isAvailable())
    }

    @Test
    fun blank_soc_returnsTrue() {
        // SoC vazio → assume disponível
        CdspProbe.statFn = { _ -> throw AssertionError("statFn não deveria ser chamado") }
        CdspProbe.socModelFn = { "" }
        assertEquals(true, CdspProbe.isAvailable())
    }

    @Test
    fun resetCache_allowsNewCalculation() {
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        CdspProbe.socModelFn = { "CQ8725S" }
        assertEquals(false, CdspProbe.isAvailable())
        CdspProbe.resetCache()
        // Agora mudar o resultado para PRESENT
        CdspProbe.statFn = makeStatFn(
            CdspProbe.StatResult.PRESENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
            CdspProbe.StatResult.ABSENT,
        )
        assertEquals(true, CdspProbe.isAvailable())
    }
}
