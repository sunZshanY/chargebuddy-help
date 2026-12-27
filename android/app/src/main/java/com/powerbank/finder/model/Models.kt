package com.powerbank.finder.model

data class Station(
    val name: String,
    val lat: Double,
    val lng: Double,
    val distanceM: Double,
    val address: String
)
