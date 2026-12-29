package flow

import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JPanel

data class Interval(val entry: Event,val exit: Event,val start: Long,val duration: Long)

fun intervals(events: List<Event>): List<Interval> {
    val starts = mutableMapOf<String,Event>()
    val result = mutableListOf<Interval>()
    for (event in events) {
        if (event.operation == "ENTER") starts[event.span] = event
        if (event.operation !in setOf("EXIT","ERROR")) continue
        val enter = starts.remove(event.span) ?: continue
        val start = enter.time.toLongOrNull() ?: continue
        val length = event.data.substringAfterLast(" · ").removeSuffix(" µs").toLongOrNull() ?: continue
        result.add(Interval(enter,event,start*1000,length))
    }
    return result.sortedBy { it.start }
}

class DurationChart(private val select: (Event) -> Unit) : JPanel() {
    private var bars = emptyList<Interval>()
    private var origin = 0L
    private var extent = 1L
    init {
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                bars.getOrNull(e.y / 26)?.let { select(it.entry) }
            }
        })
    }

    fun display(events: List<Event>) {
        bars = intervals(events)
        origin = bars.firstOrNull()?.start ?: 0L
        extent = (bars.maxOfOrNull { it.start - origin + it.duration } ?: 1L).coerceAtLeast(1L)
        preferredSize = Dimension(750,26*bars.size)
        revalidate()
        repaint()
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val clip = g.clipBounds
        val pixels = (width-390).coerceAtLeast(1).toDouble()/extent
        for (i in clip.y/26 until minOf((clip.y+clip.height)/26+1,bars.size)) {
            val item = bars[i]
            val name = item.entry.method.substringBefore('(').split('.').takeLast(2).joinToString(".")
            g.color = foreground
            g.drawString("T${item.entry.thread}  "+name.take(30),8,i*26+18)
            g.drawString("${item.duration} µs",width-110,i*26+18)
            g.color = when {
                item.exit.operation == "ERROR" -> Color(192,74,78)
                "async" in item.entry.data -> Color(145,102,197)
                else -> Color(54,148,150)
            }
            val x = 265 + ((item.start-origin)*pixels).toInt()
            g.fillRoundRect(x,i*26+6,(item.duration*pixels).toInt().coerceAtLeast(3),14,6,6)
        }
    }
}
