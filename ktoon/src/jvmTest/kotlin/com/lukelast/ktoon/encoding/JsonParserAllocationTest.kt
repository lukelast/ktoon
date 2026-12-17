package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue

class JsonParserAllocationTest {
    @Test
    fun `a wide first row does not reserve its width for every short row`() {
        val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
        assumeTrue(bean?.isThreadAllocatedMemoryEnabled == true)
        val meter = checkNotNull(bean)
        val toon = Ktoon.Default
        val width = 2048
        val wide = (0 until width).joinToString(",") { "\"k$it\":$it" }
        val json = "[{$wide}" + ",{\"k0\":1},{\"other\":2}".repeat(width / 2) + "]"
        val expected = toon.encodeJsonToToon(Json.parseToJsonElement(json))
        // Exclude one-time parser initialization from the allocation measurement.
        toon.encodeJsonToToon("""[{"k0":1,"k1":2},{"k0":1},{"other":2}]""")
        val before = meter.currentThreadAllocatedBytes
        val actual = toon.encodeJsonToToon(json)
        val allocated = meter.currentThreadAllocatedBytes - before
        assertEquals(expected, actual)
        // Allow ample space for linear growth. Full-width references alone would take 16 MiB.
        assertTrue(
            allocated < 8 * 1024 * 1024,
            "Allocated $allocated bytes for ${json.length} chars",
        )
    }
}
