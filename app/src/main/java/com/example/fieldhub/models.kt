package com.example.fieldhub

data class VitalMsg(
    val schema: String = "v1",
    val personId: String,
    val bp: BP,
    val pulse: Double,
    val timestamp: String, // ISO8601, e.g. 2025-08-31T10:37:00Z
    val source: String,
    val nonce: String,
    val tsSend: Long // unix ms on sender
)
data class BP(val sys: Double, val dia: Double)
