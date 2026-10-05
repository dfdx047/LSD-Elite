package com.dfdx047.lsdelite.ai_engine

import org.junit.Assert.assertEquals
import org.junit.Test

class GenieXLlmEngineTest {

    @Test
    fun test_mapBackendToParams() {
        // QAIRT
        assertEquals("npu" to 0, GenieXLlmEngine.mapBackendToParams(true, ComputeBackend.AUTO))
        assertEquals("npu" to 0, GenieXLlmEngine.mapBackendToParams(true, ComputeBackend.GPU))
        assertEquals("npu" to 0, GenieXLlmEngine.mapBackendToParams(true, ComputeBackend.CPU))
        assertEquals("npu" to 0, GenieXLlmEngine.mapBackendToParams(true, ComputeBackend.NPU))

        // GGUF
        assertEquals("gpu" to 999, GenieXLlmEngine.mapBackendToParams(false, ComputeBackend.AUTO))
        assertEquals("gpu" to 999, GenieXLlmEngine.mapBackendToParams(false, ComputeBackend.GPU))
        assertEquals("npu" to 999, GenieXLlmEngine.mapBackendToParams(false, ComputeBackend.NPU))
        assertEquals("cpu" to 0, GenieXLlmEngine.mapBackendToParams(false, ComputeBackend.CPU))
    }
}
