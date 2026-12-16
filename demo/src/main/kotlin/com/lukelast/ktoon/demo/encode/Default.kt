package com.lukelast.ktoon.demo.encode

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.demo.Company
import com.lukelast.ktoon.demo.Team
import com.lukelast.ktoon.demo.User
import com.lukelast.ktoon.demo.json

fun main() {
    val alice = User(1, "Alice", "admin")
    val bob = User(2, "Bob", "user")
    val company =
        Company(
            name = "Tech Corp",
            employees =
                listOf(
                    alice,
                    bob,
                    User(3, "Charlie", "user"),
                    User(4, "Dana", "user"),
                    User(5, "Eve", "guest"),
                ),
        )

    val ktoon = Ktoon.Default
    val toonText = ktoon.encodeToString(company)
    val jsonText = json.encodeToString(company)

    println("##### JSON format:")
    println(jsonText)
    println()
    println("##### TOON format:")
    println(toonText)

    // Map keys label the rows. The header groups each lead's fields under lead{id,name,role}.
    val teams = mapOf("engineering" to Team("API", alice), "design" to Team("Website", bob))
    val teamTable = ktoon.encodeToString(teams)
    println()
    println("##### Keyed table with nested fields:")
    println(teamTable)
    check(ktoon.decodeFromString<Map<String, Team>>(teamTable) == teams)
}
