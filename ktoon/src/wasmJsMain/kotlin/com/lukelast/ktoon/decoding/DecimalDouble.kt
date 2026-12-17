package com.lukelast.ktoon.decoding

// Kotlin/Wasm rounds some decimals to the neighboring Double (e.g. 2.96e-322).
// The caller has already checked the TOON grammar, so Number's wider syntax cannot leak in.
internal actual fun parseDecimalDoubleOrNull(literal: String): Double? = jsNumber(literal)

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsName("Number")
private external fun jsNumber(literal: String): Double
