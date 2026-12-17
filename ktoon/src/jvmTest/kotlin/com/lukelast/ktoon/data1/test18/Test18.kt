package com.lukelast.ktoon.data1.test18

import com.lukelast.ktoon.data1.AbstractGoldenTest
import kotlinx.serialization.Serializable

/**
 * Tests that a nullable root object can be correctly serialized and deserialized. This ensures that
 * ToonRootDecoder correctly handles nullability checks on the root object before any fields are
 * parsed.
 */
class Test18 : AbstractGoldenTest() {
    override fun verify() = assertGolden<SimpleTestData?>(manualData)
}

@Serializable
data class SimpleTestData(
    val id: Int,
    val name: String,
    val active: Boolean,
)

private val manualData =
    SimpleTestData(
        id = 42,
        name = "Test",
        active = true,
    )
