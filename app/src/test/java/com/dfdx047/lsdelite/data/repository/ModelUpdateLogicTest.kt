package com.dfdx047.lsdelite.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelUpdateLogicTest {
    private val files = listOf(
        RemoteWeight("README.md", ""),
        RemoteWeight("Model-Q4_K_M.gguf", "aaa"),
        RemoteWeight("Model-Q8_0.gguf", "bbb"),
        RemoteWeight("model-mmproj.gguf", "ccc"),
    )

    @Test fun `assinatura so olha a quantizacao pedida`() {
        val a = ModelUpdateLogic.signature(files, "Q4_K_M")
        val b = ModelUpdateLogic.signature(files.map { if (it.path.contains("Q8_0")) it.copy(oid = "zzz") else it }, "Q4_K_M")
        assertEquals(a, b)
    }

    @Test fun `assinatura muda quando os pesos mudam`() {
        val a = ModelUpdateLogic.signature(files, "Q4_K_M")
        val b = ModelUpdateLogic.signature(files.map { if (it.path.contains("Q4_K_M")) it.copy(oid = "novo") else it }, "Q4_K_M")
        assertNotEquals(a, b)
    }

    @Test fun `precisao case insensitive e fallback para todos os gguf`() {
        assertEquals(ModelUpdateLogic.signature(files, "q4_k_m"), ModelUpdateLogic.signature(files, "Q4_K_M"))
        // quantizacao que nao existe: usa todos os gguf (menos mmproj)
        assertEquals(ModelUpdateLogic.signature(files, "Q9_9"), ModelUpdateLogic.signature(files, null))
    }

    @Test fun `mmproj e ignorado`() {
        val a = ModelUpdateLogic.signature(files, null)
        val b = ModelUpdateLogic.signature(files.map { if (it.path.contains("mmproj")) it.copy(oid = "outro") else it }, null)
        assertEquals(a, b)
    }

    @Test fun `sem gguf nao ha assinatura`() {
        assertNull(ModelUpdateLogic.signature(listOf(RemoteWeight("README.md", "")), "Q4_K_M"))
    }

    @Test fun `aviso so quando as duas versoes existem e diferem`() {
        assertTrue(ModelUpdateLogic.isUpdateAvailable("a", "b"))
        assertFalse(ModelUpdateLogic.isUpdateAvailable("a", "a"))
        assertFalse(ModelUpdateLogic.isUpdateAvailable(null, "b"))
        assertFalse(ModelUpdateLogic.isUpdateAvailable("a", null))
    }
}
