package com.example.fieldhub

fun derive(m: Measurement): List<Derived> {
    val shockIndex = if (m.sys != 0.0) m.pulse / m.sys else 0.0
    val status = when {
        m.sys < 90 || m.dia < 60 -> 2.0 // red
        m.sys < 100 || m.dia < 70 -> 1.0 // amber
        else -> 0.0 // green
    }
    return listOf(
        Derived(measurementId = m.id, metric = "shockIndex", value = shockIndex, unit = "ratio"),
        Derived(measurementId = m.id, metric = "bpStatus", value = status, unit = "level")
    )
}
