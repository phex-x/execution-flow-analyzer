package flow

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class IntervalsTest {
    @Test fun pairsOverlappingSpansById() {
        val begin = Event("10","1","1","1","0","create","ENTER","")
        val nested = begin.copy(time="11",span="2",parent="1")
        val result = intervals(listOf(begin,nested,nested.copy(operation="ERROR",data="Error · 559 µs"),
            begin.copy(operation="EXIT",data="42 · 1670 µs"),begin.copy(span="3")))
        assertEquals(listOf(1670L,559L),result.map { it.duration })
        assertEquals("ERROR",result.last().exit.operation)
    }
}
