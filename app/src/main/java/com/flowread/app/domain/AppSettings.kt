package com.flowread.app.domain

data class AppSettings(
    val autoMic: Boolean = true,
    val speechRate: Float = 0.95f,
    val remoteAdmin: Boolean = false,
    val remoteKey: String = "",
)
