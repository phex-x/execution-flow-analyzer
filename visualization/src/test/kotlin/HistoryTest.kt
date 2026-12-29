package flow

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HistoryTest {
    private fun snapshot(id: Int, data: String) =
        Event("0","1","1","2","0","test","SNAPSHOT","map=$id vars=$data [end]")

    @Test fun comparesOnlyCompleteSnapshotsOfTheSameMap() {
        val records = compareSnapshots(listOf(snapshot(1,"a=1, b=2"), snapshot(2,"a=4"),
            snapshot(1,"b=5, c=3"),snapshot(1,"?=1"),snapshot(1,"b=6")))
        assertFalse("Δ" in records[1].data)
        assertTrue("− a = 1, b = 2 → 5, + c = 3" in records[2].data)
        assertFalse("Δ" in records.last().data)
    }

    @Test fun isolatesTracesAndKeys() {
        val read = snapshot(1,"").copy(operation="GET",data="map=1 key=id read=null file")
        assertEquals(2,histories(listOf(read,read.copy(trace="2"))).size)
        assertEquals("Прочитано null",observation(read))
    }
}
