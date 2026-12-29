package flow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TimelineTest {
    @Test fun incompleteTail() {
        val records = events(sequenceOf("1\t2\t3\t4\t5\ta.b()\tENTER\tn=1", "1\t2"))
        assertEquals("5",records.single().parent)
        assertEquals("n=1",records.single().data)
    }
}
