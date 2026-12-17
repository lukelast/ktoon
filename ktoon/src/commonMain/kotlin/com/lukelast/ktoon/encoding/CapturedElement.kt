package com.lukelast.ktoon.encoding

/** A value held until [CapturedElementWriter] can choose its TOON layout (§9). */
internal sealed interface CapturedElement {
    /** A fully encoded token, including any quoting or numeric normalization. */
    class Primitive(val token: String) : CapturedElement

    /** Object fields or map entries in output order, with raw names. */
    class Object(val entries: List<Pair<String, CapturedElement>>) : CapturedElement

    class Array(val elements: List<CapturedElement>) : CapturedElement
}
