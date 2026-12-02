package com.motodash

import org.json.JSONObject

object Hub {
    @Volatile var svc: DashService? = null
    @Volatile var sink: ((String) -> Unit)? = null
    @Volatile var lastStatus = "Chưa kết nối"
    fun emit(o: JSONObject) { sink?.invoke(o.toString()) }
}
