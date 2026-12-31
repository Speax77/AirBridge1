package com.airbridge.relay.send

sealed interface SendResult {
    data object Ok : SendResult
    data class Err(val message: String) : SendResult
}
