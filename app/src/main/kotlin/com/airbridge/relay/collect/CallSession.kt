package com.airbridge.relay.collect

internal fun callerDigits(number: String?): String {
    val digits = number.orEmpty().filter(Char::isDigit)
    return when {
        digits.startsWith("0086") -> digits.drop(4)
        number?.trim()?.startsWith("+86") == true || (digits.startsWith("86") && digits.length == 13) -> digits.drop(2)
        else -> digits
    }
}

internal class IncomingCall(val started: Long, number: String?) {
    @Volatile var number: String? = number?.takeIf { it.isNotBlank() }
    var answered = false
    fun matches(date: Long, ended: Long, logged: String?): Boolean =
        date in (started - 2000)..ended && callerDigits(number) == callerDigits(logged)
}

// Each SIM owns a state machine. Repeated RINGING can supply a missing number.
internal class CallSession {
    private var active: IncomingCall? = null
    fun ring(number: String?, now: Long): IncomingCall? {
        active?.let {
            if (it.number == null && !number.isNullOrBlank()) it.number = number
            return null
        }
        return IncomingCall(now, number).also { active = it }
    }
    fun answer() { active?.answered = true }
    fun end(): IncomingCall? {
        val call = active
        active = null
        return call?.takeUnless { it.answered }
    }
}

internal fun systemCallerLabel(text: String): String? = when {
    "诈骗" in text -> "疑似诈骗"
    "骚扰" in text -> "疑似骚扰"
    "推销" in text || "营销" in text -> "疑似营销"
    "快递" in text || "快运" in text -> "快递配送"
    "外卖" in text -> "外卖配送"
    else -> null
}
