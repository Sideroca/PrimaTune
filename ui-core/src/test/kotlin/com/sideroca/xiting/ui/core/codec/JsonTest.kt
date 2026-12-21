package com.sideroca.xiting.ui.core.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTest {
    @Test
    fun parsesAndStringifiesRoundTrip() {
        val src = """{"a":1,"b":[true,false,null,"x\n\"y\\z"],"c":{"n":-1.5e2}}"""
        val v = Json.parse(src)
        val s = Json.stringify(v)
        assertEquals(v, Json.parse(s))
        val obj = v as JsonValue.Obj
        assertEquals(1.0, obj.optInt("a")!!.toDouble(), 0.0)
        val arr = obj.optArr("b")!!.items
        assertEquals(true, (arr[0] as JsonValue.Bool).value)
        assertEquals("x\n\"y\\z", (arr[3] as JsonValue.Str).value)
    }

    @Test
    fun rejectsMalformedTrailingData() {
        try {
            Json.parse("{} garbage")
            throw AssertionError("expected JsonException")
        } catch (e: JsonException) {
            assertTrue(e.message!!.contains("trailing"))
        }
    }
}
